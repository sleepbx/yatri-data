package app.yatri.robot

import app.yatri.core.pack.PackPlace
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Longer descriptions for the best-known places: the opening of the English Wikipedia article,
 * plus the opening of the Wikivoyage guide where one exists. Both are CC BY-SA 4.0, so the
 * place's attribution says so. Any failure leaves the short Wikidata line in place.
 */
class Wikitext(
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build(),
    /** Stops asking after this long, so a slow day can't hold up the app build. */
    budget: Duration = Duration.ofMinutes(6),
    /** Text fetched on earlier runs (kept by CI's cache), so each run only asks for what's new. */
    private val cacheFile: java.io.File? = null,
) {
    private val cache: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap(loadCache())

    private val deadline = System.nanoTime() + budget.toNanos()
    private fun inTime() = System.nanoTime() < deadline
    private val errorsShown = java.util.concurrent.atomic.AtomicInteger()
    private fun <T> logged(what: String, block: () -> T): Result<T> = runCatching(block).onFailure {
        if (errorsShown.getAndIncrement() < 5) System.err.println("descriptions: $what failed: ${it::class.simpleName}: ${it.message}")
    }

    fun enrich(places: List<PackPlace>, wikidata: Wikidata, top: Int = 3000): List<PackPlace> {
        val chosen = places.sortedByDescending { it.popularity }.take(top)
        // Article titles come from the SPARQL endpoint, which takes big batches; the Wikidata API rate-limits shared CI machines.
        // Titles are cached too, so a "too many requests" from the query service doesn't drop the descriptions.
        chosen.map { it.id }.filter { linkKey(it) !in cache }.chunked(200).forEach { batch ->
            if (!inTime()) return@forEach
            logged("article titles") { parseSitelinksSparql(wikidata.run(sitelinksSparql(batch), "TITLES")) }.onSuccess { found ->
                batch.forEach { id -> cache[linkKey(id)] = found[id]?.let { "${it.wikipedia.orEmpty()}\t${it.wikivoyage.orEmpty()}" } ?: "" }
            }
        }
        val links = chosen.mapNotNull { p ->
            val v = cache[linkKey(p.id)]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val (w, voy) = v.split('\t', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            p.id to Links(w.ifEmpty { null }, voy.ifEmpty { null })
        }.toMap()
        println("Places with articles: ${links.size}")
        // The two sites are asked side by side; each one still gets one request at a time.
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        val wikiF = pool.submit<Map<String, String>> { extracts(WIKIPEDIA_API, links.values.mapNotNull { it.wikipedia }) }
        val voyageF = pool.submit<Map<String, String>> { extracts(WIKIVOYAGE_API, links.values.mapNotNull { it.wikivoyage }) }
        val wiki = wikiF.get()
        val voyage = voyageF.get()
        pool.shutdown()
        saveCache()
        println("Wikipedia text: ${wiki.size}, Wikivoyage text: ${voyage.size}, cached for next time: ${cache.size}")
        return places.map { p ->
            val l = links[p.id] ?: return@map p
            combine(p, l.wikipedia?.let(wiki::get), l.wikivoyage?.let(voyage::get))
        }
    }

    private fun extracts(api: String, titles: List<String>): Map<String, String> {
        val key = { t: String -> "$api|$t" }
        val missing = titles.distinct().filter { key(it) !in cache }
        missing.chunked(20).forEach { batch ->
            if (!inTime()) return@forEach
            logged(api) { parseExtracts(get(api, extractsQuery(batch))) }.onSuccess { found ->
                // A title with no usable text is remembered as empty, so it isn't asked again.
                batch.forEach { t -> cache[key(t)] = found[t] ?: "" }
            }
        }
        return titles.mapNotNull { t -> cache[key(t)]?.takeIf { it.isNotEmpty() }?.let { t to it } }.toMap()
    }

    private fun loadCache(): Map<String, String> = runCatching {
        val f = cacheFile?.takeIf { it.isFile } ?: return@runCatching emptyMap()
        json.decodeFromString<Map<String, String>>(f.readText())
    }.getOrDefault(emptyMap())

    private fun saveCache() {
        val f = cacheFile ?: return
        runCatching { f.parentFile?.mkdirs(); f.writeText(json.encodeToString(cache.toMap())) }
    }

    /** One request at a time, a short pause between them, and waits out a "too many requests" answer up to 3 times. */
    private fun get(api: String, query: String): String {
        val req = HttpRequest.newBuilder(URI("$api?$query&maxlag=5"))
            .header("User-Agent", "YatriRobot/0.1 (personal non-commercial app)")
            .header("Accept-Encoding", "identity")
            .timeout(Duration.ofMinutes(1)).GET().build()
        repeat(4) { attempt ->
            Thread.sleep(PAUSE_MS)
            val res = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() == 200 && !res.body().contains("\"code\":\"maxlag\"")) return res.body()
            if (res.statusCode() != 429 && res.statusCode() != 200 && res.statusCode() < 500) error("HTTP ${res.statusCode()}: ${res.body().take(200)}")
            if (attempt == 3) error("HTTP ${res.statusCode()} after retries: ${res.body().take(200)}")
            val wait = res.headers().firstValue("Retry-After").orElse("").toLongOrNull()?.coerceIn(1, 30) ?: (5L shl attempt)
            Thread.sleep(wait * 1000)
        }
        error("unreachable")
    }

    data class Links(val wikipedia: String?, val wikivoyage: String?)

    private fun linkKey(id: String) = "links|$id"

    companion object {
        const val WIKIPEDIA_API = "https://en.wikipedia.org/w/api.php"
        const val WIKIVOYAGE_API = "https://en.wikivoyage.org/w/api.php"
        const val TEXT_ATTRIBUTION = "text from Wikipedia and Wikivoyage (CC BY-SA 4.0)"
        private const val MAX_CHARS = 700
        private const val PAUSE_MS = 250L

        fun sitelinksSparql(ids: List<String>) = """
            SELECT ?item ?wiki ?voyage WHERE {
              VALUES ?item { ${ids.joinToString(" ") { "wd:$it" }} }
              OPTIONAL { ?w schema:about ?item; schema:isPartOf <https://en.wikipedia.org/>; schema:name ?wiki. }
              OPTIONAL { ?v schema:about ?item; schema:isPartOf <https://en.wikivoyage.org/>; schema:name ?voyage. }
            }
        """.trimIndent()

        fun parseSitelinksSparql(body: String): Map<String, Links> {
            val rows = json.parseToJsonElement(body).jsonObject["results"]?.jsonObject?.get("bindings")?.jsonArray ?: return emptyMap()
            return rows.mapNotNull { r ->
                val o = r.jsonObject
                fun v(k: String) = o[k]?.jsonObject?.get("value")?.jsonPrimitive?.content
                val id = v("item")?.substringAfterLast('/') ?: return@mapNotNull null
                val l = Links(v("wiki"), v("voyage"))
                if (l.wikipedia == null && l.wikivoyage == null) null else id to l
            }.toMap()
        }
        private val json = Json { ignoreUnknownKeys = true }

        private fun enc(s: String) = URLEncoder.encode(s, Charsets.UTF_8)

        fun extractsQuery(titles: List<String>) =
            "action=query&format=json&formatversion=2&prop=extracts&exintro=1&explaintext=1&exsentences=4&exlimit=20&redirects=1&titles=" +
                enc(titles.joinToString("|"))

        /** Requested title to cleaned text, following the API's normalisation and redirects back to what we asked for. */
        fun parseExtracts(body: String): Map<String, String> {
            val q = json.parseToJsonElement(body).jsonObject["query"]?.jsonObject ?: return emptyMap()
            fun pairs(k: String) = q[k]?.jsonArray?.associate { it.jsonObject.s("to")!! to it.jsonObject.s("from")!! } ?: emptyMap()
            val unRedirect = pairs("redirects")
            val unNormal = pairs("normalized")
            return q["pages"]?.jsonArray?.mapNotNull { p ->
                val o = p.jsonObject
                val text = clean(o.s("extract") ?: return@mapNotNull null) ?: return@mapNotNull null
                var title = o.s("title") ?: return@mapNotNull null
                title = unRedirect[title] ?: title
                title = unNormal[title] ?: title
                title to text
            }?.toMap() ?: emptyMap()
        }

        /** One paragraph, at most [MAX_CHARS], cut at a sentence end; null when there is nothing useful. */
        fun clean(raw: String): String? {
            val t = raw.replace(Regex("\\s+"), " ").replace(Regex("\\s\\(\\s*\\)"), "").trim()
            if (t.length < 40) return null
            if (t.length <= MAX_CHARS) return t
            val cut = t.substring(0, MAX_CHARS)
            val end = cut.lastIndexOf(". ")
            return if (end > 200) cut.substring(0, end + 1) else cut.trimEnd() + "…"
        }

        fun combine(p: PackPlace, wikipedia: String?, wikivoyage: String?): PackPlace {
            if (wikipedia == null && wikivoyage == null) return p
            val text = buildString {
                append(wikipedia ?: p.summary)
                if (wikivoyage != null) append("\n\nFor travellers: ").append(wikivoyage)
            }
            return p.copy(summary = text, attribution = "${p.attribution}; $TEXT_ATTRIBUTION")
        }

        private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content
    }
}

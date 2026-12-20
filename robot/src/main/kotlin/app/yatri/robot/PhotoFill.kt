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
 * Photos for places whose Wikidata item has none: the free lead photo of the place's
 * Wikipedia article (English first, then any other language), which lives on Commons.
 * Results are cached between runs ("" means none found), so each week fills more.
 */
class PhotoFill(
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build(),
    private val budget: Duration = Duration.ofMinutes(15),
    private val cacheFile: java.io.File? = null,
) {
    private val cache: MutableMap<String, String> = load().toMutableMap()
    private var deadline = 0L
    private fun inTime() = System.nanoTime() < deadline
    private var errors = 0

    fun fill(places: List<PackPlace>, wikidata: Wikidata? = null): List<PackPlace> {
        deadline = System.nanoTime() + budget.toNanos()
        val missing = places.filter { it.imageUrl == null && it.id.startsWith("Q") }
            .sortedByDescending { it.popularity }.map { it.id }.filter { it !in cache }
        var looked = 0
        // 1. English article titles from the query service, 200 items a call (the Wikidata API is slow for CI machines).
        if (wikidata != null) missing.filter { "t|$it" !in cache }.chunked(200).forEach { batch ->
            if (!inTime()) return@forEach
            runCatching { Wikitext.parseSitelinksSparql(wikidata.run(Wikitext.sitelinksSparql(batch), "PHOTO_TITLES", java.time.Duration.ofSeconds(70), 1)) }
                .onSuccess { found -> batch.forEach { id -> cache["t|$id"] = found[id]?.wikipedia.orEmpty() } }
                .onFailure { if (errors++ < 5) System.err.println("photo fill (titles) failed: ${it.message}") }
        }
        // 2. Lead photos of those English articles, 50 a call.
        val english = missing.mapNotNull { id -> cache["t|$id"]?.takeIf { it.isNotEmpty() }?.let { id to it } }
        english.chunked(50).forEach { batch ->
            if (!inTime()) return@forEach
            val byTitle = batch.associate { (id, t) -> t to id }
            runCatching { parsePageImages(get("https://en.wikipedia.org/w/api.php", pageImagesQuery(byTitle.keys.toList()))) }
                .onSuccess { found -> byTitle.forEach { (t, id) -> cache[id] = found[t] ?: "" }; looked += batch.size }
                .onFailure { if (errors++ < 5) System.err.println("photo fill (en) failed: ${it.message}") }
        }
        // 3. With time left, other languages' Wikipedias for the rest, through the Wikidata API.
        val rest = missing.filter { it !in cache && (wikidata == null || cache["t|$it"] == "") }
        for (batch in rest.chunked(50)) {
            if (!inTime()) break
            val articles = runCatching { parseSitelinks(get(WIKIDATA, sitelinksQuery(batch))) }
                .onFailure { if (errors++ < 5) System.err.println("photo fill (links) failed: ${it.message}") }
                .getOrNull() ?: continue
            batch.filter { it !in articles }.forEach { cache[it] = "" }
            articles.entries.groupBy { it.value.first }.forEach { (wiki, items) ->
                val byTitle = items.associate { it.value.second to it.key }
                runCatching { parsePageImages(get("https://$wiki.wikipedia.org/w/api.php", pageImagesQuery(byTitle.keys.toList()))) }
                    .onSuccess { found -> byTitle.forEach { (t, q) -> cache[q] = found[t] ?: "" } }
                    .onFailure { if (errors++ < 5) System.err.println("photo fill ($wiki) failed: ${it.message}") }
            }
            looked += batch.size
        }
        save()
        var filled = 0
        val out = places.map { p ->
            if (p.imageUrl != null) return@map p
            val f = cache[p.id]?.takeIf { it.isNotEmpty() } ?: return@map p
            filled++
            p.copy(imageUrl = fileUrl(f))
        }
        println("Photo fill: $filled places got a photo from their article; ${missing.size} were still to look up, $looked looked up this run")
        return out
    }

    private fun load(): Map<String, String> = runCatching {
        val f = cacheFile?.takeIf { it.isFile } ?: return@runCatching emptyMap()
        json.decodeFromString<Map<String, String>>(f.readText())
    }.getOrDefault(emptyMap())

    private fun save() {
        val f = cacheFile ?: return
        runCatching { f.parentFile?.mkdirs(); f.writeText(json.encodeToString(cache.toMap())) }
    }

    private fun get(api: String, query: String): String {
        val req = HttpRequest.newBuilder(URI("$api?$query&maxlag=5"))
            .header("User-Agent", "YatriRobot/0.1 (personal non-commercial app)")
            .header("Accept-Encoding", "identity")
            .timeout(Duration.ofMinutes(1)).GET().build()
        repeat(4) { attempt ->
            Thread.sleep(100)
            val res = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() == 200 && !res.body().contains("\"code\":\"maxlag\"")) return res.body()
            if (res.statusCode() != 429 && res.statusCode() != 200 && res.statusCode() < 500) error("HTTP ${res.statusCode()}")
            if (attempt == 3) error("HTTP ${res.statusCode()} after retries")
            val wait = res.headers().firstValue("Retry-After").orElse("").toLongOrNull()?.coerceIn(1, 30) ?: (5L shl attempt)
            Thread.sleep(wait * 1000)
        }
        error("unreachable")
    }

    companion object {
        const val WIKIDATA = "https://www.wikidata.org/w/api.php"
        private val json = Json { ignoreUnknownKeys = true }
        /** Wikipedias tried in this order when there's no English article. */
        private val PREFERRED = listOf("en", "hi", "ta", "ml", "te", "kn", "mr", "bn", "fr", "de", "es", "it", "ja", "zh", "pt", "ru", "nl", "pl", "sv")

        fun fileUrl(file: String) =
            "https://commons.wikimedia.org/wiki/Special:FilePath/" + URLEncoder.encode(file, Charsets.UTF_8).replace("+", "%20")

        fun sitelinksQuery(ids: List<String>) =
            "action=wbgetentities&format=json&props=sitelinks&sitefilter=" +
                URLEncoder.encode(PREFERRED.joinToString("|") { it + "wiki" }, Charsets.UTF_8) +
                "&ids=" + URLEncoder.encode(ids.joinToString("|"), Charsets.UTF_8)

        fun pageImagesQuery(titles: List<String>) =
            "action=query&format=json&formatversion=2&redirects=1&prop=pageimages&piprop=name&pilicense=free&titles=" +
                URLEncoder.encode(titles.joinToString("|"), Charsets.UTF_8)

        /** Item to (wiki, title) for the best Wikipedia article each item has. */
        fun parseSitelinks(body: String): Map<String, Pair<String, String>> {
            val ents = json.parseToJsonElement(body).jsonObject["entities"]?.jsonObject ?: return emptyMap()
            return ents.mapNotNull { (id, e) ->
                val links = e.jsonObject["sitelinks"]?.jsonObject ?: return@mapNotNull null
                val wikis = links.keys.filter { it.endsWith("wiki") && it != "commonswiki" && it != "specieswiki" && "_" !in it }
                    .map { it.removeSuffix("wiki") }
                val wiki = PREFERRED.firstOrNull { it in wikis } ?: wikis.firstOrNull() ?: return@mapNotNull null
                val title = links["${wiki}wiki"]?.jsonObject?.s("title") ?: return@mapNotNull null
                id to (wiki to title)
            }.toMap()
        }

        /** Requested title to lead photo file name, following the wiki's renames and redirects. */
        fun parsePageImages(body: String): Map<String, String> {
            val q = json.parseToJsonElement(body).jsonObject["query"]?.jsonObject ?: return emptyMap()
            val back = mutableMapOf<String, String>()
            for (k in listOf("normalized", "redirects")) q[k]?.jsonArray?.forEach {
                val from = it.jsonObject.s("from")!!; val to = it.jsonObject.s("to")!!
                back[to] = back[from] ?: from
            }
            return q["pages"]?.jsonArray?.mapNotNull { p ->
                val o = p.jsonObject
                val title = o.s("title") ?: return@mapNotNull null
                val img = o.s("pageimage")?.replace('_', ' ') ?: return@mapNotNull null
                (back[title] ?: title) to img
            }?.toMap() ?: emptyMap()
        }

        private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content
    }
}

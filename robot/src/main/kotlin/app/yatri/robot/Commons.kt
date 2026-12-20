package app.yatri.robot

import app.yatri.core.pack.PackDish
import app.yatri.core.pack.PackPlace
import java.net.URI
import java.net.URLDecoder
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
 * Photo credits: each place photo comes from Wikimedia Commons, whose licences ask for the
 * author and licence to be shown. This reads both for every place that has a photo and adds
 * them to the place's attribution line. Any failure leaves the attribution as it was.
 */
class Commons(
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build(),
    private val budget: Duration = Duration.ofMinutes(4),
    /** Credits fetched on earlier runs (kept by CI's cache), keyed by file name; empty means none found. */
    private val cacheFile: java.io.File? = null,
) {
    private val cache: MutableMap<String, String> = loadCache().toMutableMap()
    // Each lookup (dishes, then places) gets its own time budget, counted from when it starts.
    private var deadline = 0L
    private fun inTime() = System.nanoTime() < deadline
    private var errorsShown = 0

    fun credit(places: List<PackPlace>): List<PackPlace> {
        val credits = lookup(places.sortedByDescending { it.popularity }.mapNotNull { it.imageUrl })
        var credited = 0
        val out = places.map { p ->
            val c = p.imageUrl?.let(credits::get) ?: return@map p
            credited++
            p.copy(attribution = "${p.attribution}; photo: $c")
        }
        println("Photo credits: $credited places, cached for next time: ${cache.size}")
        return out
    }

    fun creditDishes(dishes: List<PackDish>): List<PackDish> {
        val credits = lookup(dishes.sortedByDescending { it.popularity }.mapNotNull { it.imageUrl })
        var credited = 0
        val out = dishes.map { d ->
            val c = d.imageUrl?.let(credits::get) ?: return@map d
            credited++
            d.copy(attribution = listOf(d.attribution, "photo: $c").filter { it.isNotEmpty() }.joinToString("; "))
        }
        println("Photo credits: $credited dishes")
        return out
    }

    /** Image URL to credit, for the URLs whose credit is known (fetching what's missing while time allows). */
    private fun lookup(urls: List<String>): Map<String, String> {
        deadline = System.nanoTime() + budget.toNanos()
        val files = urls.mapNotNull(::fileName).distinct()
        files.filter { it !in cache }.chunked(50).forEach { batch ->
            if (!inTime()) return@forEach
            runCatching { parseCredits(get(creditsQuery(batch))) }
                .onSuccess { found -> batch.forEach { f -> cache[f] = found[f] ?: "" } }
                .onFailure { if (errorsShown++ < 5) System.err.println("photo credits failed: ${it::class.simpleName}: ${it.message}") }
        }
        saveCache()
        return urls.mapNotNull { u -> fileName(u)?.let(cache::get)?.takeIf { it.isNotEmpty() }?.let { u to it } }.toMap()
    }

    private fun loadCache(): Map<String, String> = runCatching {
        val f = cacheFile?.takeIf { it.isFile } ?: return@runCatching emptyMap()
        json.decodeFromString<Map<String, String>>(f.readText())
    }.getOrDefault(emptyMap())

    private fun saveCache() {
        val f = cacheFile ?: return
        runCatching { f.parentFile?.mkdirs(); f.writeText(json.encodeToString(cache.toMap())) }
    }

    private fun get(query: String): String {
        val req = HttpRequest.newBuilder(URI("$API?$query&maxlag=5"))
            .header("User-Agent", "YatriRobot/0.1 (personal non-commercial app)")
            .header("Accept-Encoding", "identity")
            .timeout(Duration.ofMinutes(1)).GET().build()
        repeat(4) { attempt ->
            Thread.sleep(250)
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
        const val API = "https://commons.wikimedia.org/w/api.php"
        private val json = Json { ignoreUnknownKeys = true }

        /** "…/Special:FilePath/Taj%20Mahal.jpg" to "Taj Mahal.jpg"; null for anything else. */
        fun fileName(url: String): String? {
            val raw = url.substringAfter("Special:FilePath/", "").substringBefore('?').ifEmpty { return null }
            return URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8).replace('_', ' ')
        }

        fun creditsQuery(files: List<String>) =
            "action=query&format=json&formatversion=2&prop=imageinfo&iiprop=extmetadata" +
                "&iiextmetadatafilter=" + URLEncoder.encode("Artist|LicenseShortName", Charsets.UTF_8) +
                "&titles=" + URLEncoder.encode(files.joinToString("|") { "File:$it" }, Charsets.UTF_8)

        /** File name (without "File:") to "Author, Licence, Wikimedia Commons". */
        fun parseCredits(body: String): Map<String, String> {
            val q = json.parseToJsonElement(body).jsonObject["query"]?.jsonObject ?: return emptyMap()
            val unNormal = q["normalized"]?.jsonArray?.associate { it.jsonObject.s("to")!! to it.jsonObject.s("from")!! } ?: emptyMap()
            return q["pages"]?.jsonArray?.mapNotNull { p ->
                val o = p.jsonObject
                val title = o.s("title") ?: return@mapNotNull null
                val meta = o["imageinfo"]?.jsonArray?.firstOrNull()?.jsonObject?.get("extmetadata")?.jsonObject ?: return@mapNotNull null
                fun field(k: String) = meta[k]?.jsonObject?.s("value")?.let(::plain)?.takeIf { it.isNotEmpty() }
                val licence = field("LicenseShortName") ?: return@mapNotNull null
                val author = field("Artist")?.let { if (it.length > 80) it.take(79).trimEnd() + "…" else it }
                val credit = listOfNotNull(author, licence, "Wikimedia Commons").joinToString(", ")
                (unNormal[title] ?: title).removePrefix("File:") to credit
            }?.toMap() ?: emptyMap()
        }

        /** Commons fields are HTML; keep the words only. */
        fun plain(html: String): String = html.replace(Regex("<[^>]*>"), " ")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ").trim()

        private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.content
    }
}

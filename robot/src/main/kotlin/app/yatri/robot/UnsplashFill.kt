package app.yatri.robot

import app.yatri.core.pack.PackPlace
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Last photo source, for places Wikipedia and Commons gave none: an Unsplash search for the
 * place's name and country. Runs only when the UNSPLASH_ACCESS_KEY secret is set, stays under
 * the free 50 requests an hour, and caches results so each week fills more. Unsplash's rules:
 * show its own image link (hotlinked), and credit "Photo by <name> on Unsplash".
 */
class UnsplashFill(
    private val key: String?,
    private val maxRequests: Int = 45,
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build(),
    private val cacheFile: java.io.File? = null,
) {
    @Serializable data class Hit(val url: String = "", val credit: String = "")

    private val cache: MutableMap<String, Hit> = load().toMutableMap()

    fun fill(places: List<PackPlace>): List<PackPlace> {
        if (key.isNullOrBlank()) { println("Unsplash: no key, skipped"); return places }
        val todo = places.filter { it.imageUrl == null && it.id !in cache }.sortedByDescending { it.popularity }
        var used = 0
        for (p in todo) {
            if (used >= maxRequests) break
            used++
            val r = runCatching { search("${p.name} ${p.country}".trim()) }
            if (r.isFailure) { System.err.println("Unsplash search failed: ${r.exceptionOrNull()?.message}"); if (used > 3) break else continue }
            cache[p.id] = r.getOrNull() ?: Hit()
        }
        save()
        var filled = 0
        val out = places.map { p ->
            val h = cache[p.id]?.takeIf { p.imageUrl == null && it.url.isNotEmpty() } ?: return@map p
            filled++
            p.copy(imageUrl = h.url, attribution = listOf(p.attribution, "photo: ${h.credit}").filter { it.isNotEmpty() }.joinToString("; "))
        }
        println("Unsplash: $filled places have a photo from Unsplash ($used searches this run)")
        return out
    }

    private fun search(q: String): Hit? {
        val req = HttpRequest.newBuilder(URI("https://api.unsplash.com/search/photos?per_page=1&content_filter=high&query=" + URLEncoder.encode(q, Charsets.UTF_8)))
            .header("Authorization", "Client-ID $key")
            .header("Accept-Version", "v1")
            .header("User-Agent", "YatriRobot/0.1 (personal non-commercial app)")
            .timeout(Duration.ofSeconds(30)).GET().build()
        val res = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() != 200) error("HTTP ${res.statusCode()}")
        return parse(res.body())
    }

    private fun load(): Map<String, Hit> = runCatching {
        val f = cacheFile?.takeIf { it.isFile } ?: return@runCatching emptyMap()
        json.decodeFromString<Map<String, Hit>>(f.readText())
    }.getOrDefault(emptyMap())

    private fun save() {
        val f = cacheFile ?: return
        runCatching { f.parentFile?.mkdirs(); f.writeText(json.encodeToString(cache.toMap())) }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** First result: its hotlinked image (sized for phones) and "Photo by <name> on Unsplash". */
        fun parse(body: String): Hit? {
            val first = json.parseToJsonElement(body).jsonObject["results"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
            val raw = first["urls"]?.jsonObject?.get("raw")?.jsonPrimitive?.content ?: return null
            val name = first["user"]?.jsonObject?.get("name")?.jsonPrimitive?.content ?: "Unknown"
            val sep = if ('?' in raw) '&' else '?'
            return Hit("$raw${sep}w=960&fit=max&q=80&fm=jpg", "Photo by $name on Unsplash")
        }
    }
}

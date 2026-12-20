package app.yatri.robot

import app.yatri.core.pack.PackCodec
import app.yatri.core.pack.PackDish
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Packaged chocolates and toffees sold in India from Open Food Facts (data ODbL, photos CC BY-SA):
 * name, brand and pack size, so Cadbury, Amul, Nestlé and Indian toffee brands show size by size.
 * Products marked non-vegetarian, or listing gelatin or meat, are hidden by the food rule.
 * Search is limited to 10 requests a minute, so pages are spaced out; the last good list is kept.
 */
class OpenFoodFacts(
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build(),
    private val cacheFile: File? = null,
    private val pagesPerCategory: Int = 4,
) {
    private val serializer = ListSerializer(PackDish.serializer())

    fun sweets(): List<PackDish> {
        // Each page on its own: a busy moment loses that page, not the whole list.
        val found = CATEGORIES.flatMap { cat ->
            val got = mutableListOf<PackDish>()
            for (page in 1..pagesPerCategory) {
                Thread.sleep(PAUSE_MS)
                val items = runCatching { parse(get(searchUrl(cat, page))) }
                    .onFailure { System.err.println("Open Food Facts $cat page $page failed: ${it.message}") }
                    .getOrNull() ?: continue
                if (items.isEmpty()) break
                got += items
            }
            got
        }
        val unique = found.distinctBy { "${it.name.lowercase()}|${it.summary.lowercase()}" }
        if (unique.isNotEmpty()) {
            runCatching { cacheFile?.apply { parentFile?.mkdirs() }?.writeText(PackCodec.json.encodeToString(serializer, unique)) }
            println("Open Food Facts sweets: ${unique.size}")
            return unique
        }
        val kept = runCatching { cacheFile?.takeIf { it.isFile }?.let { PackCodec.json.decodeFromString(serializer, it.readText()) } }.getOrNull().orEmpty()
        println("Open Food Facts sweets: using the last good list (${kept.size})")
        return kept
    }

    private fun get(url: String): String {
        val req = HttpRequest.newBuilder(URI(url))
            .header("User-Agent", "YatriRobot/0.1 (personal non-commercial app)")
            .timeout(Duration.ofMinutes(1)).GET().build()
        // 503 means the site is busy for everyone; wait and try again twice.
        repeat(3) { attempt ->
            val res = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() == 200) return res.body()
            if (attempt == 2 || (res.statusCode() != 503 && res.statusCode() != 429)) error("HTTP ${res.statusCode()}")
            Thread.sleep(20_000L * (attempt + 1))
        }
        error("unreachable")
    }

    companion object {
        private const val PAUSE_MS = 7_000L // stays under 10 searches a minute
        val CATEGORIES = listOf("Chocolates", "Candies")
        private val json = Json { ignoreUnknownKeys = true }
        private const val FIELDS = "code,product_name,product_name_en,brands,quantity,labels_tags,ingredients_analysis_tags,ingredients_text_en,ingredients_text,image_front_url"

        fun searchUrl(category: String, page: Int) =
            "https://world.openfoodfacts.org/api/v2/search?categories_tags_en=" + URLEncoder.encode(category, Charsets.UTF_8) +
                "&countries_tags_en=India&fields=$FIELDS&page_size=100&page=$page&sort_by=unique_scans_n"

        fun parse(body: String): List<PackDish> {
            val products = json.parseToJsonElement(body).jsonObject["products"]?.jsonArray ?: return emptyList()
            val n = products.size.coerceAtLeast(1)
            return products.mapIndexedNotNull { i, p ->
                val o = p.jsonObject
                val code = o.s("code")?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                val name = (o.s("product_name_en") ?: o.s("product_name"))?.trim()?.takeIf { it.length >= 2 } ?: return@mapIndexedNotNull null
                val brand = o.s("brands")?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                val size = o.s("quantity")?.trim()?.takeIf { it.isNotEmpty() }
                PackDish(
                    id = "off:$code", name = name, country = "India",
                    proteins = classify(o.tags("labels_tags") + o.tags("ingredients_analysis_tags"), o.s("ingredients_text_en") ?: o.s("ingredients_text") ?: ""),
                    summary = listOfNotNull(brand?.let { "By $it." }, size?.let { "Pack: $it." }).joinToString(" "),
                    imageUrl = o.s("image_front_url")?.takeIf { it.startsWith("https://") },
                    // Most scanned first, below the well-known Wikidata entries.
                    popularity = 0.5 * (1.0 - i.toDouble() / n),
                    attribution = "Open Food Facts (ODbL)" + if (o.s("image_front_url") != null) "; photo: Open Food Facts contributors, CC BY-SA" else "",
                    kind = PackDish.SWEET,
                )
            }
        }

        /** Non-veg marks, gelatin or meat in the ingredients hide it (empty = unknown); otherwise veg. */
        fun classify(tags: List<String>, ingredients: String): List<String> {
            val t = ingredients.lowercase()
            if (tags.any { it.contains("non-vegetarian") }) return emptyList()
            if (Regex("\\b(gelatin|gelatine|lard|pork|beef|e441)\\b").containsMatchIn(t)) return emptyList()
            return listOf("VEG")
        }

        private fun JsonObject.s(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
        private fun JsonObject.tags(k: String) = (this[k] as? JsonArray)?.mapNotNull { it.jsonPrimitive.content } ?: emptyList()
    }
}

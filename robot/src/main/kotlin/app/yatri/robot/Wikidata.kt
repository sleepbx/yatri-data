package app.yatri.robot

import app.yatri.core.pack.PackPlace
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One query per category. Wikidata data is CC0.
 * [match] is the SPARQL that binds ?item to the category. Big classes use a direct
 * P31 match (a subclass walk times out); classes whose id we are unsure of match by English label.
 */
data class Category(val kind: String, val tags: List<String>, val match: String, val limit: Int, val key: String = kind)

object Categories {
    private fun walk(cls: String) = "?item wdt:P31/wdt:P279* $cls."
    private fun direct(cls: String) = "?item wdt:P31 $cls."
    private fun label(name: String) = "?item wdt:P31 ?cls. ?cls rdfs:label \"$name\"@en."

    // Q842402 Hindu temple. Covers India and old temples abroad (Angkor, Prambanan...).
    val HINDU_TEMPLE = Category("TEMPLE", listOf("temple", "hindu"), walk("wd:Q842402"), 20000)
    val NATIONAL_PARK = Category("PARK", listOf("park", "nature"), walk("wd:Q46169"), 8000)
    val HILL_STATION = Category("HILL", listOf("hills"), label("hill station"), 2000)
    val FORT = Category("FORT", listOf("fort", "history"), direct("wd:Q57821"), 8000)
    val WATERFALL = Category("NATURE", listOf("waterfall", "nature"), direct("wd:Q34038"), 4000)
    val BEACH = Category("BEACH", listOf("beach"), direct("wd:Q40080"), 4000)

    /**
     * Cities, towns and villages that have an English Wikivoyage guide: a good test of "worth visiting",
     * and it brings both famous cities (Agra, London) and little-known towns (Ziro, Hampi).
     * Types: city, big city, town, capital, municipality, village, human settlement and common local variants.
     */
    val CITY = Category(
        "CITY", listOf("city"),
        "?wv schema:about ?item; schema:isPartOf <https://en.wikivoyage.org/>. ?item wdt:P31 ?t. " +
            "VALUES ?t { wd:Q515 wd:Q1549591 wd:Q3957 wd:Q5119 wd:Q15284 wd:Q532 wd:Q486972 wd:Q1637706 wd:Q200250 " +
            "wd:Q2264924 wd:Q747074 wd:Q123705 wd:Q1093829 wd:Q5084 wd:Q3374262 wd:Q1115575 wd:Q7930989 wd:Q1266818 }",
        14000,
    )

    /** UNESCO World Heritage sites (P1435 = heritage designation). Brings the Taj Mahal, Agra Fort, Hampi... */
    val HERITAGE = Category("MONUMENT", listOf("heritage", "history", "unesco"), "?item wdt:P1435 wd:Q9259.", 4000, key = "HERITAGE")

    /** Tourist attractions, palaces and well-known museums worldwide. */
    val ATTRACTION = Category("MONUMENT", listOf("attraction", "sightseeing"), direct("wd:Q570116"), 12000, key = "ATTRACTION")
    val PALACE = Category("MONUMENT", listOf("palace", "history"), direct("wd:Q16560"), 6000, key = "PALACE")
    val MUSEUM = Category("MONUMENT", listOf("museum"), "?item wdt:P31 wd:Q33506; wikibase:sitelinks ?l. FILTER(?l >= 12)", 6000, key = "MUSEUM")
    /** Nature beyond parks: lakes, caves, zoos and botanical gardens, valleys and glaciers. */
    val LAKE = Category("NATURE", listOf("lake", "nature"), "?item wdt:P31 wd:Q23397; wikibase:sitelinks ?l. FILTER(?l >= 8)", 6000, key = "LAKE")
    val CAVE = Category("NATURE", listOf("cave", "nature"), direct("wd:Q35509"), 3000, key = "CAVE")
    val ZOO = Category("PARK", listOf("zoo", "wildlife"), direct("wd:Q43501"), 2000, key = "ZOO")
    val GARDEN = Category("PARK", listOf("garden", "nature"), direct("wd:Q167346"), 3000, key = "GARDEN")
    val VALLEY = Category("NATURE", listOf("valley", "nature"), "?item wdt:P31 wd:Q39816; wikibase:sitelinks ?l. FILTER(?l >= 6)", 3000, key = "VALLEY")

    /** India's own nature, with no fame cut-off, so the little-known spots come in too (Q668 = India). */
    private fun inIndia(match: String) = "$match ?item wdt:P17 wd:Q668."
    val INDIA_PEAK = Category("HILL", listOf("hills", "peak", "nature"), inIndia("?item wdt:P31 wd:Q8502."), 3000, key = "INDIA_PEAK")
    val INDIA_LAKE = Category("NATURE", listOf("lake", "nature"), inIndia("?item wdt:P31 wd:Q23397."), 3000, key = "INDIA_LAKE")
    val INDIA_ISLAND = Category("BEACH", listOf("island", "beach", "nature"), inIndia("?item wdt:P31 wd:Q23442."), 1500, key = "INDIA_ISLAND")
    val INDIA_DAM = Category("NATURE", listOf("dam", "backwater", "nature"), inIndia("?item wdt:P31 wd:Q12323."), 1500, key = "INDIA_DAM")
    val INDIA_SANCTUARY = Category("PARK", listOf("wildlife", "sanctuary", "nature"),
        inIndia("?item wdt:P31 ?cls. ?cls rdfs:label ?l. FILTER(?l IN (\"wildlife sanctuary\"@en, \"tiger reserve\"@en, \"bird sanctuary\"@en, \"biosphere reserve\"@en))"),
        2000, key = "INDIA_SANCTUARY")
    val INDIA_RIVER_SPOT = Category("NATURE", listOf("ghat", "river", "nature"), inIndia("?item wdt:P31 ?cls. ?cls rdfs:label \"ghat\"@en."), 1000, key = "INDIA_GHAT")

    val ALL = listOf(
        HINDU_TEMPLE, NATIONAL_PARK, HILL_STATION, FORT, WATERFALL, BEACH, CITY, HERITAGE,
        ATTRACTION, PALACE, MUSEUM, LAKE, CAVE, ZOO, GARDEN, VALLEY,
        INDIA_PEAK, INDIA_LAKE, INDIA_ISLAND, INDIA_DAM, INDIA_SANCTUARY, INDIA_RIVER_SPOT,
    )
}

class Wikidata(
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build(),
    private val endpoint: String = "https://query.wikidata.org/sparql",
) {
    fun query(c: Category): String = """
        SELECT ?item ?itemLabel ?itemDescription ?countryLabel ?region ?regionLabel ?coord ?image ?links WHERE {
          ${c.match}
          ?item wdt:P625 ?coord; wikibase:sitelinks ?links.
          OPTIONAL { ?item wdt:P17 ?country. }
          OPTIONAL { ?item wdt:P131 ?region. }
          OPTIONAL { ?item wdt:P18 ?image. }
          SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
        } ORDER BY DESC(?links) LIMIT ${c.limit}
    """.trimIndent()

    fun fetch(c: Category): String = run(query(c), c.key)

    fun run(sparql: String, what: String, timeout: Duration = Duration.ofMinutes(5), tries: Int = 2): String {
        val url = "$endpoint?format=json&query=" + URLEncoder.encode(sparql, Charsets.UTF_8)
        val req = HttpRequest.newBuilder(URI(url))
            .header("Accept", "application/sparql-results+json")
            .header("User-Agent", "YatriRobot/0.1 (personal non-commercial app)")
            .timeout(timeout).GET().build()
        // The query service sometimes answers 500 or 429 on a busy moment; try once more after a pause.
        // (A failed place query falls back to the last good result, so long retries aren't worth the build time.)
        repeat(tries) { attempt ->
            val res = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() == 200) return res.body()
            if (attempt == tries - 1 || (res.statusCode() != 429 && res.statusCode() < 500)) error("Wikidata ${res.statusCode()} for $what")
            Thread.sleep(15_000L)
        }
        error("unreachable")
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val POINT = Regex("""Point\(([-\d.]+) ([-\d.]+)\)""")

        /** Parse SPARQL JSON into places; drops rows without a usable name or point. Dedupes by QID. */
        fun parse(body: String, c: Category): List<PackPlace> {
            val rows = json.parseToJsonElement(body).jsonObject["results"]!!.jsonObject["bindings"]!!.jsonArray
            val maxLinks = rows.maxOfOrNull { it.jsonObject.v("links")?.toDoubleOrNull() ?: 0.0 }?.coerceAtLeast(1.0) ?: 1.0
            val seen = HashSet<String>()
            return rows.mapNotNull { r ->
                val o = r.jsonObject
                val id = o.v("item")?.substringAfterLast('/') ?: return@mapNotNull null
                if (!seen.add(id)) return@mapNotNull null
                val name = o.v("itemLabel")?.takeUnless { it == id } ?: return@mapNotNull null
                val m = POINT.find(o.v("coord") ?: "") ?: return@mapNotNull null
                val links = o.v("links")?.toDoubleOrNull() ?: 0.0
                PackPlace(
                    id = id, name = name, kind = c.kind,
                    country = o.v("countryLabel") ?: "",
                    region = o.v("regionLabel"),
                    lon = m.groupValues[1].toDouble(), lat = m.groupValues[2].toDouble(),
                    summary = o.v("itemDescription") ?: "",
                    // The P131 (city or district) item rides along as a tag until States resolves it.
                    tags = c.tags + listOfNotNull(o.v("region")?.substringAfterLast('/')?.let { States.TAG + it }),
                    popularity = links / maxLinks,
                    imageUrl = o.v("image")?.replace("http://", "https://"),
                    attribution = "Wikidata (CC0)",
                )
            }
        }

        private fun JsonObject.v(k: String) = this[k]?.jsonObject?.get("value")?.jsonPrimitive?.content
    }
}

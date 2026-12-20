package app.yatri.robot

import app.yatri.core.pack.PackDish
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Famous dishes by country (Wikidata, CC0), tagged with what they're made from. */
object Dishes {
    val QUERY = """
        SELECT ?item ?name ?desc ?country ?image ?links (GROUP_CONCAT(DISTINCT ?ing; separator="|") AS ?ings) WHERE {
          ?item wdt:P31 wd:Q746549; wdt:P495 ?c; wikibase:sitelinks ?links.
          FILTER(?links >= 4)
          ?item rdfs:label ?name. FILTER(LANG(?name) = "en")
          ?c rdfs:label ?country. FILTER(LANG(?country) = "en")
          OPTIONAL { ?item schema:description ?desc. FILTER(LANG(?desc) = "en") }
          OPTIONAL { ?item wdt:P18 ?image. }
          OPTIONAL { ?item wdt:P186|wdt:P527 ?i. ?i rdfs:label ?ing. FILTER(LANG(?ing) = "en") }
        } GROUP BY ?item ?name ?desc ?country ?image ?links ORDER BY DESC(?links) LIMIT 6000
    """.trimIndent()

    private val RULES = listOf(
        "PORK" to listOf("pork", "bacon", "ham", "lard", "pig", "sausage", "chorizo", "prosciutto", "pancetta", "salami"),
        "BEEF" to listOf("beef", "veal", "steak", "cattle", "ox "),
        "CHICKEN" to listOf("chicken", "poultry", "hen"),
        "MUTTON" to listOf("mutton", "lamb", "goat", "sheep"),
        "SEAFOOD" to listOf("fish", "prawn", "shrimp", "crab", "lobster", "squid", "seafood", "mussel", "clam", "oyster", "tuna", "salmon"),
        "EGG" to listOf("egg"),
        "OTHER" to listOf("duck", "turkey", "rabbit", "venison", "meat"),
    )

    /**
     * Proteins from ingredients, name and description. Two or more known ingredients and no meat, or clear veg words → VEG.
     * No ingredient data and no clue in the text → empty (unknown), which the app hides.
     */
    fun classify(name: String, desc: String, ingredients: List<String>): List<String> {
        val text = (listOf(name, desc) + ingredients).joinToString(" ").lowercase() + " "
        val found = RULES.filter { (_, words) -> words.any { w -> Regex("\\b${Regex.escape(w.trim())}").containsMatchIn(text) } }
            .map { it.first }.toMutableList()
        // "meat" alone is too vague once a specific meat is known
        if (found.size > 1) found.remove("OTHER")
        if (found.isNotEmpty()) return found
        // Only clear signs count as veg: a hidden dish is better than a wrong one.
        val vegHint = Regex("\\b(vegetarian|vegan|lentil|dal|paneer|dessert)").containsMatchIn(text)
        return if (ingredients.size >= 2 || vegHint) listOf("VEG") else emptyList()
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(body: String): List<PackDish> {
        val rows = json.parseToJsonElement(body).jsonObject["results"]!!.jsonObject["bindings"]!!.jsonArray
        val max = rows.maxOfOrNull { it.jsonObject.v("links")?.toDoubleOrNull() ?: 0.0 }?.coerceAtLeast(1.0) ?: 1.0
        val seen = HashSet<String>()
        return rows.mapNotNull { r ->
            val o = r.jsonObject
            val id = o.v("item")?.substringAfterLast('/') ?: return@mapNotNull null
            if (!seen.add(id)) return@mapNotNull null
            val name = o.v("name") ?: return@mapNotNull null
            val desc = o.v("desc") ?: ""
            val ings = o.v("ings")?.split("|")?.filter { it.isNotBlank() } ?: emptyList()
            PackDish(
                id = id, name = name, country = o.v("country") ?: "",
                proteins = classify(name, desc, ings), summary = desc,
                imageUrl = o.v("image")?.replace("http://", "https://"),
                popularity = (o.v("links")?.toDoubleOrNull() ?: 0.0) / max,
                attribution = "Wikidata (CC0)",
            )
        }
    }

    private fun JsonObject.v(k: String) = this[k]?.jsonObject?.get("value")?.jsonPrimitive?.content
}

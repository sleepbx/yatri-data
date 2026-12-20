package app.yatri.robot

import app.yatri.core.pack.PackDish
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Chocolates and toffees (Wikidata, CC0): chocolate bars, toffees and chocolate or sweet brands,
 * plus everything Wikidata lists as made by or sold under Cadbury. Stored as dishes of kind "sweet".
 */
object Sweets {
    val QUERY = """
        SELECT ?item ?name ?desc ?country ?brand ?image ?links (GROUP_CONCAT(DISTINCT ?ing; separator="|") AS ?ings) WHERE {
          {
            VALUES ?clsName { "chocolate bar"@en "toffee"@en "candy bar"@en "chocolate brand"@en "brand of chocolate"@en
                              "confectionery brand"@en "chocolate"@en "candy"@en "eclair"@en }
            ?cls rdfs:label ?clsName.
            ?item wdt:P31 ?cls.
          } UNION {
            ?maker rdfs:label "Cadbury"@en.
            ?item wdt:P176|wdt:P1716 ?maker.
          }
          ?item wikibase:sitelinks ?links.
          ?item rdfs:label ?name. FILTER(LANG(?name) = "en")
          OPTIONAL { ?item wdt:P495|wdt:P17 ?c. ?c rdfs:label ?country. FILTER(LANG(?country) = "en") }
          OPTIONAL { ?item wdt:P1716|wdt:P176 ?b. ?b rdfs:label ?brand. FILTER(LANG(?brand) = "en") }
          OPTIONAL { ?item schema:description ?desc. FILTER(LANG(?desc) = "en") }
          OPTIONAL { ?item wdt:P18 ?image. }
          OPTIONAL { ?item wdt:P186|wdt:P527 ?i. ?i rdfs:label ?ing. FILTER(LANG(?ing) = "en") }
        } GROUP BY ?item ?name ?desc ?country ?brand ?image ?links ORDER BY DESC(?links) LIMIT 3000
    """.trimIndent()

    /**
     * Chocolate and toffee are veg, except where the name, description or listed ingredients point to gelatin
     * (often from pork or beef) or to meat: those stay unknown or meat-tagged, so the food rule hides them.
     */
    fun classify(name: String, desc: String, ingredients: List<String>): List<String> {
        val text = (listOf(name, desc) + ingredients).joinToString(" ").lowercase()
        val meat = Dishes.classify(name, desc, ingredients).filter { it == "PORK" || it == "BEEF" || it == "OTHER" }
        if (meat.isNotEmpty()) return meat
        if (Regex("\\b(gelatin|gelatine|marshmallow|gumm(y|ies)|jell(y|ies)|lard)").containsMatchIn(text)) return emptyList()
        return listOf("VEG")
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
            if (Regex("^Q\\d+$").matches(name)) return@mapNotNull null
            val desc = o.v("desc") ?: ""
            val brand = o.v("brand")?.takeIf { !it.equals(name, true) }
            val ings = o.v("ings")?.split("|")?.filter { it.isNotBlank() } ?: emptyList()
            PackDish(
                id = id, name = name, country = o.v("country") ?: "",
                proteins = classify(name, desc, ings),
                summary = listOfNotNull(brand?.let { "By $it." }, desc.replaceFirstChar { it.uppercase() }.ifBlank { null }).joinToString(" "),
                imageUrl = o.v("image")?.replace("http://", "https://"),
                popularity = (o.v("links")?.toDoubleOrNull() ?: 0.0) / max,
                attribution = "Wikidata (CC0)",
                kind = PackDish.SWEET,
            )
        }
    }

    private fun JsonObject.v(k: String) = this[k]?.jsonObject?.get("value")?.jsonPrimitive?.content
}

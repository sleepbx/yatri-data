package app.yatri.robot

import app.yatri.core.pack.PackPlace
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Wikidata's "located in" (P131) is usually a city or district, not a state. This step looks up
 * the first-level division (an Indian state, a US state, an English region...) for each one, so
 * places group by state, and keeps the city or district name as a tag so searching "Agra" finds
 * everything in Agra. Results are cached, so each build only asks about new ones.
 */
class States(
    private val wd: Wikidata,
    private val cacheFile: File? = null,
    budgetMinutes: Long = 4,
) {
    private val deadline = System.nanoTime() + budgetMinutes * 60_000_000_000L
    private val json = Json { ignoreUnknownKeys = true }

    /** QID of a P131 item -> [city or district label, state label]; state may be "". */
    private val cache = HashMap<String, List<String>>(load())

    fun resolve(places: List<PackPlace>): List<PackPlace> {
        val wanted = places.mapNotNull { regionQid(it) }.distinct().filter { it !in cache }
        for (batch in wanted.chunked(150)) {
            if (System.nanoTime() > deadline) { println("States: time budget used, ${wanted.size - batch.size} left for next build"); break }
            runCatching { cache.putAll(parse(wd.run(query(batch), "STATES", java.time.Duration.ofSeconds(70), tries = 1))) }
                .onFailure { System.err.println("States batch failed: ${it.message}") }
            batch.filter { it !in cache }.forEach { cache[it] = emptyList() } // not found: don't ask again this build
        }
        save()
        val out = places.map { apply(it, cache) }
        println("States: ${wanted.size} new areas looked up; ${out.count { it.tags.size > 0 && it.region != null }} places have a region, " +
            "${places.count { p -> regionQid(p)?.let { cache[it]?.getOrNull(1)?.isNotEmpty() } == true }} placed in a state")
        return out
    }

    private fun load(): Map<String, List<String>> = runCatching {
        cacheFile?.takeIf { it.isFile }?.let { f ->
            json.parseToJsonElement(f.readText()).jsonObject.mapValues { (_, v) -> v.jsonArray.map { it.jsonPrimitive.content } }
                .filterValues { it.size == 2 && it[1].isNotEmpty() } // areas with no state found are asked again
        }
    }.getOrNull() ?: emptyMap()

    private fun save() = runCatching {
        cacheFile?.apply { parentFile?.mkdirs() }?.writeText(
            JsonObject(cache.filterValues { it.size == 2 && it[1].isNotEmpty() }.mapValues { (_, v) -> kotlinx.serialization.json.JsonArray(v.map { JsonPrimitive(it) }) }).toString(),
        )
    }

    companion object {
        const val TAG = "rq:"

        fun regionQid(p: PackPlace): String? = p.tags.firstOrNull { it.startsWith(TAG) }?.removePrefix(TAG)

        fun query(qids: List<String>) = """
            SELECT ?a ?aLabel ?sLabel WHERE {
              VALUES ?a { ${qids.joinToString(" ") { "wd:$it" }} }
              OPTIONAL { ?a wdt:P131* ?s. ?s wdt:P131 ?c. ?c wdt:P31 wd:Q6256. }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
            }
        """.trimIndent()

        fun parse(body: String): Map<String, List<String>> {
            val rows = Json.parseToJsonElement(body).jsonObject["results"]!!.jsonObject["bindings"]!!.jsonArray
            val out = LinkedHashMap<String, List<String>>()
            for (r in rows) {
                val o = r.jsonObject
                val id = o.v("a")?.substringAfterLast('/') ?: continue
                val label = o.v("aLabel")?.takeUnless { it == id } ?: ""
                val state = o.v("sLabel")?.takeUnless { it.startsWith("Q") && it.drop(1).all(Char::isDigit) } ?: ""
                val old = out[id]
                if (old == null || (old[1].isEmpty() && state.isNotEmpty())) out[id] = listOf(label, state)
            }
            return out
        }

        /** Sets the region to the state and keeps the city or district as a plain tag. */
        fun apply(p: PackPlace, known: Map<String, List<String>>): PackPlace {
            val qid = regionQid(p)
            val tags = p.tags.filterNot { it.startsWith(TAG) }
            val (city, state) = qid?.let { known[it] }?.takeIf { it.size == 2 } ?: return p.copy(tags = tags)
            val cityTag = city.takeIf { it.isNotBlank() && it != state }
            return p.copy(region = state.ifBlank { p.region }, tags = tags + listOfNotNull(cityTag))
        }

        private fun JsonObject.v(k: String) = this[k]?.jsonObject?.get("value")?.jsonPrimitive?.content
    }
}

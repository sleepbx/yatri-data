package app.yatri.core.pack.osm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** OpenStreetMap Overpass API (ODbL): query text and response parsing, no networking here. */
object Overpass {
    const val ENDPOINT = "https://overpass-api.de/api/interpreter"

    data class OsmEat(val name: String, val cuisine: List<String>, val vegOnly: Boolean, val vegOptions: Boolean, val lat: Double, val lon: Double)

    fun eatQuery(lat: Double, lon: Double, radiusM: Int): String =
        """[out:json][timeout:20];nwr["amenity"~"^(restaurant|cafe|fast_food|food_court)$"]["name"](around:$radiusM,$lat,$lon);out center 80;"""

    fun parseEat(body: String): List<OsmEat> {
        val root = Json.parseToJsonElement(body).jsonObject
        return root["elements"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el.jsonObject
            val tags = o["tags"]?.jsonObject ?: return@mapNotNull null
            fun tag(k: String) = tags[k]?.jsonPrimitive?.contentOrNull
            val name = tag("name:en") ?: tag("name") ?: return@mapNotNull null
            val point = (o["center"] as? JsonObject) ?: o
            val lat = point["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val lon = point["lon"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val veg = tag("diet:vegetarian")
            OsmEat(
                name = name,
                cuisine = tag("cuisine")?.split(';')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }.orEmpty(),
                vegOnly = veg == "only",
                vegOptions = veg == "only" || veg == "yes",
                lat = lat, lon = lon,
            )
        }.distinctBy { it.name to (it.lat * 1e4).toLong() }
    }

    data class OsmViewpoint(val name: String?, val lat: Double, val lon: Double)

    fun viewpointQuery(lat: Double, lon: Double, radiusM: Int): String =
        """[out:json][timeout:20];nwr["tourism"="viewpoint"](around:$radiusM,$lat,$lon);out center 60;"""

    /** Viewpoints often have no name, so name is optional here. */
    fun parseViewpoints(body: String): List<OsmViewpoint> =
        Json.parseToJsonElement(body).jsonObject["elements"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el.jsonObject
            val tags = o["tags"]?.jsonObject
            val name = tags?.let { it["name:en"] ?: it["name"] }?.jsonPrimitive?.contentOrNull
            val point = (o["center"] as? JsonObject) ?: o
            val lat = point["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val lon = point["lon"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            OsmViewpoint(name, lat, lon)
        }
}

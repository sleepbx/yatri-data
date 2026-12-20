package app.yatri.core.pack.hike

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Open-Meteo elevation (free, non-commercial) and OSM hiking routes via Overpass. Parsing only. */
object HikeApis {
    fun elevationUrl(lat: Double, lon: Double) = "https://api.open-meteo.com/v1/elevation?latitude=$lat&longitude=$lon"

    fun parseElevation(body: String): Int? =
        Json.parseToJsonElement(body).jsonObject["elevation"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.doubleOrNull?.toInt()

    fun trailsQuery(lat: Double, lon: Double, radiusM: Int = 10_000) =
        """[out:json][timeout:20];relation["route"="hiking"]["name"](around:$radiusM,$lat,$lon);out tags 25;"""

    data class Trail(val name: String, val distanceKm: Double?)

    fun parseTrails(body: String): List<Trail> =
        Json.parseToJsonElement(body).jsonObject["elements"]?.jsonArray.orEmpty().mapNotNull { el ->
            val tags = el.jsonObject["tags"] as? JsonObject ?: return@mapNotNull null
            fun t(k: String) = tags[k]?.jsonPrimitive?.contentOrNull
            val name = t("name:en") ?: t("name") ?: return@mapNotNull null
            // OSM distance is usually km, sometimes "12 km" or "12.5".
            val km = t("distance")?.replace("km", "")?.trim()?.replace(',', '.')?.toDoubleOrNull()
            Trail(name, km)
        }.distinctBy { it.name }
}

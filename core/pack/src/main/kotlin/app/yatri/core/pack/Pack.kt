package app.yatri.core.pack

import kotlinx.serialization.Serializable

/**
 * The data pack the app downloads. Bump [SCHEMA] when fields change; the app
 * refuses packs with a newer schema than it knows and keeps its current data.
 */
@Serializable
data class Pack(
    val schema: Int = SCHEMA,
    val generatedAt: String,
    val places: List<PackPlace>,
    val dishes: List<PackDish> = emptyList(),
) {
    companion object { const val SCHEMA = 1 }
}

@Serializable
data class PackPlace(
    val id: String,          // Wikidata QID
    val name: String,
    val kind: String,        // matches app PlaceKind
    val country: String,
    val region: String? = null,
    val lat: Double,
    val lon: Double,
    val summary: String,
    val tags: List<String>,
    val months: String = "111111111111", // 0..2 per month; filled by the climate step
    val popularity: Double,  // 0..1
    val imageUrl: String? = null,
    val attribution: String,
)

@Serializable
data class PackDish(
    val id: String,
    val name: String,
    val country: String,
    val proteins: List<String>, // app Protein names; empty = unknown (hidden by the food rule)
    val summary: String,
    val imageUrl: String? = null,
    val popularity: Double,
    val attribution: String = "",
    /** "dish", or "sweet" for chocolates and toffees. */
    val kind: String = DISH,
) {
    companion object {
        const val DISH = "dish"
        const val SWEET = "sweet"
    }
}

object PackCodec {
    val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    fun decode(text: String): Pack = json.decodeFromString(Pack.serializer(), text)
    fun encode(pack: Pack): String = json.encodeToString(Pack.serializer(), pack)
}

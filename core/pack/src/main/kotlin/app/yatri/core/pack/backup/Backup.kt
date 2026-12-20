package app.yatri.core.pack.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The user's own data as one JSON file, for moving to a new phone.
 * Places and dishes are not included: they come with the app.
 * The AI key is not included: it is locked to this phone's keystore, so it is entered again.
 * Bump [Backup.VERSION] and keep reading older versions when a field changes.
 */
@Serializable
data class BackupDoc(
    val version: Int = Backup.VERSION,
    val createdAtMillis: Long,
    val eggAllowed: Boolean = false,
    val interactions: List<BInteraction> = emptyList(),
    val trips: List<BTrip> = emptyList(),
    val tripPhotos: List<BTripPhoto> = emptyList(),
    val tripStops: List<BTripStop> = emptyList(),
    val expenses: List<BExpense> = emptyList(),
    val savings: BSavings? = null,
    val bucket: List<BBucket> = emptyList(),
    val diary: List<BDiary> = emptyList(),
    val reminders: List<BReminder> = emptyList(),
)

@Serializable data class BInteraction(val itemId: String, val tags: String, val type: String, val rating: Int? = null, val epochDay: Long)
@Serializable data class BTrip(val id: Long, val name: String, val startEpochDay: Long? = null, val budgetInr: Int, val notes: String = "", val status: String, val days: Int = 0)
@Serializable data class BTripPhoto(val tripId: Long, val uri: String, val addedEpochDay: Long)
@Serializable data class BTripStop(val tripId: Long, val placeId: String, val position: Int)
@Serializable data class BExpense(val tripId: Long, val payer: String, val amountInr: Int, val note: String = "", @SerialName("sharedBy") val sharedBy: List<String>)
@Serializable data class BSavings(val savedInr: Int, val monthlyInr: Int)
@Serializable data class BBucket(val placeId: String? = null, val title: String, val addedEpochDay: Long, val doneEpochDay: Long? = null)
@Serializable data class BDiary(val dishName: String, val dishId: String? = null, val place: String = "", val rating: Int, val note: String = "", val epochDay: Long)
@Serializable data class BReminder(val title: String, val atEpochMillis: Long, val placeId: String? = null)

class BackupFormatException(message: String) : Exception(message)

object Backup {
    const val VERSION = 1
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }

    fun encode(doc: BackupDoc): String = json.encodeToString(BackupDoc.serializer(), doc)

    /** Reads a backup file. Rejects files from a newer app version and anything that isn't a Yatri backup. */
    fun decode(text: String): BackupDoc {
        val doc = runCatching { json.decodeFromString(BackupDoc.serializer(), text) }
            .getOrElse { throw BackupFormatException("This file isn't a Yatri backup.") }
        if (doc.version > VERSION) throw BackupFormatException("This backup is from a newer Yatri. Update the app first.")
        val tripIds = doc.trips.map { it.id }.toSet()
        if (doc.tripPhotos.any { it.tripId !in tripIds } || doc.tripStops.any { it.tripId !in tripIds } || doc.expenses.any { it.tripId !in tripIds }) {
            throw BackupFormatException("This backup is damaged (a photo or cost points to a missing trip).")
        }
        return doc
    }

    /** A short line for the restore question, like "3 trips, 12 diary entries, 40 saves and visits". */
    fun describe(doc: BackupDoc): String = listOf(
        doc.trips.size to "trip", doc.diary.size to "diary entry", doc.bucket.size to "bucket list item",
        doc.interactions.size to "save, visit or rating", doc.reminders.size to "reminder",
    ).filter { it.first > 0 }.joinToString(", ") { (n, w) -> "$n ${plural(w, n)}" }.ifEmpty { "nothing yet" }

    private fun plural(word: String, n: Int) = when {
        n == 1 -> word
        word.endsWith("entry") -> word.dropLast(1) + "ies"
        word.endsWith("rating") -> word.replace("save, visit or rating", "saves, visits and ratings")
        else -> word + "s"
    }
}

package app.yatri.core.pack.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    private val doc = BackupDoc(
        createdAtMillis = 1L, eggAllowed = true,
        interactions = listOf(BInteraction("p1", "temple\nhindu", "VISIT", null, 20000)),
        trips = listOf(BTrip(7, "Hampi", 20100, 20000, "", "PLANNED")),
        tripPhotos = listOf(BTripPhoto(7, "content://x", 20000)),
        expenses = listOf(BExpense(7, "Sru", 900, "bus", listOf("Sru", "Ravi"))),
        savings = BSavings(15000, 2000),
        diary = listOf(BDiary("Dosa", null, "Murugan Idli", 5, "", 20001), BDiary("Biryani", null, "", 4, "", 20002)),
    )

    @Test fun roundTrip() {
        assertEquals(doc, Backup.decode(Backup.encode(doc)))
        assertEquals("1 trip, 2 diary entries, 1 save, visit or rating", Backup.describe(doc))
        assertEquals("nothing yet", Backup.describe(BackupDoc(createdAtMillis = 0)))
    }

    @Test fun rejectsBadFiles() {
        assertThrows(BackupFormatException::class.java) { Backup.decode("{\"hello\":1}") }
        assertThrows(BackupFormatException::class.java) { Backup.decode("not json") }
        assertThrows(BackupFormatException::class.java) { Backup.decode(Backup.encode(doc.copy(version = 99))) }
        assertThrows(BackupFormatException::class.java) { Backup.decode(Backup.encode(doc.copy(trips = emptyList()))) }
    }
}

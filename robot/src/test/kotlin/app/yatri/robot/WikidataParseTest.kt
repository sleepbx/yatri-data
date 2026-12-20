package app.yatri.robot

import app.yatri.core.pack.PackPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WikidataParseTest {
    private val body = javaClass.getResource("/temples.json")!!.readText()

    @Test fun parsesDedupesAndDropsBadRows() {
        val places = Wikidata.parse(body, Categories.HINDU_TEMPLE)
        assertEquals(listOf("Q6460", "Q43473"), places.map { it.id })
        val b = places.first()
        assertEquals(10.7828, b.lat, 1e-6)
        assertEquals(79.1318, b.lon, 1e-6)
        assertEquals("India", b.country)
        assertTrue(b.imageUrl!!.startsWith("https://"))
        assertEquals(1.0, places[1].popularity, 1e-9) // most sitelinks = 1.0
    }

    @Test fun queryUsesCategoryClass() {
        assertTrue(Wikidata().query(Categories.FORT).contains("wdt:P31 wd:Q57821"))
        assertTrue(Wikidata().query(Categories.HILL_STATION).contains("\"hill station\"@en"))
        // The P131 item itself must be selected, or States has nothing to look up.
        assertTrue(Wikidata().query(Categories.FORT).contains("?region ?regionLabel"))
    }
}

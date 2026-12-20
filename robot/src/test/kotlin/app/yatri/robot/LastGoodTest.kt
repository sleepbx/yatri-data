package app.yatri.robot

import app.yatri.core.pack.PackPlace
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class LastGoodTest {
    private val place = PackPlace(id = "Q1", name = "Beach", kind = "BEACH", country = "India", lat = 15.0, lon = 74.0,
        summary = "s", tags = listOf("beach"), popularity = 0.5, attribution = "Wikidata (CC0)")

    @Test fun reusesLastGoodWhenTheQueryFails() {
        val dir = Files.createTempDirectory("lastgood").toFile()
        val lg = LastGood(dir)
        assertEquals(listOf(place), lg.places("BEACH") { listOf(place) })
        assertEquals(listOf(place), lg.places("BEACH") { error("Wikidata 500") })
        assertEquals(listOf(place), lg.places("BEACH") { emptyList() })
        assertEquals(emptyList<PackPlace>(), lg.places("PARK") { error("Wikidata 500") })
    }

    @Test fun noDirMeansNoMemory() {
        assertEquals(emptyList<PackPlace>(), LastGood(null).places("BEACH") { error("down") })
    }
}

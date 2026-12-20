package app.yatri.robot

import app.yatri.core.pack.PackPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatesTest {
    private val body = """
        {"results":{"bindings":[
          {"a":{"value":"http://www.wikidata.org/entity/Q42941"},"aLabel":{"value":"Agra"},"sLabel":{"value":"Uttar Pradesh"}},
          {"a":{"value":"http://www.wikidata.org/entity/Q1490"},"aLabel":{"value":"Tamil Nadu"},"sLabel":{"value":"Tamil Nadu"}},
          {"a":{"value":"http://www.wikidata.org/entity/Q84"},"aLabel":{"value":"London"}},
          {"a":{"value":"http://www.wikidata.org/entity/Q84"},"aLabel":{"value":"London"},"sLabel":{"value":"England"}}
        ]}}
    """.trimIndent()

    private fun place(qid: String?) = PackPlace("Q9141", "Taj Mahal", "MONUMENT", "India", "Agra", 27.17, 78.04, "",
        listOfNotNull("heritage", qid?.let { States.TAG + it }), popularity = 1.0, attribution = "")

    @Test fun parsesStateAndKeepsBestRow() {
        val m = States.parse(body)
        assertEquals(listOf("Agra", "Uttar Pradesh"), m["Q42941"])
        assertEquals(listOf("London", "England"), m["Q84"])
    }

    @Test fun regionBecomesStateAndCityBecomesTag() {
        val known = States.parse(body)
        val taj = States.apply(place("Q42941"), known)
        assertEquals("Uttar Pradesh", taj.region)
        assertEquals(listOf("heritage", "Agra"), taj.tags)
        val inState = States.apply(place("Q1490"), known)
        assertEquals(listOf("heritage"), inState.tags) // a place directly in a state gets no city tag
    }

    @Test fun unknownRegionKeepsLabelAndDropsTheHelperTag() {
        val p = States.apply(place("Q999"), emptyMap())
        assertEquals("Agra", p.region)
        assertTrue(p.tags.none { it.startsWith(States.TAG) })
        assertNull(States.regionQid(p))
    }

    @Test fun queryAsksForFirstLevelDivisions() {
        assertTrue(States.query(listOf("Q1", "Q2")).contains("VALUES ?a { wd:Q1 wd:Q2 }"))
        assertTrue(States.query(listOf("Q1")).contains("?c wdt:P31 wd:Q6256"))
    }
}

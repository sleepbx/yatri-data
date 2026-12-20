package app.yatri.robot

import org.junit.Assert.assertEquals
import org.junit.Test

class SweetsTest {
    @Test fun chocolatesAreVegUnlessGelatinOrMeat() {
        assertEquals(listOf("VEG"), Sweets.classify("Dairy Milk", "chocolate bar by Cadbury", emptyList()))
        assertEquals(emptyList<String>(), Sweets.classify("Choco marshmallow bar", "", emptyList()))
        assertEquals(emptyList<String>(), Sweets.classify("Toffee", "", listOf("sugar", "gelatin")))
    }

    @Test fun parsesBrandIntoSummaryAndMarksKind() {
        val body = """{"results":{"bindings":[
          {"item":{"value":"http://www.wikidata.org/entity/Q1"},"name":{"value":"5 Star"},"desc":{"value":"chocolate bar"},
           "country":{"value":"India"},"brand":{"value":"Cadbury"},"links":{"value":"5"}},
          {"item":{"value":"http://www.wikidata.org/entity/Q2"},"name":{"value":"Q2"},"links":{"value":"1"}}]}}"""
        val s = Sweets.parse(body)
        assertEquals(1, s.size)
        assertEquals("By Cadbury. Chocolate bar", s[0].summary)
        assertEquals("sweet", s[0].kind)
        assertEquals(listOf("VEG"), s[0].proteins)
    }
}

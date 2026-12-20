package app.yatri.robot

import app.yatri.core.pack.PackPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WikitextTest {
    @Test fun readsTitlesFromSparql() {
        val body = """{"results":{"bindings":[
            {"item":{"value":"http://www.wikidata.org/entity/Q1"},"wiki":{"value":"Brihadisvara Temple"},"voyage":{"value":"Thanjavur"}},
            {"item":{"value":"http://www.wikidata.org/entity/Q2"}}]}}"""
        val l = Wikitext.parseSitelinksSparql(body)
        assertEquals(mapOf("Q1" to Wikitext.Links("Brihadisvara Temple", "Thanjavur")), l)
        assertTrue(Wikitext.sitelinksSparql(listOf("Q1", "Q2")).contains("wd:Q1 wd:Q2"))
    }

    @Test fun mapsExtractsBackThroughRedirects() {
        val long = "Hampi is a UNESCO World Heritage Site in Karnataka, India. ".repeat(3)
        val body = """{"query":{"normalized":[{"from":"hampi","to":"Hampi"}],"redirects":[{"from":"Hampi","to":"Hampi, Karnataka"}],
            "pages":[{"title":"Hampi, Karnataka","extract":"$long"},{"title":"Empty","extract":"Too short."}]}}"""
        val e = Wikitext.parseExtracts(body)
        assertEquals(setOf("hampi"), e.keys)
        assertTrue(e["hampi"]!!.startsWith("Hampi is"))
    }

    @Test fun cutsLongTextAtASentence() {
        val t = Wikitext.clean("This is a sentence about a temple. ".repeat(40))!!
        assertTrue(t.length <= 700)
        assertTrue(t.endsWith("."))
        assertNull(Wikitext.clean("short"))
    }

    @Test fun combinesTextAndCredits() {
        val p = PackPlace("Q1", "X", "TEMPLE", "India", null, 0.0, 0.0, "Hindu temple", listOf("temple"), popularity = 1.0, attribution = "Wikidata (CC0)")
        val c = Wikitext.combine(p, "Long text.", "Guide text.")
        assertEquals("Long text.\n\nFor travellers: Guide text.", c.summary)
        assertTrue(c.attribution.contains("CC BY-SA"))
        assertEquals(p, Wikitext.combine(p, null, null))
    }
}

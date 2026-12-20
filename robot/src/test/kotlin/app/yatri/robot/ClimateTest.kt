package app.yatri.robot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClimateTest {
    private fun body(t: List<Double>, r: List<Double>): String {
        val keys = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
        fun obj(v: List<Double>) = keys.zip(v).joinToString(",", "{", ",\"ANN\":0}") { (k, x) -> "\"$k\":$x" }
        return """{"type":"Feature","properties":{"parameter":{"T2M":${obj(t)},"PRECTOTCORR":${obj(r)}}}}"""
    }

    // Agra-like: cool dry winter, very hot May-June, wet monsoon.
    private val agraT = listOf(15.0, 18.5, 24.0, 30.5, 34.0, 33.5, 30.0, 29.0, 28.5, 26.0, 21.0, 16.5)
    private val agraR = listOf(0.5, 0.6, 0.4, 0.2, 0.5, 2.5, 7.5, 8.5, 4.5, 0.7, 0.1, 0.2)

    @Test fun parsesAndScores() {
        val n = Climate.parse(body(agraT, agraR))!!
        assertEquals(agraT, n.tempC)
        assertEquals("222100000222", Climate.score(n))
    }

    @Test fun missingDataIsNull() {
        val t = agraT.toMutableList().also { it[3] = -999.0 }
        assertNull(Climate.parse(body(t, agraR)))
        assertNull(Climate.parse("""{"messages":["bad"]}"""))
    }

    @Test fun coldPlaceStillGetsBestMonths() {
        val t = listOf(-20.0, -18.0, -12.0, -4.0, 3.0, 9.0, 12.0, 11.0, 5.0, -3.0, -12.0, -18.0)
        val s = Climate.score(Climate.Normals(t, List(12) { 1.0 }))
        assertEquals(3, s.count { it == '2' })
        assertEquals('2', s[6])
    }

    @Test fun cacheRoundTripAndCells() {
        val n = Climate.Normals(agraT, agraR)
        assertEquals(n, Climate.decode(Climate.encode(n)))
        assertEquals("27,78", Climate.cell(27.17, 78.04))
        assertEquals("-34,-59", Climate.cell(-33.9, -58.4))
        assertEquals(-33.5 to -58.5, Climate.centre("-34,-59"))
    }
}

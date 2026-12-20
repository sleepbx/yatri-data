package app.yatri.robot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommonsTest {
    @Test fun fileNameFromFilePathUrl() {
        assertEquals("Taj Mahal (Edited).jpeg", Commons.fileName("https://commons.wikimedia.org/wiki/Special:FilePath/Taj%20Mahal%20%28Edited%29.jpeg"))
        assertEquals("A_b.jpg".replace('_', ' '), Commons.fileName("https://commons.wikimedia.org/wiki/Special:FilePath/A_b.jpg?width=800"))
        assertNull(Commons.fileName("https://example.org/x.jpg"))
    }

    @Test fun parsesCreditsAndUndoesNormalisation() {
        val body = """{"query":{"normalized":[{"from":"File:taj.jpg","to":"File:Taj.jpg"}],"pages":[
            {"title":"File:Taj.jpg","imageinfo":[{"extmetadata":{"Artist":{"value":"<a href=\"//x\">Yann</a> &amp; team"},"LicenseShortName":{"value":"CC BY-SA 4.0"}}}]},
            {"title":"File:None.jpg","imageinfo":[{"extmetadata":{}}]},
            {"title":"File:Missing.jpg","missing":true}]}}"""
        val m = Commons.parseCredits(body)
        assertEquals(mapOf("taj.jpg" to "Yann & team, CC BY-SA 4.0, Wikimedia Commons"), m)
    }

    @Test fun plainStripsTags() {
        assertEquals("By Ravi K", Commons.plain("<span>By <b>Ravi</b>&nbsp;K</span>"))
    }
}

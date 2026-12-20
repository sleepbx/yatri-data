package app.yatri.robot

import org.junit.Test
import org.junit.Assert.assertEquals

class PhotoFillTest {
    @Test fun picksEnglishFirstThenOtherWikis() {
        val body = """{"entities":{
            "Q1":{"sitelinks":{"mlwiki":{"title":"ഇരവികുളം"},"enwiki":{"title":"Eravikulam National Park"},"commonswiki":{"title":"Category:X"}}},
            "Q2":{"sitelinks":{"tawiki":{"title":"கோயில்"}}},
            "Q3":{"sitelinks":{"commonswiki":{"title":"Category:Y"}}}}}"""
        assertEquals(mapOf("Q1" to ("en" to "Eravikulam National Park"), "Q2" to ("ta" to "கோயில்")), PhotoFill.parseSitelinks(body))
    }

    @Test fun followsRenamesAndRedirects() {
        val body = """{"query":{
            "normalized":[{"from":"a_b","to":"A b"}],
            "redirects":[{"from":"A b","to":"A B Park"}],
            "pages":[{"title":"A B Park","pageimage":"Lake_view.jpg"},{"title":"No photo"}]}}"""
        assertEquals(mapOf("a_b" to "Lake view.jpg"), PhotoFill.parsePageImages(body))
    }

    @Test fun commonsLinkKeepsTheAppsForm() {
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/Lake%20view%20%281%29.jpg", PhotoFill.fileUrl("Lake view (1).jpg"))
        assertEquals("Lake view (1).jpg", Commons.fileName(PhotoFill.fileUrl("Lake view (1).jpg")))
    }
}

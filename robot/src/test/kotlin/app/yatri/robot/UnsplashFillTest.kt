package app.yatri.robot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnsplashFillTest {
    @Test fun firstResultWithCredit() {
        val body = """{"total":2,"results":[{"urls":{"raw":"https://images.unsplash.com/photo-1?ixid=abc"},"user":{"name":"Asha Rao"}},{"urls":{"raw":"x"}}]}"""
        assertEquals(UnsplashFill.Hit("https://images.unsplash.com/photo-1?ixid=abc&w=960&fit=max&q=80&fm=jpg", "Photo by Asha Rao on Unsplash"), UnsplashFill.parse(body))
        assertNull(UnsplashFill.parse("""{"total":0,"results":[]}"""))
    }

    @Test fun noKeyChangesNothing() {
        val p = app.yatri.core.pack.PackPlace("Q1", "A", "PARK", "India", null, 0.0, 0.0, "", emptyList(), popularity = 0.5, attribution = "")
        assertEquals(listOf(p), UnsplashFill(key = null).fill(listOf(p)))
    }
}

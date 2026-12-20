package app.yatri.robot

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenFoodFactsTest {
    private val body = """{"count":3,"products":[
      {"code":"8901233","product_name":"Dairy Milk","brands":"Cadbury,Mondelez","quantity":"13 g","labels_tags":["en:vegetarian"],
       "image_front_url":"https://images.openfoodfacts.org/x.jpg"},
      {"code":"8902","product_name_en":"Fruit Jelly","brands":"Brand","ingredients_analysis_tags":["en:non-vegetarian"]},
      {"code":"8903","product_name":"Toffee","ingredients_text":"Sugar, milk, gelatin"},
      {"code":"","product_name":"No code"}]}"""

    @Test fun parsesBrandSizeAndFoodRule() {
        val d = OpenFoodFacts.parse(body)
        assertEquals(3, d.size)
        assertEquals("By Cadbury. Pack: 13 g.", d[0].summary)
        assertEquals(listOf("VEG"), d[0].proteins)
        assertEquals("off:8901233", d[0].id)
        assertEquals("sweet", d[0].kind)
        assertEquals(emptyList<String>(), d[1].proteins)
        assertEquals(emptyList<String>(), d[2].proteins)
    }
}

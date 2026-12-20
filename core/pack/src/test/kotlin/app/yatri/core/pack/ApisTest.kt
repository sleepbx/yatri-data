package app.yatri.core.pack

import app.yatri.core.pack.hike.HikeApis
import app.yatri.core.pack.recipe.MealDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApisTest {
    @Test fun parsesMealDb() {
        val body = """{"meals":[{"strMeal":"Chicken Biryani","strInstructions":"Cook.","strMealThumb":"https://x/y.jpg",
          "strIngredient1":"Chicken","strMeasure1":"500g","strIngredient2":"Rice","strMeasure2":"","strIngredient3":"","strIngredient4":null}]}"""
        val m = MealDb.parse(body).single()
        assertEquals(listOf("500g Chicken", "Rice"), m.ingredients)
        assertTrue(MealDb.parse("""{"meals":null}""").isEmpty())
    }

    @Test fun parsesHikeApis() {
        assertEquals(1325, HikeApis.parseElevation("""{"elevation":[1325.0]}"""))
        val t = HikeApis.parseTrails("""{"elements":[{"tags":{"route":"hiking","name":"Kudremukh Trek","distance":"18 km"}},{"tags":{"route":"hiking"}}]}""")
        assertEquals(1, t.size)
        assertEquals(18.0, t[0].distanceKm!!, 1e-9)
    }
}

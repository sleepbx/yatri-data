package app.yatri.core.pack.recipe

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** TheMealDB free API (test key "1", personal use). Parsing only. */
object MealDb {
    fun searchUrl(name: String): String =
        "https://www.themealdb.com/api/json/v1/1/search.php?s=" + java.net.URLEncoder.encode(name, "UTF-8")

    data class Meal(val name: String, val ingredients: List<String>, val instructions: String, val thumb: String?)

    fun parse(body: String): List<Meal> {
        val meals = Json.parseToJsonElement(body).jsonObject["meals"]
        if (meals == null || meals is JsonNull) return emptyList()
        return meals.jsonArray.mapNotNull { el ->
            val o = el.jsonObject
            fun f(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
            val name = f("strMeal") ?: return@mapNotNull null
            val ingredients = (1..20).mapNotNull { i ->
                val ing = f("strIngredient$i") ?: return@mapNotNull null
                listOfNotNull(f("strMeasure$i"), ing).joinToString(" ")
            }
            Meal(name, ingredients, f("strInstructions").orEmpty(), f("strMealThumb"))
        }
    }
}

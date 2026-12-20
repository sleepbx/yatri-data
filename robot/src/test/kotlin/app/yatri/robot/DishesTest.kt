package app.yatri.robot

import org.junit.Assert.assertEquals
import org.junit.Test

class DishesTest {
    @Test fun classifiesProteins() {
        assertEquals(listOf("CHICKEN"), Dishes.classify("Chicken 65", "spicy fried chicken dish", emptyList()))
        assertEquals(listOf("PORK"), Dishes.classify("Vindaloo", "curry", listOf("pork", "vinegar")))
        assertEquals(listOf("BEEF"), Dishes.classify("Rendang", "spicy meat dish", listOf("beef", "coconut milk")))
        assertEquals(listOf("MUTTON"), Dishes.classify("Rogan josh", "aromatic lamb dish", emptyList()))
        assertEquals(listOf("SEAFOOD"), Dishes.classify("Meen kuzhambu", "Tamil fish curry", emptyList()))
        assertEquals(listOf("VEG"), Dishes.classify("Masala dosa", "rice and lentil crepe", emptyList()))
        assertEquals(listOf("VEG"), Dishes.classify("Pongal", "", listOf("rice", "moong")))
        assertEquals(emptyList<String>(), Dishes.classify("Nasi goreng", "Indonesian fried rice", emptyList()))
        assertEquals(emptyList<String>(), Dishes.classify("Kottu", "Sri Lankan dish", emptyList()))
    }
}

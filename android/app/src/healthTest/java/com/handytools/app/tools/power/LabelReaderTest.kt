package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelReaderTest {
    @Test fun labelDecodeFlagsAndServingMath() {
        val r = LabelReader.decodeLabel("Ingredients: water, high fructose corn syrup, red 40. 6 servings per container. 150 calories per serving.")
        assertTrue(r.flags.any { it.note.contains("sugar") })
        assertTrue(r.flags.any { it.term.contains("red 40") })
        assertNotNull(r.servingNote)
        assertTrue(r.servingNote!!.contains("900"))
        assertTrue(LabelReader.decodeLabel("plain water").flags.isEmpty())
    }
    /** The iPhone's cases, word for word: whole words in nine languages, never a word inside another. */
    private val cases = listOf(
        "Eggplant, buckwheat flour, coconut milk, nutmeg, butternut squash, crabapple" to "", "CONTAINS: SOY\nMILK" to "Milk Soy", "Contains soy, milk" to "Milk Soy", "Gluten-free oats, almond milk" to "Tree nuts",
        "peanut butter, sesame oil, mustard seed, celery salt, sodium metabisulfite" to "Peanuts Sesame Mustard Celery Sulphites", "Zutaten: Weizenmehl, Vollmilchpulver, Hühnereiweiß, Sellerie." to "Gluten Milk Egg Celery",
        "Zutaten: Kokosmilch, Kakaobutter, Milchsäure. Eiweiß 5 g" to "", "Ingrédients : farine de blé, beurre, œufs, lait de coco" to "Gluten Milk Egg", "Harina de trigo, leche en polvo, huevo" to "Gluten Milk Egg",
        "Farina di frumento, burro di cacao, latte scremato, nocciole" to "Gluten Milk Tree nuts", "Farinha de trigo, leite em pó" to "Gluten Milk", "सामग्री: गेहूं का आटा, दूध, तिल" to "Gluten Milk Sesame",
        "原材料名：小麦粉、豆乳、卵、乳化剤" to "Gluten Egg Soy", "配料：小麦粉、鸡蛋、大豆油、蛋白质" to "Gluten Egg Soy")
    @Test fun allergensAreWholeWordsInNineLanguages() { for ((t, said) in cases) assertEquals(t, said, LabelReader.decodeLabel(t).allergens.joinToString(" ")) }
    @Test fun mayContainIsNotSaidToBeInIt() {
        LabelReader.decodeLabel("Contains soy, milk. May contain peanuts and tree nuts.").let { assertEquals(listOf("Milk", "Soy"), it.allergens); assertEquals(listOf("Peanuts", "Tree nuts"), it.traces) }
        LabelReader.decodeLabel("MAY CONTAIN TRACES OF\nNUTS CONTAINS MILK").let { assertEquals("what it does contain was called a maybe", listOf("Milk"), it.allergens); assertEquals(listOf("Tree nuts"), it.traces) }
        assertEquals("the old spelling", listOf("Tree nuts"), LabelReader.decodeLabel("Zucker, Haselnuß").allergens)
        assertEquals(listOf("Tree nuts", "Sesame"), LabelReader.decodeLabel("Zucker. Kann Spuren von Haselnüssen und Sesam enthalten.").traces)
    }
}

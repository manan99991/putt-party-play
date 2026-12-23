package com.handytools.app.tools.power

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
}

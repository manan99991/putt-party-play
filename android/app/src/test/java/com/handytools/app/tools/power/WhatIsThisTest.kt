package com.handytools.app.tools.power

import com.handytools.app.tools.power.WhatIsThis.Kind
import com.handytools.app.tools.power.WhatIsThis.Signals
import com.handytools.app.tools.power.WhatIsThis.Subject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 26 Dec, Manan: a woman in a sari was "Plant 82%" with "About this breed". */
class WhatIsThisTest {
    @Test fun aPersonComesFirst() {
        assertEquals(Subject.PERSON, WhatIsThis.mainSubject(Signals(1, 0.01, 0.3)))
        assertEquals(Subject.PERSON, WhatIsThis.mainSubject(Signals(0, 0.0, 0.4)))
        assertEquals(Subject.OBJECT, WhatIsThis.mainSubject(Signals(0, 0.0, 0.2)))
        assertEquals(Subject.PEOPLE, WhatIsThis.mainSubject(Signals(4, 0.01, 0.4)))
        assertEquals(Subject.OBJECT, WhatIsThis.mainSubject(Signals(3, 0.0004, 0.05)))
        assertEquals(Subject.ANIMAL, WhatIsThis.mainSubject(Signals(animal = true)))
        assertEquals(Subject.OBJECT, WhatIsThis.mainSubject(Signals(1, 0.01, 0.3, barcode = true)))
    }

    @Test fun aWordInsideAWordIsNotAnAnimal() {
        assertEquals(Kind.PLANT, WhatIsThis.kindFor("Plant"))
        assertEquals(Kind.ANIMAL, WhatIsThis.kindFor("Elephant"))
        assertEquals(Kind.PLANT, WhatIsThis.kindOf(listOf("Smile", "Plant", "Flower")))
        assertTrue(WhatIsThis.steps("Plant", Kind.PLANT).none { it.title.contains("breed") })
        assertTrue(WhatIsThis.steps("Plant", Kind.PERSON).isEmpty())
        assertEquals("About this animal", WhatIsThis.steps("Frog", Kind.ANIMAL).first().title)
        assertEquals("About this breed", WhatIsThis.steps("Dog", Kind.ANIMAL).first().title)
        assertTrue(WhatIsThis.steps("Tower", Kind.PLACE).first().maps)
    }
}

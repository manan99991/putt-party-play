package com.handytools.app.tools.fixit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Twin of iOS FixItTests. */
class FixItTest {
    @Test fun aDisplayCodeFindsItsFix() {
        assertEquals("sam-4c", FixIt.codes("SAMSUNG  4C").second.first().answer.id)
        assertEquals("lg-oe", FixIt.codes("LG\nOE").second.first().answer.id)
        assertEquals("bosch-e15", FixIt.codes("Bosch Serie 4  E15").second.first().answer.id)
    }

    @Test fun displayMixUpsStillMatch() {
        assertEquals("lg-oe", FixIt.codes("LG 0E").second.first().answer.id)
        assertEquals(listOf("sam-sud"), FixIt.codes("Samsung 5UD").second.map { it.answer.id })
    }

    @Test fun theBrandOnScreenWins() {
        val r = FixIt.codes("LG UE")
        assertEquals("LG", r.first)
        assertEquals(listOf("lg-ue"), r.second.map { it.answer.id })
        assertEquals(setOf("Samsung", "LG"), FixIt.codes("UE").second.map { it.brand }.toSet())
    }

    @Test fun ordinaryWordsAreNotCodes() {
        assertTrue(FixIt.codes("Delicates  Quick Wash  Spin 1200  Temp 40").second.isEmpty())
    }

    @Test fun lettersOnlyNeedABrandOrTheApplianceHint() {
        assertTrue(FixIt.read("DE", null).picked.isEmpty())
        assertEquals(FixIt.Kind.Appliance, FixIt.read("Error 4C", null).kind)
        assertFalse(FixIt.read("DE", FixIt.Kind.Appliance).picked.isEmpty())
    }

    @Test fun everyAnswerSaysWhatToDo() {
        val ids = HashSet<String>()
        for (k in FixIt.Kind.entries) {
            assertFalse(FixIt.answers(k).isEmpty())
            for (a in FixIt.answers(k)) {
                assertTrue("${a.id} is listed once", ids.add(a.id))
                assertFalse(a.title.isEmpty()); assertFalse(a.meaning.isEmpty())
                if (k != FixIt.Kind.Laundry) assertFalse("${a.id} has steps", a.steps.isEmpty())
                assertNotNull(FixIt.answer(a.id))
            }
        }
    }

    @Test fun dangerousCarLightsSayStop() {
        for (id in listOf("car-oil", "car-temp", "car-brake", "car-engine-flash")) assertEquals(id, FixIt.Urgency.StopNow, FixIt.answer(id)?.urgency)
    }

    @Test fun theSearchLinkCarriesTheQuestion() {
        assertTrue(FixIt.searchUrl("Samsung 4C error code").contains("Samsung+4C"))
    }
}

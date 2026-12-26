package com.handytools.app

import android.graphics.Bitmap
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.meds.Med
import com.handytools.app.tools.meds.MedCodec
import com.handytools.app.tools.meds.MedFocus
import com.handytools.app.tools.meds.MedRemindersScreen
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.meds.Pattern
import com.handytools.app.ui.HandyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 26 Dec: Medicine Reminders on a real Android screen — Skyrizi found from a typo and set to every 3 months with the
 *  Next line and heads-up, "I took one" for as-needed, a list link from an iPhone added in one tap, and a tapped alert's
 *  Taken. Pictures of each step go to files/medshots for a person to look at (android-device.yml publishes them). */
@RunWith(AndroidJUnit4::class)
class MedRemindersOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun clean() { MedStore.save(ctx, emptyList(), emptyList()); MedFocus.med = null; MedFocus.offered = null }

    private fun shot(name: String) {
        rule.waitForIdle()
        val dir = File(ctx.filesDir, "medshots").apply { mkdirs() }
        File(dir, "med-$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i("MEDS", "MEDS|shot $name")
    }
    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun waitTag(t: String) = rule.waitUntil(8_000) { rule.onAllNodes(hasTestTag(t), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun skyriziEveryThreeMonthsFromATypo() {
        rule.setContent { HandyTheme { MedRemindersScreen() } }
        waitTag("med-add"); tag("med-add").performClick()
        waitTag("med-name"); tag("med-name").performTextInput("skyrizzi")
        waitTag("med-suggest-Skyrizi"); shot("1-suggestions")
        tag("med-suggest-Skyrizi").performClick()
        waitTag("med-preview"); tag("med-preview").performScrollTo(); shot("2-every-3-months")
        waitTag("med-early"); tag("med-early").performScrollTo().performClick(); shot("3-heads-up")
        tag("med-save").performScrollTo().performClick()
        rule.waitUntil(5_000) { MedStore.load(ctx).first.isNotEmpty() }
        val m = MedStore.load(ctx).first.single()
        assertEquals("Skyrizi", m.name); assertEquals(Pattern.EVERY_MONTHS, m.pattern); assertEquals(3, m.every); assertEquals(2, m.earlyDays)
        assertEquals("1 injection", m.dose)
        shot("4-saved")
    }

    @Test fun iTookOneForAsNeeded() {
        MedStore.save(ctx, listOf(Med(name = "Ibuprofen", dose = "1 tablet", pattern = Pattern.AS_NEEDED, gapHours = 6)), emptyList())
        rule.setContent { HandyTheme { MedRemindersScreen() } }
        waitTag("med-took"); tag("med-took").performScrollTo().performClick()
        rule.waitUntil(5_000) { MedStore.load(ctx).let { (ms, log) -> MedStore.lastTaken(log, ms[0]) != null } }
        shot("5-i-took-one")
    }

    @Test fun aListFromAnIPhoneAddsInOneTap() {
        MedFocus.offered = MedCodec.imported("tenzy://meds?d=W3siaWQiOiI2Rjk2MTlGRi04Qjg2LUQwMTEtQjQyRC0wMEMwNEZDOTY0RkYiLCJuYW1lIjoiU2t5cml6aSIsImRvc2UiOiIxIGluamVjdGlvbiIsIm5vdGUiOiIiLCJwYXR0ZXJuIjoiZXZlcnlNb250aHMiLCJldmVyeSI6MywidGltZXMiOlt7ImhvdXIiOjksIm1pbnV0ZSI6MH1dLCJ3ZWVrZGF5cyI6WzJdLCJldmVyeUhvdXJzIjo4LCJmaXJzdEhvdXIiOjgsImxhc3RIb3VyIjoyMiwic3RhcnQiOjc4ODkxODQwMCwiZm9sbG93VXBOb3RlIjoiUmVmaWxsIG9yIGNoZWNrIGluIHdpdGggeW91ciBkb2N0b3IiLCJwYXVzZWQiOmZhbHNlfSx7ImlkIjoiNkY5NjE5RkYtOEI4Ni1EMDExLUI0MkQtMDBDMDRGQzk2NEZFIiwibmFtZSI6Ik1ldGZvcm1pbiIsImRvc2UiOiIxIHRhYmxldCIsIm5vdGUiOiJ3aXRoIGZvb2QiLCJwYXR0ZXJuIjoiZGFpbHkiLCJ0aW1lcyI6W3siaG91ciI6OCwibWludXRlIjowfV0sIndlZWtkYXlzIjpbMl0sImV2ZXJ5SG91cnMiOjgsImZpcnN0SG91ciI6OCwibGFzdEhvdXIiOjIyLCJzdGFydCI6Nzg4OTE4NDAwLCJmb2xsb3dVcE5vdGUiOiJ4IiwicGF1c2VkIjpmYWxzZX1d")
        assertNotNull(MedFocus.offered)
        rule.setContent { HandyTheme { MedRemindersScreen() } }
        waitTag("offer-add"); shot("6-add-these")
        tag("offer-add").performClick()
        rule.waitUntil(5_000) { MedStore.load(ctx).first.size == 2 }
        assertEquals(listOf("Skyrizi", "Metformin"), MedStore.load(ctx).first.map { it.name })
        shot("7-added")
    }

    @Test fun tappedAlertOpensTheMedicineWithTaken() {
        val m = Med(name = "Skyrizi", dose = "1 injection", pattern = Pattern.EVERY_MONTHS, every = 3)
        MedStore.save(ctx, listOf(m), emptyList())
        MedFocus.med = m.id; MedFocus.at = 0L
        rule.setContent { HandyTheme { MedRemindersScreen() } }
        waitTag("due-taken"); assertTrue(rule.onAllNodes(hasTestTag("due-snooze"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        shot("8-opened-from-alert")
        tag("due-taken").performClick()
        rule.waitUntil(5_000) { MedStore.load(ctx).second.any { it.taken != null } }
    }
}

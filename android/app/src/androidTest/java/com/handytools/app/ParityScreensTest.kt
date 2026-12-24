package com.handytools.app

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.tools.untangle.DayPlan
import com.handytools.app.tools.untangle.UntangleCard
import com.handytools.app.tools.untangle.UntangleScreen
import com.handytools.app.tools.untangle.UntangleSession
import com.handytools.app.ui.HandyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime

/**
 * The ported pages themselves, driven on an emulator with made-up input: tap what a person taps, then check what the
 * page shows them is right (not just that it opened).
 */
@RunWith(AndroidJUnit4::class)
class ParityScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun log(s: String) = Log.i("PARITY", "PARITY|$s")

    @Test fun planMyDayTurnsADumpIntoATimedPlanAndKeepsUp() {
        UntangleSession.plan = null
        UntangleSession.input = "Shower\ngroceries: milk, eggs, bread\noffice work, not feeling well"
        UntangleSession.startIn = 0
        UntangleSession.energy = null
        UntangleSession.detail = DayPlan.Detail.BALANCED
        rule.setContent { HandyTheme { UntangleScreen() } }

        rule.onNodeWithTag("untangle-make").performClick()
        rule.waitForIdle()
        val p = UntangleSession.plan!!
        // The feeling shaped the plan: a gentle start and care first, the trip out before work, rests built in.
        val real = p.steps.filter { !it.isRest }
        val health = com.handytools.app.tools.health.HealthTools.ON
        assertEquals(listOfNotNull(DayPlan.Kind.GET_UP, if (health) DayPlan.Kind.CARE else null, DayPlan.Kind.HYGIENE, DayPlan.Kind.GROCERIES, DayPlan.Kind.WORK), real.map { it.kind })
        // On the page: one card per step, the finish time, the care note and the shopping list.
        assertEquals(p.steps.size, rule.onAllNodesWithTag("untangle-step").fetchSemanticsNodes().size)
        val doneBy = rule.onNodeWithTag("untangle-doneby").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        assertTrue(doneBy, doneBy.startsWith("Done by"))
        rule.onNodeWithText("Two-minute start").performScrollTo().assertIsDisplayed()
        if (health) rule.onNodeWithText("Rest, water and something light to eat").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Not a diagnosis", substring = true).fetchSemanticsNodes().let { assertEquals("care advice only with the health tools", if (health) 1 else 0, it.size) }
        rule.onNodeWithText("0%").assertExists()

        // Done on the step that's on now: progress moves and everything after starts sooner.
        val finishBefore = p.finishAt
        rule.onNodeWithContentDescription("Done").performScrollTo().performClick()
        rule.waitForIdle()
        val q = UntangleSession.plan!!
        assertEquals(DayPlan.Status.DONE, q.steps.first().status)
        assertTrue("finish moved: $finishBefore → ${q.finishAt}", !q.finishAt.isAfter(finishBefore))
        rule.onNodeWithText(if (health) "20%" else "25%").assertExists()

        // The groceries step opened shows its list.
        rule.onNodeWithText("Groceries: milk, eggs, bread").performScrollTo().performClick()
        rule.onNodeWithText("milk").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Stores near me", substring = true).assertExists()

        // Low energy chosen by hand: still planned, still timed.
        rule.onNodeWithContentDescription("Full of energy").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(DayPlan.Energy.HIGH, UntangleSession.plan!!.energy)

        // Share as a picture: a preview first, the picture is the timeline.
        rule.onNodeWithTag("untangle-share-card").performScrollTo().performClick()
        rule.onNodeWithTag("untangle-card").assertExists()
        val img = UntangleCard.image(UntangleSession.plan!!)
        assertEquals(1170, img.width)
        assertTrue("the timeline is on the card (${img.height})", img.height > 900)
        log("untangle steps=${p.steps.size} real=${real.size} finish=${p.finishAt} card=${img.width}x${img.height}")
    }

    @Test fun aWrittenTimePinsItsStep() {
        val start = LocalDateTime.now().withHour(8).withMinute(0).withSecond(0).withNano(0)
        val p = DayPlan.make("Dentist at 2pm, groceries, finish report, call mom, gym, tired today", start = start)
        val dentist = p.steps.first { it.title.lowercase().contains("dentist") }
        assertEquals(14, dentist.start.plusMinutes((dentist.tripMinutes / 2).toLong()).hour)
    }

    @Test fun audioLabTunesGeneratesAndEjects() {
        rule.setContent { HandyTheme { com.handytools.app.tools.audiolab.AudioLabScreen() } }
        // The tuner is listening; with nothing played it shows no note.
        rule.onNodeWithTag("audiolab-note").assertExists()
        rule.onNodeWithContentDescription("Guitar").performClick()
        rule.onNodeWithText("String 1 of 6: E2").assertExists()
        // The tone generator: a preset sets the frequency shown, Play starts it and turns into Stop.
        rule.onNodeWithContentDescription("Tone").performClick()
        rule.onNodeWithContentDescription("5k").performClick()
        val f = rule.onNodeWithTag("audiolab-freq").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        assertEquals("5.00 kHz", f)
        rule.onNodeWithTag("audiolab-play").performClick()
        rule.onNodeWithContentDescription("Stop").assertExists()
        rule.onNodeWithContentDescription("Stop").performClick()
        rule.onNodeWithContentDescription("Play tone").assertExists()
        // Water eject runs and can be stopped.
        rule.onNodeWithContentDescription("Eject water").performClick()
        rule.onNodeWithTag("audiolab-eject").performClick()
        rule.onNodeWithText("Pulsing… hold the phone speaker-down.").assertExists()
        rule.onNodeWithTag("audiolab-eject").performClick()
        log("audiolab ok")
    }

    @Test fun seeReadMagnifiesInYellowOnBlack() {
        rule.setContent { HandyTheme { com.handytools.app.tools.seeread.SeeReadScreen() } }
        rule.onNodeWithContentDescription("Magnify").performClick()
        // The emulator's back camera feeds the magnifier; wait for its first frames.
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("seeread-magnified").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("seeread-freeze").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Yellow on black").performScrollTo().performClick()
        // Waits for the new look and says how long it took: on a busy phone the frozen picture is drawn again a little later.
        val began = System.currentTimeMillis(); var img = rule.onNodeWithTag("seeread-magnified").captureToImage(); var px = IntArray(img.width * img.height)
        fun blue(): Int { rule.waitForIdle(); img = rule.onNodeWithTag("seeread-magnified").captureToImage(); px = IntArray(img.width * img.height); img.readPixels(px); return (img.height / 4 * img.width until img.height * 3 / 4 * img.width step 97).count { (px[it] and 255) > 45 } }
        while (blue() > px.size / 97 / 200 && System.currentTimeMillis() - began < 15_000) Thread.sleep(200)
        log("seeread look changed after ${System.currentTimeMillis() - began} ms")
        var off = 0; var yellow = 0
        // The middle band only: the "Frozen" note sits top-left and the Light and Save buttons over the bottom, on top of the picture.
        val band = (img.height * 20 / 100 * img.width) until (img.height * 75 / 100 * img.width)
        for (i in band step 37) {
            val c = px[i]; val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            if (b > 45 || g > r + 12) off++   // every pixel lies on the black → yellow line
            if (r > 200 && g > 180 && b < 45) yellow++
        }
        log("seeread yellow-on-black ${img.width}x${img.height} off=$off yellow=$yellow")
        assertTrue("pixels off the yellow-on-black line: $off of ${band.count() / 37}", off < band.count() / 37 / 100)
        // Live again.
        rule.onNodeWithTag("seeread-freeze").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Freeze").assertExists()
    }

    @Test fun measureWithoutArOffersTheRulerAndAPhoto() {
        // The test emulator has no Google Play Services for AR: Measure must still measure.
        rule.setContent { HandyTheme { com.handytools.app.tools.measure.MeasureScreen() } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("measure-photo").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("measure-ruler").assertExists()
    }

    @Test fun measuringFromAPhotoWithACardInIt() {
        // A made-up photo: a card 200 px long at the top, a pencil 470 px long below it → 85.6 mm × 470 / 200 = 20.1 cm.
        val b = android.graphics.Bitmap.createBitmap(1000, 600, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b); c.drawColor(android.graphics.Color.WHITE)
        val p = android.graphics.Paint().apply { color = android.graphics.Color.BLUE }
        c.drawRect(100f, 80f, 300f, 206f, p); p.color = android.graphics.Color.RED; c.drawRect(100f, 390f, 570f, 410f, p)
        rule.setContent { HandyTheme { androidx.compose.foundation.layout.Column { com.handytools.app.tools.measure.FromPhoto(metric = true, start = b) { } } } }
        val node = rule.onNodeWithTag("measure-photo-canvas")
        val size = node.fetchSemanticsNode().size
        fun at(x: Float, y: Float) = Offset(x / 1000f * size.width, y / 600f * size.height)
        listOf(at(100f, 140f), at(300f, 140f), at(100f, 400f), at(570f, 400f)).forEach { o -> node.performTouchInput { click(o) }; rule.waitForIdle() }
        val shown = rule.onNodeWithTag("measure-photo-length").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        log("measure from photo: $shown")
        val cm = shown.removeSuffix(" cm").toFloat()
        assertTrue(shown, cm in 19.9f..20.3f)
    }
}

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
        assertEquals(listOf(DayPlan.Kind.GET_UP, DayPlan.Kind.CARE, DayPlan.Kind.HYGIENE, DayPlan.Kind.GROCERIES, DayPlan.Kind.WORK), real.map { it.kind })
        // On the page: one card per step, the finish time, the care note and the shopping list.
        assertEquals(p.steps.size, rule.onAllNodesWithTag("untangle-step").fetchSemanticsNodes().size)
        val doneBy = rule.onNodeWithTag("untangle-doneby").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        assertTrue(doneBy, doneBy.startsWith("Done by"))
        rule.onNodeWithText("Two-minute start").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Rest, water and something light to eat").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Not a diagnosis", substring = true).fetchSemanticsNodes().let { assertEquals(1, it.size) }
        rule.onNodeWithText("0%").assertExists()

        // Done on the step that's on now: progress moves and everything after starts sooner.
        val finishBefore = p.finishAt
        rule.onNodeWithContentDescription("Done").performScrollTo().performClick()
        rule.waitForIdle()
        val q = UntangleSession.plan!!
        assertEquals(DayPlan.Status.DONE, q.steps.first().status)
        assertTrue("finish moved: $finishBefore → ${q.finishAt}", !q.finishAt.isAfter(finishBefore))
        rule.onNodeWithText("20%").assertExists()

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
}

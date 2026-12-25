package com.handytools.app

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.tools.builder.Describe
import com.handytools.app.tools.builder.WhichWayForTest
import com.handytools.app.ui.HandyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** When the words may rule out every planned step, the page has no highlighted choice: "Yes" and "Keep it as it is" side by side, and nothing runs until one is tapped. */
@RunWith(AndroidJUnit4::class)
class SafetyNeutralOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun neutral(said: String) {
        val q = Describe.read(said) as? Describe.Said.Ask ?: throw AssertionError("asks first: $said, but ${Describe.read(said)::class.simpleName}")
        Log.i("NEWWORK", "NEWWORK|neutral|$said: neutral ${q.neutral}, ${q.plans.map { it.first }}")
        assertTrue("$said: no highlighted choice", q.neutral)
        var picked: Any? = "nothing yet"
        rule.setContent { HandyTheme { WhichWayForTest(q, said) { picked = it } } }
        assertEquals("no highlighted button", 0, rule.onAllNodesWithTag("which-first").fetchSemanticsNodes().size)
        rule.onNodeWithTag("which-neutral-yes").assertExists(); rule.onNodeWithTag("which-neutral-keep").assertExists()
        assertEquals("nothing runs before a tap", "nothing yet", picked)
        rule.onNodeWithTag("which-neutral-keep").performClick(); rule.waitForIdle()
        assertEquals("Keep it as it is: nothing at all", null, picked)
    }

    /** On Android "keep the first 3 pages" is read as picking pages, so it's the plan itself, with nothing to rule out; if it asks, it's the neutral page. */
    @Test fun keepTheFirstThreePages() { val said = "keep the first 3 pages of my pdf"; when (val r = Describe.read(said)) {
        is Describe.Said.Plan -> { Log.i("NEWWORK", "NEWWORK|neutral|$said: plan ${r.chain.steps.map { it.block }}"); assertTrue(r.chain.steps.any { it.block == com.handytools.app.tools.builder.Block.PDF_PAGES }) }
        // Or Tenzy's own PDF pages tool opens: nothing is done until the person picks.
        is Describe.Said.Own -> { Log.i("NEWWORK", "NEWWORK|neutral|$said: opens ${r.route}"); assertTrue(r.route, "pdf" in r.route) }
        else -> neutral(said) } }
    @Test fun keepTheLocation() = neutral("send me the photo as it is, location included")
}

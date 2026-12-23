package com.handytools.app

import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The three tabs on a phone with three buttons and on one with gestures: no dead strip above the tab bar, and nothing under it. */
@RunWith(AndroidJUnit4::class)
class ShellOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private var open: ActivityScenario<*>? = null

    private fun bars(mode: String) { device.executeShellCommand("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.$mode"); Thread.sleep(3_000) }
    @After fun back() { runCatching { open?.close() }; bars("gestural") }

    private fun tabs(mode: String) {
        bars(mode); com.handytools.app.ui.Onboarding.markSeen(ctx)
        open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", "home"))
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("tab-bar").fetchSemanticsNodes().isNotEmpty() }
        val d = ctx.resources.displayMetrics.density; val said = ArrayList<String>()
        for (tab in listOf("Home", "My stuff", "Settings")) {
            rule.onAllNodesWithText(tab, useUnmergedTree = true).fetchSemanticsNodes().last().let { n -> device.click(n.positionInWindow.x.toInt() + 8, n.positionInWindow.y.toInt() + 8) }
            rule.waitForIdle(); Thread.sleep(1_500)
            Shots.save("tab-${tab.replace(" ", "")}-$mode")
            val bar = rule.onNodeWithTag("tab-bar").fetchSemanticsNode().boundsInRoot
            val scrolls = rule.onAllNodes(SemanticsMatcher("scrolls down") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange) != null } and hasAnyAncestor(hasTestTag("tab-page"))).fetchSemanticsNodes()
            assertTrue("$tab has a page that scrolls", scrolls.isNotEmpty())
            val end = scrolls.maxOf { it.boundsInRoot.bottom }; val gap = (bar.top - end) / d; said += "$tab ${"%.1f".format(gap)} dp"
            assertTrue("$mode, $tab: ${"%.1f".format(gap)} dp of nothing above the tab bar", gap <= 12.0)
            assertTrue("$mode, $tab: the page doesn't go under the bar", gap >= -0.5)
            // The bar itself stands clear of the phone's buttons.
            val nav = androidx.core.view.ViewCompat.getRootWindowInsets((rule.onNodeWithTag("tab-bar").fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view)!!.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
            assertTrue("$mode: the bar includes the phone's $nav px once", bar.height > nav && bar.height < nav + 100 * d)
            if (tab == "Settings") {
                rule.onNodeWithTag("reviewer-entry").performScrollTo(); rule.waitForIdle(); Thread.sleep(1_500)
                assertTrue("$mode: the end of Settings is really on screen", device.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.textContains("(build ")), 5_000))
                assertTrue("$mode: and the top has gone", !device.hasObject(androidx.test.uiautomator.By.text("Make Tenzy yours")))
                val last = rule.onNodeWithTag("reviewer-entry").fetchSemanticsNode().boundsInRoot; assertTrue("$mode: the last line of Settings can be scrolled clear of the bar", last.bottom <= bar.top + 1 && last.height > 0)
                val tiles = rule.onAllNodesWithTag("set-tile", useUnmergedTree = true).fetchSemanticsNodes(); val lefts = tiles.map { it.positionInRoot.x }.toSet(); assertTrue(tiles.size > 8); assertEquals("every row starts at the same place", 1, lefts.size)
                val cut = ArrayList<String>()
                rule.onAllNodes(SemanticsMatcher("text") { it.config.contains(SemanticsActions.GetTextLayoutResult) } and hasAnyAncestor(hasTestTag("tab-page")), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
                    val l = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(l)
                    l.firstOrNull()?.let { t -> if ((0 until t.lineCount).any { t.isLineEllipsized(it) }) cut += t.layoutInput.text.text } }
                assertEquals("cut off with …", emptyList<String>(), cut)
                Shots.save("tab-Settings-$mode-end")
            }
        }
        android.util.Log.i("NEWWORK", "NEWWORK|$mode gaps: $said")
    }
    @Test fun threeButtons() = tabs("threebutton")
    @Test fun gestures() = tabs("gestural")
}

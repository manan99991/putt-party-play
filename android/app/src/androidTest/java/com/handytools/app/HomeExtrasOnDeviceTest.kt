package com.handytools.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.builder.Schedule
import com.handytools.app.tools.receipts.Receipt
import com.handytools.app.tools.receipts.ReceiptStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The ways to Tenzy from the phone's Home screen, a question answered from what's kept, and another language picked in Settings. */
@RunWith(AndroidJUnit4::class)
class HomeExtrasOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private var open: ActivityScenario<*>? = null
    private fun go(route: String) { com.handytools.app.ui.Onboarding.markSeen(ctx); open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", route)) }
    @After fun close() { runCatching { open?.close() }; I18n.choose(ctx, "") }

    /** Draws a widget as the phone's Home screen would, keeps its picture, and gives back its words. */
    private fun drawn(v: android.widget.RemoteViews, name: String, w: Int, h: Int): List<String> {
        val said = ArrayList<String>()
        inst.runOnMainSync {
            val d = ctx.resources.displayMetrics.density
            val view = v.apply(ctx, FrameLayout(ctx)); view.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            fun walk(x: View) { if (x.visibility != View.VISIBLE) return; if (x is TextView) said += x.text.toString(); if (x is android.view.ViewGroup) for (i in 0 until x.childCount) walk(x.getChildAt(i)) }
            walk(view)
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); view.draw(Canvas(b))
            java.io.File(java.io.File(ctx.filesDir, "shots").also { it.mkdirs() }, "$name.jpg").outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        }
        return said
    }

    @Test fun theWidgetsShowWhatsNextAndTheJobs() {
        val r = OwnReminders.Reminder("widget-test", "Call the plumber", true, System.currentTimeMillis() + 3_600_000, Schedule())
        OwnReminders.add(ctx, r)
        try {
            val next = drawn(Widgets.nextView(ctx), "widget-next", 200, 90)
            assertEquals("Next up", next[0]); assertEquals("Call the plumber", next[1]); assertTrue(next[2].isNotBlank())
        } finally { OwnReminders.remove(ctx, "widget-test") }
        assertEquals(listOf("Scan a document", "Is this a scam?", "Find my car", "Build your own"), drawn(Widgets.quickView(ctx), "widget-quick", 320, 96))
        assertTrue(drawn(Widgets.mineView(ctx), "widget-mine", 320, 96).isNotEmpty())
    }

    @Test fun aLongPressOffersFourJobs() {
        IconShortcuts.set(ctx)
        val s = ShortcutManagerCompat.getDynamicShortcuts(ctx)
        assertEquals(setOf("quick-docs", "quick-safety", "quick-parked", "quick-builder"), s.map { it.id }.toSet())
        assertTrue(s.all { it.intent.getStringExtra("route") != null })
    }

    @Test fun aQuestionIsAnsweredFromWhatsKept() {
        val was = ReceiptStore.load(ctx)
        ReceiptStore.save(ctx, was + Receipt(id = 4711, merchant = "Home Depot", total = "$129.99", purchaseMs = System.currentTimeMillis() - 40L * 86_400_000, warrantyMonths = 12, imagePath = "", rawText = "RYOBI DRILL KIT 129.99", items = listOf("Ryobi cordless drill")))
        try {
            go("ask")
            rule.waitUntil(30_000) { rule.onAllNodesWithTag("ask-field").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("ask-field").performTextInput("What did the drill cost?"); rule.onNodeWithTag("ask-field").performImeAction()
            rule.waitUntil(20_000) { rule.onAllNodesWithTag("ask-line").fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(hasText("Home Depot: $129.99")).assertExists()
            Shots.save("ask-answer")
        } finally { ReceiptStore.save(ctx, was) }
    }

    @Test fun aPickedLanguageIsUsedAtOnceAndTheAppFollowsThePhoneAgain() {
        go("home")
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("tab-bar").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Settings").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("set-language").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("set-language").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Español")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Español")).performScrollTo().performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Ajustes").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("es", I18n.lang); Shots.save("settings-spanish")
        I18n.choose(ctx, ""); assertEquals("en", I18n.lang)
    }
}

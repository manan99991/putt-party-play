package com.handytools.app

import android.content.Context
import android.content.Intent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.handytools.app.ui.ALL_TOOLS
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every page there is, opened and photographed, with the faults a machine can see: words cut off with "…", things under the
 * phone's bars, a dead strip at the bottom, controls too small to hit, over each other or off the edge.
 */
@RunWith(AndroidJUnit4::class)
class PagesOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private fun sh(c: String) = device.executeShellCommand(c)
    /** The three buttons or the thin bar at the bottom, and the phone saying that it has changed: asked once, it sometimes hadn't. */
    private fun bar(three: Boolean) {
        val want = if (three) "0" else "2"
        repeat(4) {
            sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar." + if (three) "threebutton" else "gestural")
            val end = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < end) { if (sh("settings get secure navigation_mode").trim() == want) {
                // The change before this one may still be on its way: it has to stay so for a while.
                var held = 0; while (held < 6 && sh("settings get secure navigation_mode").trim() == want) { Thread.sleep(1_000); held++ }
                if (held == 6) return else break
            }; Thread.sleep(500) }
        }
        android.util.Log.i("NEWWORK", "NEWWORK|pages|the phone's buttons didn't change to $want")
    }
    private val extra = listOf("home", "settings", "ask", "alltools", "privacy", "recentlydeleted", "onboarding", "paywall", "autoruns", "builder", "shortcut", "wallet", "lock/collage", "have", "oldmedicines", "medreminder", "daydiary", "rest", "voice", "audiolab", "contacts", "cards", "sticker", "menu", "textstudio", "planner", "untangle", "seeread", "measure", "video",
        "audioconvert", "audiocompress", "ringtone", "audioedit", "audiomix", "audioclean", "audiotags", "soundboard", "meetingnotes", "audiostudio", "speechnotes")
    private val routes = (extra + ALL_TOOLS.map { it.route }).distinct()
    @After fun back() { sh("wm size reset"); sh("wm density reset"); sh("settings put system font_scale 1.0"); bar(three = false) }

    private fun under(n: SemanticsNode, list: ArrayList<SemanticsNode> = ArrayList()): List<SemanticsNode> { n.children.forEach { list += it; under(it, list) }; return list }
    private fun name(n: SemanticsNode): String = (n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: under(n).firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: it.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() } ?: n.config.getOrNull(SemanticsProperties.TestTag) ?: "?").take(40)

    private fun faults(): List<String> {
        val out = LinkedHashSet<String>(); val d = ctx.resources.displayMetrics.density
        val root = rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull() ?: return listOf("no page")
        val ins = ViewCompat.getRootWindowInsets((root.root as ViewRootForTest).view)!!; val top = ins.getInsets(WindowInsetsCompat.Type.statusBars()).top; val nav = ins.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        val w = root.boundsInRoot.width; val h = root.boundsInRoot.height; val all = under(root).filter { it.boundsInRoot.width > 0 && it.boundsInRoot.height > 0 }
        val scrolls = all.filter { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
        fun inScroll(n: SemanticsNode): Boolean { var p = n.parent; while (p != null) { if (p.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) return true; p = p.parent }; return false }
        for (n in all) {
            val r = n.boundsInRoot
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.let { a -> val l = ArrayList<TextLayoutResult>(); a(l); l.firstOrNull()?.let { t ->
                val said = t.layoutInput.text.text.take(60)
                if (com.handytools.app.ui.splitsAWord(t)) out += "split word: $said"
                if ((0 until t.lineCount).any { t.isLineEllipsized(it) }) out += "cut: $said"
                else if (t.multiParagraph.didExceedMaxLines || t.size.height + 6 < t.multiParagraph.height) out += "loses words: $said"
            } }
            if (n.config.contains(SemanticsProperties.Text) && r.top < top - 1 && !inScroll(n)) out += "under the clock: " + name(n)
            if (n.config.contains(SemanticsProperties.Text) && r.bottom > h - nav + 1 && !inScroll(n)) out += "under the phone's bar: " + name(n)
        }
        val taps = all.filter { it.config.contains(SemanticsActions.OnClick) }
        for (n in taps) { val r = n.touchBoundsInRoot; if ((r.width < 44 * d || r.height < 44 * d) && n.boundsInRoot.let { it.top > top && it.bottom < h - nav } && n.size.width * 1f == n.boundsInRoot.width && n.size.height * 1f == n.boundsInRoot.height) out += "small (${(r.width / d).toInt()}x${(r.height / d).toInt()}): " + name(n)
            if (n.positionInRoot.x < -1 || n.positionInRoot.x + n.size.width > w + 1) { var p = n.parent; var side = false; while (p != null) { if (p.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null) side = true; p = p.parent }; if (!side) out += "off the edge: " + name(n) } }
        val rects = taps.map { it to it.boundsInRoot }
        for (i in rects.indices) for (j in i + 1 until rects.size) { val (a, ra) = rects[i]; val (b, rb) = rects[j]; if (kin(a, b)) continue; val x: Rect = ra.intersect(rb); if (x.width > 4 && x.height > 4) out += "over each other: ${name(a)} / ${name(b)}" }
        // What is lowest that belongs to the page: a scrolling page has to reach the phone's bar.
        scrolls.maxByOrNull { it.boundsInRoot.height }?.let { s -> val end = s.boundsInRoot.bottom; val next = all.filter { it.boundsInRoot.top >= end - 1 && !inScroll(it) }.minOfOrNull { it.boundsInRoot.top } ?: (h - nav)
            if ((next - end) / d > 12) out += "dead strip of ${((next - end) / d).toInt()} dp" }
        return out.toList()
    }
    private fun kin(a: SemanticsNode, b: SemanticsNode): Boolean { fun up(x: SemanticsNode, y: SemanticsNode): Boolean { var p = x.parent; while (p != null) { if (p.id == y.id) return true; p = p.parent }; return false }; return up(a, b) || up(b, a) }

    private fun look(setup: String, list: List<String> = routes, theme: String? = null) {
        com.handytools.app.ui.Onboarding.markSeen(ctx); val failed = ArrayList<String>(); var n = 0
        val billing = HandyApp.instance.billing; val was = billing.isPremium.value
        for (r in list) {
            billing.setPreviewPremium(if (r == "paywall") false else was); billing.setPreviewTrial(if (r == "paywall") 7 else null)          // the plans and their prices, as someone without Pro sees them
            val s = runCatching { ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", r)) }.getOrNull() ?: run { failed += r; null } ?: continue
            val ok = runCatching {
                repeat(6) { Thread.sleep(250); runCatching { rule.waitForIdle() } }
                if (r == "paywall") { androidx.test.uiautomator.UiDevice.getInstance(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()).wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.text(com.handytools.app.I18n.t("Every helper and every builder step, no limits."))), 15_000); Thread.sleep(900) }
                Shots.save("page-$setup-${r.replace('/', '_')}"); n++
                // A live gauge (Level and compass) redraws all the time, so it's read in a pause between two readings.
                var f: List<String>? = null; var why: Throwable? = null
                for (k in 0 until 8) { runCatching { faults() }.onSuccess { f = it }.onFailure { why = it }; if (f != null || why?.javaClass?.simpleName != "ComposeNotIdleException") break; Thread.sleep(300) }
                if (f == null) throw why!!
                java.io.File(java.io.File(ctx.filesDir, "shots").also { it.mkdirs() }, "faults-$setup.txt").appendText(f!!.joinToString("") { "$r|$it\n" })
            }
            if (ok.isFailure) { failed += "$r (${ok.exceptionOrNull()?.javaClass?.simpleName})"; android.util.Log.i("NEWWORK", "NEWWORK|page|$setup|$r|couldn't be looked at") }
            runCatching { s.close() }
        }
        android.util.Log.i("NEWWORK", "NEWWORK|pages|$setup|photographed $n of ${list.size}, not opened: $failed")
        assertEquals("pages that couldn't be opened", emptyList<String>(), failed)
        if (setup == "3b" || setup == "big") assertEquals("photographed with the three buttons", "0", sh("settings get secure navigation_mode").trim())
        val file = java.io.File(java.io.File(ctx.filesDir, "shots"), "faults-$setup.txt")
        val broken = file.takeIf { it.exists() }?.readLines().orEmpty().filter { "|split word: " in it || "|loses words: " in it }.distinct()
        broken.forEach { android.util.Log.i("NEWWORK", "NEWWORK|broken|$setup|$it") }
        assertEquals("words split in the middle, or lost", emptyList<String>(), broken)
    }

    /** The most used tools with something in them: a made-up photo, PDF, clip or recording loaded, and what came of it. */
    private fun asset(path: String): java.io.File = java.io.File(java.io.File(ctx.cacheDir, "pages").also { it.mkdirs() }, path.substringAfterLast('/')).also { f ->
        if (!f.exists()) androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open(path).use { i -> f.outputStream().use { i.copyTo(it) } } }
    private val things = listOf("media" to "tools-a/person.jpg", "scrubber" to "tools-a/letter.jpg", "docs" to "tools-a/letter.jpg", "receipts" to "tools-a/receipt1.jpg", "sorted" to "tools-a/bill.jpg",
        "translate" to "tools-b/menu.jpg", "meme" to "tools-b/cat.jpg", "sticker" to "tools-b/cat.jpg", "faceemoji" to "tools-b/person.jpg", "identify" to "tools-b/cat.jpg", "cards" to "tools-a/card1.jpg", "scancsv" to "tools-a/table.jpg",
        "billsplit" to "tools-a/receipt1.jpg", "fitit" to "tools-a/person.jpg", "safety" to "tools-a/letter.jpg", "menu" to "tools-a/menu.jpg", "planner" to "tools-a/board.jpg", "pdfsign" to "files/letter.pdf", "pdfpages" to "files/letter.pdf",
        "video" to "files/standard.mp4", "audioedit" to "tools-b/nodate.m4a", "converter" to "tools-a/table.jpg", "terms" to "tools-a/letter.jpg", "fileviewer" to "files/data.csv")
    private fun filled(setup: String) {
        com.handytools.app.ui.Onboarding.markSeen(ctx); val failed = ArrayList<String>(); val lost = ArrayList<String>(); val inst = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        for ((r, path) in things) {
            fun words(): Set<String> = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().flatMap { n -> n.config[SemanticsProperties.Text].map { it.text } }.toSet()
            // The page with nothing in it, to know the file by what it adds.
            val bare = runCatching { ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", r)).use { repeat(8) { Thread.sleep(250); runCatching { rule.waitForIdle() } }; words() } }.getOrDefault(emptySet())
            val ok = runCatching {
                inst.runOnMainSync { com.handytools.app.tools.ToolInbox.give(ctx, r, listOf(com.handytools.app.tools.Share.address(ctx, asset(path)))) }
                ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", r)).use {
                    // Until it stops working, as a person waits: at most 40 s.
                    // The page only draws and works while the test lets its clock run, so it's nudged all the time instead of slept on:
                    // asleep, most tools stood there with nothing in them.
                    fun live(ms: Long) { val t = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < t) { runCatching { rule.waitForIdle() }; Thread.sleep(150) } }
                    val end = System.currentTimeMillis() + 30_000
                    while (!com.handytools.app.tools.ToolInbox.empty && System.currentTimeMillis() < end) live(300)      // the page has it
                    live(8_000); var left = 40
                    while (left-- > 0 && rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNodes().any { n -> n.config[SemanticsProperties.ProgressBarRangeInfo].let { p -> p.current == 0f && p.range.start == p.range.endInclusive } }) live(1_000)
                    Shots.save("full-$setup-$r")
                    val new = words() - bare
                    android.util.Log.i("NEWWORK", "NEWWORK|filled|$r|${com.handytools.app.tools.ToolInbox.empty}|" + new.take(8).joinToString(" ; ") { it.take(40) })
                    if (!com.handytools.app.tools.ToolInbox.empty || new.size < 2) lost += r
                    // A live gauge (Level and compass) redraws all the time, so it's read in a pause between two readings.
                var f: List<String>? = null; var why: Throwable? = null
                for (k in 0 until 8) { runCatching { faults() }.onSuccess { f = it }.onFailure { why = it }; if (f != null || why?.javaClass?.simpleName != "ComposeNotIdleException") break; Thread.sleep(300) }
                if (f == null) throw why!!
                java.io.File(java.io.File(ctx.filesDir, "shots"), "faults-full-$setup.txt").appendText(f!!.joinToString("") { x -> "$r|$x\n" })
                }
            }
            if (ok.isFailure) failed += "$r (${ok.exceptionOrNull()?.javaClass?.simpleName})"
        }
        assertEquals("tools that couldn't show what they were given", emptyList<String>(), failed)
        assertEquals("tools whose page doesn't show the file they were handed", emptyList<String>(), lost)
    }
    @Test fun withThingsInThem() { bar(three = true); filled("3b") }
    @Test fun a3Buttons() { bar(three = true); look("3b") }
    @Test fun gestures() { bar(three = false); look("gest", listOf("home", "settings", "builder", "collage", "receipts", "paywall", "autoruns", "contacts", "scancsv", "translate", "onboarding", "fileviewer", "vault", "docs", "wallet", "shortcut", "alltools", "procam", "codes", "pdfsign")) }
    @Test fun bigText() { bar(three = true); sh("wm size 1080x2340"); sh("wm density 480"); sh("settings put system font_scale 1.3"); Thread.sleep(4_000); look("big") }
    /** The largest text the phone has. */
    @Test fun hugeText() { bar(three = true); sh("settings put system font_scale 2.0"); Thread.sleep(4_000); look("huge") }
    @Test fun lightTheme() {
        val was = com.handytools.app.ui.ThemeStore.load(ctx); val light = com.handytools.app.ui.TenzyTheme.DAYLIGHT
        com.handytools.app.ui.ThemeStore.set(ctx, light)
        try { look("light", listOf("home", "settings", "alltools", "meme", "pdfsign", "accident", "wallet", "builder", "autoruns", "collage", "receipts", "scancsv", "translate", "paywall", "onboarding", "contacts", "docs")) } finally { com.handytools.app.ui.ThemeStore.set(ctx, was) }
    }
}

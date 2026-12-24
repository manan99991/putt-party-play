package com.handytools.app

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import com.handytools.app.tools.builder.BuilderHandoff
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** "Is this what you meant?", looked at in three languages at normal and largest text; its No leads to the steps, the nearest tools or other words; and one question is all that's ever asked. */
@RunWith(AndroidJUnit4::class)
class PlanPagesOnDeviceTest {
    private lateinit var h: Hands; private val inst = InstrumentationRegistry.getInstrumentation()
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { String(it.readBytes()) }
    @Before fun up() { h = Hands() }
    @After fun down() { sh("settings put system font_scale 1.0"); I18n.choose(h.ctx, ""); h.close() }
    private fun ask(s: String) { h.open("builder"); inst.runOnMainSync { BuilderHandoff.ask = s }; Thread.sleep(1800) }
    /** The words on each button: this page's tags aren't seen from outside. */
    private fun w(tag: String) = I18n.t(mapOf("plan-no" to "No, something else", "plan-else-change" to "Change the steps", "plan-else-say" to "Say it another way", "which-first" to "Go on without it")[tag]!!)
    private fun press(tag: String) { h.tap(w(tag)); Thread.sleep(1200) }

    @Test fun thePlanPages() {
        val unsure = mapOf("en" to "make my video 50% smaller", "es" to "haz mi foto más pequeña que 5 megas", "hi" to "मेरी फ़ोटो को 5 एमबी से छोटा करो")
        val sure = mapOf("en" to "shrink my photo and turn it into a pdf", "es" to "turn my photo into a pdf", "hi" to "turn my photo into a pdf")
        val dont = mapOf("en" to "summarise my pdf but leave out the prices", "es" to "reduce mi video a 20 megas sin cambiar el orden", "hi" to "मेरे पीडीएफ का सारांश बनाओ, कीमत मत लिखो")
        for (l in listOf("en", "es", "hi")) { inst.runOnMainSync { I18n.choose(h.ctx, if (l == "en") "" else l) }
            for (scale in listOf("1.0", "2.0")) { sh("settings put system font_scale $scale"); Thread.sleep(2500); val n = "$l-${if (scale == "1.0") "normal" else "largest"}"
                ask(unsure[l]!!); assertTrue("it asks whether this was meant, $n", h.until(10, I18n.t("Is this what you meant?"))); h.shot("plan-meant-$n")
                press("plan-no"); assertTrue("No leads somewhere, $n", h.find(w("plan-else-change")) != null); h.shot("plan-no-$n")
                assertTrue(h.find(w("plan-else-say")) != null); h.shot("plan-no-more-$n"); h.tap(I18n.t("Back to the plan")); assertTrue("back to the plan, $n", h.until(10, I18n.t("Is this what you meant?")))
                ask(sure[l]!!); assertTrue("the same page when it's sure, $n", h.until(10, I18n.t("This will:"))); assertTrue(!h.says(I18n.t("Is this what you meant?"))); h.shot("plan-sure-$n")
                ask(dont[l]!!); assertTrue("one question, $n: ", h.until(10, dontWords(l))); h.shot("plan-dont-$n")
                press("which-first"); assertTrue("then the plan, $n", h.until(10, I18n.t("This will:"))); assertTrue("not asked again, $n", !h.says(I18n.t("Is this what you meant?")) && !h.says(w("which-first"))); assertTrue("it names what it leaves, $n", h.find(I18n.t("Not included: %@.").substringBefore("%").trim()) != null); h.shot("plan-answered-$n") } }
    }
    private fun dontWords(l: String) = I18n.t("Go on without it")
    @Test fun noOpensTheStepsAndTheTools() {
        ask("make my video 50% smaller"); assertTrue(h.until(10, "Is this what you meant?")); press("plan-no"); press("plan-else-change"); assertTrue("the steps to change", h.until(10, "Save||Add a step||Build a tool")); h.shot("plan-no-steps")
        ask("make my video 50% smaller"); press("plan-no"); h.tap("Edit a video"); Thread.sleep(1500); assertTrue("a tool opened", h.until(10, "Choose a video")); h.shot("plan-no-tool")
        ask("make my video 50% smaller"); press("plan-no"); press("plan-else-say"); assertTrue("the words are still there to change", h.ui.findObjects(By.clazz("android.widget.EditText")).any { "50% smaller" in it.text }); h.shot("plan-no-say")
    }
    /** What was left out and has a step goes in with one tap: it's a step of the plan then, and isn't called missing any more. */
    @Test fun addPutsTheMissingPartIn() {
        ask("make a gif from my video that is 3 seconds long"); assertTrue(h.until(10, "Not included")); assertTrue(h.says("3 seconds")); h.shot("plan-add-before")
        h.tap("Add: Keep only the first 3 seconds"); Thread.sleep(800); assertTrue("it's the plan's own step now", h.until(5, "1. Keep only the first 3 seconds") && h.says("2. Make a GIF")); assertTrue("and not missing", !h.says("Not included") && !h.says("Add:")); h.shot("plan-add-after")
        ask("speed my video up 1.5 times"); assertTrue(h.until(10, "1.5x faster")); assertTrue(h.says("Here's the plan")); h.shot("plan-speed")
        ask("make my video 3 times slower"); assertTrue(h.until(10, "Change the speed: 3x slower")); h.shot("plan-speed-slower")
    }
    /** Nothing fits: what there is to do with what they have, as Home has it, and another go. Never a bare no. */
    @Test fun nothingFitsShowsWhatCanBeDone() {
        ask("fix my printer"); assertTrue(h.until(10, "What do you have?")); for (w in listOf("A photo", "A video", "A PDF", "A recording", "Some text", "Say it another way")) assertTrue(w, h.find(w) != null); h.shot("plan-nothing")
        h.tap("A PDF"); assertTrue("its jobs", h.until(5, toolName("pdfsign"))); h.shot("plan-nothing-pdf"); h.tap("Say it another way"); assertTrue("the words are there", h.ui.findObjects(By.clazz("android.widget.EditText")).any { "printer" in it.text }); assertTrue(!h.says("What do you have?"))
        ask("join my videos together"); assertTrue(h.until(10, "Join the videos one after another")); assertTrue(h.says("Here's the plan")); h.shot("plan-join")
        ask("trim my video to one minute"); assertTrue(h.until(10, "60 seconds")); assertTrue(!h.says("Not included")); ask("summarise my pdf in 120 words"); assertTrue(h.until(10, "Not included")); assertTrue(h.says("120 words")); h.shot("plan-number")
    }
    private fun toolName(r: String) = com.handytools.app.ui.HomeShelves.jobName(r) ?: r
    /** 30,000 letters: the styles, the button and Copy are on the page without hunting for them. */
    @Test fun aLongTextKeepsItsButtonsInSight() { val long = "The meeting moved to thursday and i think we should tell every one about it before lunch. ".repeat(340); assertTrue(long.length > 30_000)
        h.open("textstudio"); Thread.sleep(1500); h.type(0, long); assertTrue("the letters are in", h.until(40, "Rewrite")); val seen = h.ui.displayHeight; h.shot("long-text")
        for (w in listOf("Rewrite", "Shorten", "Fix spelling")) { var there = false; for (k in 0 until 20) { there = h.ui.findObjects(By.textContains(w)).any { runCatching { it.visibleBounds.bottom in 1 until seen }.getOrDefault(false) }; if (there) break; Thread.sleep(1000) }; assertTrue("$w without a swipe", there) }
        h.tap("Shorten"); Thread.sleep(3000); h.ui.findObjects(By.textContains("horten")).last().click(); var swipes = 0; val end = System.currentTimeMillis() + 90_000
        while (h.ui.findObjects(By.text("Copy")).isEmpty() && System.currentTimeMillis() < end) { Thread.sleep(3000); if (h.ui.findObjects(By.text("Copy")).isEmpty() && swipes < 4) { h.swipe(true); swipes++ } }
        h.shot("long-text-result"); android.util.Log.i("NEWWORK", "NEWWORK|long|Copy after $swipes swipes"); assertTrue("Copy after $swipes swipes", h.ui.findObjects(By.text("Copy")).isNotEmpty() && swipes <= 2)
    }
}

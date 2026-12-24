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
    private fun ask(s: String) { inst.runOnMainSync { BuilderHandoff.ask = s }; h.open("builder"); Thread.sleep(1500) }
    private fun has(tag: String) = h.ui.findObject(By.res(tag)) != null
    private fun reach(tag: String): androidx.test.uiautomator.UiObject2 { var k = 0; while (!has(tag) && k++ < 14) h.swipe(true); return h.ui.findObject(By.res(tag)) ?: run { Shots.save("missing-$tag"); throw AssertionError("not on the page: $tag") } }
    private fun press(tag: String) { reach(tag).click(); Thread.sleep(1200) }

    @Test fun thePlanPages() {
        val unsure = mapOf("en" to "speed my video up 1.5 times", "es" to "haz mi foto más pequeña que 5 megas", "hi" to "मेरी फ़ोटो को 5 एमबी से छोटा करो")
        val dont = mapOf("en" to "summarise my pdf but leave out the prices", "es" to "reduce mi video a 20 megas sin cambiar el orden", "hi" to "मेरे पीडीएफ का सारांश बनाओ, कीमत मत लिखो")
        for (l in listOf("en", "es", "hi")) { inst.runOnMainSync { I18n.choose(h.ctx, if (l == "en") "" else l) }
            for (scale in listOf("1.0", "2.0")) { sh("settings put system font_scale $scale"); Thread.sleep(2500); val n = "$l-${if (scale == "1.0") "normal" else "largest"}"
                ask(unsure[l]!!); assertTrue("it asks whether this was meant, $n", h.until(10, I18n.t("Is this what you meant?"))); h.shot("plan-meant-$n")
                press("plan-no"); assertTrue("No leads somewhere, $n", has("plan-else") || has("plan-else-change")); h.shot("plan-no-$n")
                reach("plan-else-say"); h.shot("plan-no-more-$n")
                ask(dont[l]!!); assertTrue("one question, $n: ", h.until(10, dontWords(l))); h.shot("plan-dont-$n")
                press("which-first"); assertTrue("then the plan, $n", h.until(10, I18n.t("This will:"))); assertTrue("not asked again, $n", !h.says(I18n.t("Is this what you meant?")) && !has("which-way")); h.shot("plan-answered-$n") } }
    }
    private fun dontWords(l: String) = I18n.t("What about “%@”?").substringBefore("“").substringBefore("«").trim().ifEmpty { I18n.t("Leave that part out") }
    @Test fun noOpensTheStepsAndTheTools() {
        ask("speed my video up 1.5 times"); assertTrue(h.until(10, "Is this what you meant?")); press("plan-no"); press("plan-else-change"); assertTrue("the steps to change", h.until(10, "Save||Add a step||Build a tool")); h.shot("plan-no-steps")
        ask("speed my video up 1.5 times"); press("plan-no"); press("builder-near-0"); Thread.sleep(1500); assertTrue("a tool opened", !has("plan-page")); h.shot("plan-no-tool")
        ask("speed my video up 1.5 times"); press("plan-no"); press("plan-else-say"); assertTrue("the words are still there to change", h.ui.findObjects(By.clazz("android.widget.EditText")).any { "1.5 times" in it.text }); h.shot("plan-no-say")
    }
}

package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** A locked PDF opened fifteen times over with a finger and the keyboard only, the app running as it does for a person (none of the Compose test tools, which crashed once here). */
@RunWith(AndroidJUnit4::class)
class LockedManyOnDeviceTest {
    private lateinit var h: Hands
    @Before fun up() { h = Hands() }
    @After fun down() { h.close() }
    @Test fun fifteenTimesWithoutTheTestTools() {
        val plain = File(h.room, "plain.pdf").also { o -> androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("files/letter.pdf").use { i -> o.outputStream().use { i.copyTo(it) } } }
        OffMain().use { eye ->
        for (go in 1..15) {
            File(h.ctx.cacheDir, "unlocked").deleteRecursively()
            val shut = File(h.room, "locked$go.pdf"); assertTrue(com.handytools.app.tools.pdf.PdfSecure.apply(h.ctx, plain, shut, com.handytools.app.tools.pdf.PdfSecureRules.Protection(watermark = "", openPassword = "maple7")))
            h.offer = listOf(shut); h.open("pdfsign"); h.tap("Choose a PDF"); assertTrue("asked, time $go", h.until(20, "Its password"))
            h.ui.findObject(By.clazz("android.widget.EditText")).click(); val end = System.currentTimeMillis() + 15_000
            while ("mInputShown=true" !in h.ui.executeShellCommand("dumpsys input_method") && System.currentTimeMillis() < end) Thread.sleep(300)
            h.ui.executeShellCommand("input text wrong"); Thread.sleep(600); h.ui.findObject(By.text("Open it")).click(); assertTrue("told it's wrong, time $go", h.until(15, "That password didn't open it"))
            h.ui.executeShellCommand("input keyevent 67 67 67 67 67"); h.ui.executeShellCommand("input text maple7"); Thread.sleep(600)
            if (go % 2 == 0) h.ui.findObject(By.text("Open it")).click() else h.ui.executeShellCommand("input keyevent 66")
            val by = System.currentTimeMillis() + 20_000; while ((h.says("Its password") || h.says("Opening…")) && System.currentTimeMillis() < by) Thread.sleep(300)
            if (h.says("Its password") || h.says("Choose a PDF")) { Shots.save("locked-not-opened"); val box = h.ui.findObject(By.clazz("android.widget.EditText")); throw AssertionError("opened, time $go: the box holds ${box?.text?.length} of 6, wrong said: ${h.says("didn't open it")}, a page to choose: ${h.says("Choose a PDF")}") }
            android.util.Log.i("NEWWORK", "NEWWORK|locked with a finger|$go of 15 opened")
        }
        // Without the test tool nothing in Tenzy measures the screen from another thread.
        assertTrue("measured off the main thread", eye.said("with a finger only").isEmpty()); assertTrue("it looked", eye.looks > 1000) }
    }
}

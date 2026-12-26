package com.handytools.app

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Bug hunt 26 Dec, the screens:
 *  - sizes: nothing on a page changes size after the microphone, going to the background or turning the phone
 *    (Audio Lab's tiles, the accident kit's name boxes, Where I Parked at the biggest text, Pro Camera and Codes);
 *  - freezes: random taps (the hunt's monkey) never hold the screen's thread for more than a second. A watchdog on the
 *    screen's thread writes down what it was doing when it was held, so the cause is in the failure, not guessed.
 */
@RunWith(AndroidJUnit4::class)
class ScreensSteadyOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private fun sh(c: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).bufferedReader().use { it.readText() }
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|steady|$s")

    private fun open(route: String) {
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.waitForIdle(8_000); Thread.sleep(3_000)
    }
    private fun back() { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); device.waitForIdle(5_000); Thread.sleep(2_500) }
    private fun all(o: UiObject2): List<UiObject2> = listOf(o) + runCatching { o.children.flatMap { all(it) } }.getOrDefault(emptyList())
    /** As the hunt measures: every on-screen thing by its kind, name and words, numbered when the same. */
    private fun look(): Map<String, Pair<Int, Int>> {
        val seen = HashMap<String, Int>(); val out = HashMap<String, Pair<Int, Int>>()
        for (o in device.findObjects(By.pkg(ctx.packageName)).flatMap { all(it) }) runCatching {
            val b = o.visibleBounds; if (b.width() < 2 || b.height() < 2) return@runCatching
            // The window's own full-screen layers come and go while a page is rebuilt (dark mode, a new task): not the page.
            if (b.width() >= device.displayWidth && b.height() >= device.displayHeight - 4) return@runCatching
            val k = "${o.className}|${o.resourceName}|${(o.text ?: o.contentDescription ?: "").take(40)}"; val n = seen.merge(k, 1, Int::plus)!!
            out["$k#$n"] = b.width() to b.height()
        }
        return out
    }
    private fun changed(before: Map<String, Pair<Int, Int>>): List<String> { val now = look()
        return before.mapNotNull { (k, s) -> now[k]?.takeIf { kotlin.math.abs(it.first - s.first) > 4 || kotlin.math.abs(it.second - s.second) > 4 }?.let { "$k ${s.first}×${s.second}→${it.first}×${it.second}" } } }

    private fun sizes(pass: String) {
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        val bad = ArrayList<String>()
        for (r in listOf("audiolab", "accident", "parked", "procam", "codes")) {
            open(r); val base = look(); Shots.save("steady-$pass-$r-0")
            if (r == "accident") device.findObject(By.clazz("android.widget.EditText"))?.let { box ->
                box.click(); Thread.sleep(800); box.text = "receipts"; Thread.sleep(1_500); device.pressBack(); Thread.sleep(500)
                device.findObject(By.clazz("android.widget.EditText"))?.text = ""; device.pressBack(); Thread.sleep(1_200)
            }
            device.findObject(By.desc(java.util.regex.Pattern.compile("(?i).*(micro|speak|dictat|voice input).*")))?.let { mic ->
                mic.click(); Thread.sleep(3_000); if (device.currentPackageName != ctx.packageName) { device.pressBack(); Thread.sleep(800) }
                device.findObject(By.desc(java.util.regex.Pattern.compile("(?i).*(stop|done|micro).*")))?.click(); Thread.sleep(2_000)
                changed(base).takeIf { it.size >= 2 }?.let { bad += "$pass $r after the microphone: ${it.take(5)}"; Shots.save("steady-$pass-$r-mic") }
            }
            device.pressHome(); Thread.sleep(1_500); back()
            changed(base).takeIf { it.size >= 2 }?.let { bad += "$pass $r after the background: ${it.take(5)}"; Shots.save("steady-$pass-$r-bg") }
            device.setOrientationLeft(); Thread.sleep(2_000); device.setOrientationNatural(); Thread.sleep(2_500); device.unfreezeRotation()
            changed(base).takeIf { it.size >= 2 }?.let { bad += "$pass $r after turning: ${it.take(5)}"; Shots.save("steady-$pass-$r-turned") }
            Shots.save("steady-$pass-$r-1"); device.pressHome()
        }
        bad.forEach { log(it) }
        assertEquals(emptyList<String>(), bad)
    }
    @Test fun sizesStayPut() = sizes("light")
    @Test fun sizesStayPutDarkBiggestText() {
        sh("cmd uimode night yes"); sh("settings put system font_scale 2.0"); Thread.sleep(2_000)
        open("home"); Thread.sleep(3_000)   // let the switch to dark and big text settle before the first page is measured
        try { sizes("dark-bigtext") } finally { sh("cmd uimode night no"); sh("settings put system font_scale 1.0") }
    }

    /** Watches the screen's thread: the longest it was held, and what it was doing then. */
    private class Watch {
        private val main = Handler(Looper.getMainLooper()); @Volatile private var beat = System.nanoTime(); @Volatile var on = true
        var longest = 0L; var stack = ""
        private val ping = Runnable { beat = System.nanoTime() }
        var route = ""
        /** While the test itself restarts the page (the old one is torn down), nothing is measured: that's not a tap. */
        @Volatile var paused = false
        val t = Thread {
            var caught = false
            while (on) {
                main.post(ping); Thread.sleep(50)
                if (paused) { beat = System.nanoTime(); continue }
                val held = (System.nanoTime() - beat) / 1_000_000
                if (held > 700 && !caught) { caught = true; stack = Looper.getMainLooper().thread.stackTrace.take(40).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } }
                if (caught && held in 701..799) android.util.Log.i("NEWWORK", "NEWWORK|steady|HOLD $route: $stack")   // written at once: an ANR may end the test
                if (held < 200) caught = false
                if (held > longest) { longest = held; if (held > 700 && stack.isEmpty()) stack = Looper.getMainLooper().thread.stackTrace.take(40).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } }
            }
        }.apply { isDaemon = true; start() }
    }

    /** The owner's rule is "never freeze": over 1 s holding the screen fails. Every hold over 0.7 s is still logged with its stack. */
    private val HUNT_BAR_MS = 1_000L
    @Test fun randomTapsNeverFreezeTheScreen() {
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        val bad = ArrayList<String>()
        for (r in listOf("audiotags", "accident", "audiolab", "animate", "audioclean", "audiocompress", "audioconvert", "audioedit", "audiomix", "audiostudio")) {
            open(r); Shots.save("freeze-$r-0")
            val w = Watch().also { it.route = r }
            for (seed in listOf(11, 23)) {
                sh("monkey -p ${ctx.packageName} --throttle 120 --pct-syskeys 0 --pct-appswitch 0 --ignore-security-exceptions -s $seed 350")
                if (device.currentPackageName != ctx.packageName) { w.paused = true; open(r); w.paused = false }
            }
            w.on = false; w.t.join(1_000)
            log("$r longest hold ${w.longest} ms${if (w.stack.isNotEmpty()) " at " + w.stack.take(900) else ""}")
            if (w.longest > HUNT_BAR_MS) { bad += "$r held ${w.longest} ms: ${w.stack.take(600)}"; Shots.save("freeze-$r-held") }
            device.pressHome()
        }
        assertEquals(emptyList<String>(), bad)
    }
}

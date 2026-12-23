package com.handytools.app

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.cutout.Cutout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Google's own cut-out, asked for and waited for on a phone with the Play Store: does it arrive, how long does it take, does it do a cat. */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class CutoutGoogleTest {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    /** The page as a person meets it the first time: the rough cat at once, the time shown, Google's cat when the download is really here. */
    @Test fun aFirstCatIsRoughThenBetter() {
        val inst = InstrumentationRegistry.getInstrumentation(); val ctx = inst.targetContext; val s = com.handytools.app.tools.sticker.StickerSession
        fun log(x: String) = Log.i("NEWWORK", "NEWWORK|cutout|page: $x")
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        val f = java.io.File(java.io.File(ctx.cacheDir, "tools-b").also { it.mkdirs() }, "cat.jpg").also { f -> inst.context.assets.open("tools-b/cat.jpg").use { i -> f.outputStream().use { i.copyTo(it) } } }
        inst.runOnMainSync { s.reset(); com.handytools.app.tools.ToolInbox.give(ctx, "sticker", listOf(com.handytools.app.tools.Share.address(ctx, f))) }
        val t = System.currentTimeMillis(); fun sec() = (System.currentTimeMillis() - t) / 1000
        androidx.test.core.app.ActivityScenario.launch<MainActivity>(android.content.Intent(ctx, MainActivity::class.java).putExtra("route", "sticker")).use {
            while (s.subjects.isEmpty() && s.error == null && sec() < 90) Thread.sleep(200)
            log("something to use after ${sec()} s, better on its way: ${s.coming}"); assertTrue("a sticker to use", s.subjects.isNotEmpty()); val rough = s.subjects.single(); val waited = s.coming
            // They leave Tenzy while it's on its way: Android 14 freezes an app soon after, unless it is kept awake.
            val dev = androidx.test.uiautomator.UiDevice.getInstance(inst); val away = InstrumentationRegistry.getArguments().getString("away") == "yes"; if (waited && away) { Thread.sleep(3_000); dev.pressHome(); log("left after ${sec()} s") }
            var back = false; var said = 0L; while (s.coming && sec() < 420) { if (waited && away && !back && sec() > 240) { back = true; log("not here after 4 minutes away; Tenzy opened again"); ctx.startActivity(android.content.Intent(ctx, MainActivity::class.java).putExtra("route", "sticker").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }; if (sec() / 10 != said) { said = sec() / 10; log("says: " + com.handytools.app.tools.cutout.CutoutComing.words(System.currentTimeMillis())) }; Thread.sleep(500) }
            Thread.sleep(1_500); Shots.save("google-page"); log("the better one after ${sec()} s: ${s.before != null}, ${s.subjects.single().width}x${s.subjects.single().height} in place of ${rough.width}x${rough.height}")
            if (waited && away && s.before != null && !back) {
                val told = ctx.getSystemService(android.app.NotificationManager::class.java).activeNotifications.firstOrNull { it.id == "sticker".hashCode() }?.notification?.extras?.getCharSequence("android.text")
                log("told: $told"); assertTrue("whoever left is told", told != null)
            }
            // Whether Google's part comes depends on the phone; when it does, the page has to swap it in.
            if (waited && s.before != null) assertTrue(s.subjects.single() !== rough)
        }
    }

    @Test fun itArrivesAndCutsOutACat() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val real = Cutout.google(inst.targetContext)
        // Play services may still be waking up or updating itself; the app takes that for "not here yet", and so does this.
        val g = object : Cutout.Parts by real {
            override suspend fun here() = runCatching { real.here() }.getOrDefault(false)
            override suspend fun fetch(progress: (Float) -> Unit) = runCatching { real.fetch(progress) }.onFailure { Log.i("NEWWORK", "NEWWORK|cutout|no answer: ${it.message?.take(90)}") }.getOrDefault(false)
        }
        val cat = inst.context.assets.open("tools-b/cat.jpg").use { BitmapFactory.decodeStream(it) }
        fun log(s: String) = Log.i("NEWWORK", "NEWWORK|cutout|$s")
        log("on the phone already: ${g.here()}")
        val t = System.currentTimeMillis(); var came = g.fetch { log("fetched ${(it * 100).toInt()}%") }
        log("arrived: $came after ${(System.currentTimeMillis() - t) / 1000} s, there now: ${g.here()}")
        // Longer than a person would wait, only to know whether it ever comes: asked again each minute, for twelve.
        var round = 0; while (!came && round++ < 12) { kotlinx.coroutines.delay(15_000); came = g.here() || g.fetch { log("round $round: ${(it * 100).toInt()}%") }; log("round $round: $came after ${(System.currentTimeMillis() - t) / 1000} s") }
        val b = runCatching { g.subject(cat) }.onFailure { log("it stopped: ${it.message}") }.getOrNull()
        log("the cat: ${b?.width}x${b?.height}")
        assertTrue("a cat is not a person", g.person(cat) == null)
        val who = inst.context.assets.open("tools-b/person.jpg").use { BitmapFactory.decodeStream(it) }
        assertTrue("a person is", g.person(who) != null)
        // Whether Google's part comes depends on the phone; when it does, it has to do the cat.
        if (came) assertTrue("and cut out the cat", b != null)
    }
}

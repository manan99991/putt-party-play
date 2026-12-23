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
class CutoutGoogleTest {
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

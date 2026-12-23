package com.handytools.app

import android.app.NotificationManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.foundation.verticalScroll
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.bin.AppBin
import com.handytools.app.tools.power.Bedtime
import com.handytools.app.tools.power.NightRecorder
import com.handytools.app.tools.power.NoiseSynth
import com.handytools.app.tools.power.RestAudio
import com.handytools.app.tools.power.RestToolScreen
import com.handytools.app.tools.power.Wav
import com.handytools.app.ui.HandyTheme
import com.handytools.app.tools.power.ProSense
import com.handytools.app.tools.power.ProShots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Sleep Sounds, driven on an emulator (only in a build with the health tools). */
@RunWith(AndroidJUnit4::class)
class SleepSoundsOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun log(s: String) = Log.i("PARITY", "PARITY|$s")
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun text(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    @Test fun sleepSoundsMixesTimesAndRecords() {
        RestAudio.stop(ctx); RestAudio.layers.value = emptyList(); RestAudio.timerMinutes.value = 0
        NightRecorder.read(ctx).forEach { NightRecorder.delete(ctx, it) }
        rule.setContent { HandyTheme { RestToolScreen() } }

        // A ready-made mix plays its sounds at their levels.
        rule.onNodeWithTag("rest-mix-cabin").performScrollTo().performClick()
        rule.waitUntil(5_000) { RestAudio.playing.value }
        assertEquals(listOf(NoiseSynth.Kind.ROOF_RAIN, NoiseSynth.Kind.CAMPFIRE), RestAudio.layers.value.map { it.kind })
        assertEquals("Roof rain + Campfire", text("rest-title"))
        assertEquals(2, rule.onAllNodesWithTag("rest-layer").fetchSemanticsNodes().size)

        // Add a third sound, then a fourth: the first one makes way and the page says so.
        rule.onNodeWithTag("rest-sound-WIND").performScrollTo().performClick()
        rule.onNodeWithTag("rest-sound-OCEAN").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(NoiseSynth.Kind.CAMPFIRE, NoiseSynth.Kind.WIND, NoiseSynth.Kind.OCEAN), RestAudio.layers.value.map { it.kind })
        rule.onNodeWithText("Roof rain made way — a mix holds three sounds.").performScrollTo().assertIsDisplayed()

        // The mix as it's heard is real sound, never clipping.
        val (l, r) = NoiseSynth.mixDown(RestAudio.layers.value, 44100)
        val level = (NoiseSynth.rms(l) + NoiseSynth.rms(r)) / 2
        assertTrue("the mix is heard ($level)", level > 0.03)
        assertTrue("the mix never clips", l.all { kotlin.math.abs(it) <= 1f } && r.all { kotlin.math.abs(it) <= 1f })

        // The sleep timer counts down from 15 minutes.
        rule.onNodeWithTag("rest-timer-15").performScrollTo().performClick()
        rule.waitUntil(3_000) { RestAudio.remaining.value != null }
        val left = RestAudio.remaining.value!!
        assertTrue("timer starts near 15 min ($left)", left in 890..900)
        assertTrue(text("rest-left").startsWith("fades out in 14 min") || text("rest-left").startsWith("fades out in 15 min"))

        // Pause stops it and lets go of the timer.
        rule.onNodeWithTag("rest-play").performScrollTo().performClick()
        rule.waitUntil(3_000) { !RestAudio.playing.value }
        assertEquals(null, RestAudio.remaining.value)

        // Bedtime nudge: on, then a Test run lands in the notifications and opens Sleep Sounds.
        rule.onNodeWithContentDescription("Bedtime nudge").performScrollTo().performClick()
        assertTrue(Bedtime.on(ctx))
        rule.onNodeWithTag("rest-bedtime-on").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("rest-bedtime-test").performScrollTo().performClick()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        rule.waitUntil(3_000) { nm.activeNotifications.any { it.id == 7365 } }
        val note = nm.activeNotifications.first { it.id == 7365 }.notification
        assertEquals("Test run · Time to wind down", note.extras.getCharSequence("android.title")?.toString())
        assertTrue("tapping it opens Sleep Sounds", note.contentIntent != null)
        Bedtime.set(ctx, false, 22, 0)

        // Night recorder: a made-up loud moment (a 2 s tone) is listed, summed up by hour, and goes to Recently deleted.
        rule.onNodeWithContentDescription("Night recorder").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("rest-rec-state").assertExists()
        val f = File(NightRecorder.dir(ctx), "rest-test.wav")
        val pcm = ShortArray(22050 * 2) { (kotlin.math.sin(it * 2 * Math.PI * 440 / 22050) * 12000).toInt().toShort() }
        f.writeBytes(Wav.header(22050, pcm.size * 2L) + Wav.le(pcm))
        // 3 am today is always inside "last night" (6 pm → 2 pm), whenever the test runs — the same window as the iPhone.
        val threeAm = java.time.LocalDate.now().atTime(3, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        NightRecorder.add(ctx, NightRecorder.Event("t1", threeAm, 2.0, 68.0, f.name))
        rule.waitForIdle()
        assertEquals("1 moment · 2 s total", text("rest-rec-count"))
        rule.onNodeWithTag("rest-night").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Noisiest around", substring = true).assertExists()
        // It plays back.
        rule.onNodeWithContentDescription("Play").performScrollTo().performClick()
        rule.waitUntil(3_000) { NightRecorder.playingId.value == "t1" }
        NightRecorder.stopPlayback()
        // Deleted goes to Recently deleted, with its sound.
        rule.onNodeWithContentDescription("Delete").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(NightRecorder.read(ctx).isEmpty())
        assertTrue(AppBin.all(ctx).any { it.kind == "nightClip" && it.files.isNotEmpty() })

        // Listening starts and stops (the emulator's microphone is quiet).
        // Listening starts and stops (the emulator's microphone is quiet). If the emulator has no microphone at all, the
        // page must say why instead of quietly doing nothing.
        rule.onNodeWithTag("rest-rec").performScrollTo().performClick()
        rule.waitUntil(5_000) { NightRecorder.armed.value || NightRecorder.error.value != null }
        Thread.sleep(800)
        if (NightRecorder.error.value != null) {
            rule.onNodeWithTag("rest-rec-error").assertExists()
            log("rest recorder: no microphone on this emulator, the page says so")
        } else {
            rule.waitUntil(5_000) { text("rest-rec-state") == "Listening — quiet" }
            rule.onNodeWithTag("rest-rec").performScrollTo().performClick()
            rule.waitUntil(5_000) { !NightRecorder.armed.value }
        }
        log("rest mix=${RestAudio.layers.value.map { it.kind }} level=$level timer=$left")
    }
}

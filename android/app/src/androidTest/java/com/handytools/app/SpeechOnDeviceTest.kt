package com.handytools.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.Share
import com.handytools.app.tools.SpokenLanguage
import com.handytools.app.tools.ToolInbox
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.power.FileTranscriber
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What stopped the transcript, said as it is, in Voice and Meeting Notes. No emulator can listen, so a stand-in answers in the place of the
 * phone's speech reader, with the codes and calls Android documents; everything around it (opening the sound, the page, the words) is real.
 * That the phone's own reader hears people is only for a real phone.
 */
@RunWith(AndroidJUnit4::class)
class SpeechOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private var open: ActivityScenario<*>? = null
    private var asked: Intent? = null

    @Before fun clean() { com.handytools.app.ui.Onboarding.markSeen(ctx); File(ctx.filesDir, "voice_notes").deleteRecursively(); ctx.getSharedPreferences("spoken_language", 0).edit().clear().commit(); OwnReminders.load(ctx).forEach { OwnReminders.remove(ctx, it.id) } }
    @After fun shut() { runCatching { open?.close() }; FileTranscriber.stand = null; SpokenLanguage.stand = null; OwnReminders.load(ctx).forEach { OwnReminders.remove(ctx, it.id) } }

    private fun reader(say: (RecognitionListener) -> Unit) { FileTranscriber.stand = { l, i -> asked = i; Handler(Looper.getMainLooper()).postDelayed({ say(l) }, 300) } }
    // These two came with Android 13; the test phone is Android 11, so they are found by name on Tenzy's own listener.
    private fun seg(l: RecognitionListener, b: Bundle) { l.javaClass.getMethod("onSegmentResults", Bundle::class.java).apply { isAccessible = true }.invoke(l, b) }
    private fun end(l: RecognitionListener) { l.javaClass.getMethod("onEndOfSegmentedSession").apply { isAccessible = true }.invoke(l) }
    private fun words(vararg s: String) = Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(*s)) }
    private fun go(route: String, sound: Boolean = true) {
        runCatching { open?.close() }
        val f = File(File(ctx.cacheDir, "tools-b").also { it.mkdirs() }, "Team call.m4a").also { f -> inst.context.assets.open("tools-b/nodate.m4a").use { i -> f.outputStream().use { i.copyTo(it) } } }
        if (sound) inst.runOnMainSync { ToolInbox.give(ctx, route, listOf(Share.address(ctx, f))) }
        open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", route)); rule.waitForIdle()
    }
    private fun says(t: String) = rule.onAllNodes(hasText(t, substring = true, ignoreCase = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tag(t: String) = rule.onAllNodes(hasTestTag(t), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun until(ms: Long = 40_000, what: () -> Boolean) = try { rule.waitUntil(ms) { runCatching(what).getOrDefault(false) } } catch (e: Throwable) { Shots.save("speech-waited"); throw e }
    private fun shot(n: String) { runCatching { rule.waitForIdle() }; Thread.sleep(700); Shots.save("speech-$n") }

    private val pack = "Add its speech pack"; private val stopped = "stopped before it could finish"; private val nothing = "No speech recognised"

    @Test fun voiceSaysWhatStoppedIt() {
        for ((code, words, no) in listOf(Triple(12, pack, nothing), Triple(13, pack, nothing), Triple(SpeechRecognizer.ERROR_CLIENT, stopped, nothing), Triple(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, stopped, nothing), Triple(SpeechRecognizer.ERROR_NO_MATCH, nothing, stopped), Triple(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, nothing, stopped))) {
            reader { it.onError(code) }; go("voice"); until { says(words) }; assertFalse("$code isn't $no", says(no)); if (code != 12 && code != 6) shot("voice-$code")
        }
    }

    @Test fun meetingNotesSaysWhatStoppedIt() {
        for ((code, words, no) in listOf(Triple(13, pack, "No speech was found"), Triple(SpeechRecognizer.ERROR_CLIENT, stopped, "No speech was found"), Triple(SpeechRecognizer.ERROR_NO_MATCH, "No speech was found", stopped))) {
            reader { it.onError(code) }; go("meetingnotes"); until { says(words) }; assertFalse("$code isn't $no", says(no)); shot("meeting-$code")
        }
    }

    @Test fun theWordsAreKeptHoweverTheReaderHandsThemOver() {
        reader { seg(it, words("the plumber comes on Tuesday")); seg(it, words("call him before ten")); end(it) }
        go("voice"); until { says("the plumber comes on Tuesday call him before ten") }; shot("voice-words"); assertEquals(null, asked!!.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        // One that stops partway keeps what it had.
        reader { seg(it, words("the first half is here")); it.onError(SpeechRecognizer.ERROR_CLIENT) }; go("voice"); until { says("the first half is here") }
        // One that gives everything at the end, without segments: the page used to wait until the time was up and lose it.
        reader { it.onResults(words("all of it at once")) }; go("voice"); until(12_000) { says("all of it at once") }
    }

    @Test fun theSpokenLanguageIsPickedAndUsed() {
        SpokenLanguage.stand = SpokenLanguage.Can(listOf("en-US", "de-DE"), listOf("fr-FR")); reader { seg(it, words("Der Klempner kommt am Dienstag")); end(it) }
        go("voice", sound = false); until { tag("spoken-language") }; rule.onNode(hasTestTag("spoken-language")).let { it.performScrollTo(); it.performClick() }
        until { says("German (Germany)") && says("French (France)") }; assertTrue("a pack to fetch is said to be one", says("one download")); shot("languages"); rule.onAllNodes(hasText("German (Germany)")).onFirst().performClick()
        until { !says("French (France)") }; assertTrue(says("German (Germany)")); go("voice"); until { says("Klempner") }; assertEquals("de-DE", asked!!.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)); assertTrue("and can be translated", tag("translate-words"))
    }

    @Test fun aMeetingsToDosBecomeReminders() {
        reader { seg(it, words("We agreed to move the launch to March. Priya will send the revised budget by Friday. I will book the meeting room tomorrow. Sam needs to call the printer.")); end(it) }
        go("meetingnotes"); until(90_000) { tag("meeting-reminders") }; rule.onNode(hasTestTag("meeting-reminders")).performScrollTo(); shot("meeting-1-todos"); rule.onNode(hasTestTag("meeting-reminders")).performClick()
        until { says("They're in My stuff") }; shot("meeting-2-set"); val r = OwnReminders.load(ctx); assertTrue("${r.map { it.text }}", r.size in 2..4)
        for (x in r) { val d = java.time.Instant.ofEpochMilli(x.onceAtMs!!).atZone(java.time.ZoneId.systemDefault()); assertTrue("still to come: $d", x.onceAtMs!! > System.currentTimeMillis()); assertEquals(9, d.hour) }
        assertTrue(r.any { it.text.contains("budget") && java.time.Instant.ofEpochMilli(it.onceAtMs!!).atZone(java.time.ZoneId.systemDefault()).dayOfWeek == java.time.DayOfWeek.FRIDAY })
        assertTrue(tag("translate-words"))
    }
}

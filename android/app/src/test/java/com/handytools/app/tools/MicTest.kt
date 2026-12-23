package com.handytools.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The microphone is let go when the app is left, and speech never goes to a server (21 Dec). */
class MicTest {
    @Test fun leavingTheAppStopsEveryoneOnce() {
        var a = 0; var b = 0; var c = 0
        Mic.using("tuner") { a++ }; Mic.using("recorder") { b++; error("a recorder that fails to stop") }; Mic.using("dictation") { c++ }
        Mic.done("dictation")
        assertEquals(2, Mic.inUse)
        Mic.releaseAll()
        assertEquals(1, a); assertEquals(1, b); assertEquals("already finished by itself", 0, c); assertEquals(0, Mic.inUse)
        Mic.releaseAll(); assertEquals("nothing is stopped twice", 1, a)
    }

    /** Reads the app's own source: only PhoneSpeech may make a recogniser, and the ordinary (server-backed) one is never used. */
    @Test fun noToolUsesTheServerBackedRecogniser() {
        val main = File("src/main/java").takeIf { it.isDirectory } ?: File("app/src/main/java")
        assertTrue("the source is there to check", main.isDirectory)
        val bad = main.walkTopDown().filter { it.extension == "kt" && it.name != "Mic.kt" }
            .filter { f -> f.readText().let { "createSpeechRecognizer(" in it || "createOnDeviceSpeechRecognizer(" in it || "isRecognitionAvailable(" in it || "startActivityForResult(RecognizerIntent" in it } }
            .map { it.name }.toList()
        assertEquals("these must use PhoneSpeech", emptyList<String>(), bad)
    }

    /** Everything that opens the microphone signs in with Mic, except the two background listeners with their own notification, a sound already on file, and asking which languages the phone can do. */
    @Test fun everyMicrophoneUserSignsIn() {
        val main = File("src/main/java").takeIf { it.isDirectory } ?: File("app/src/main/java")
        val own = setOf("FindPhoneService.kt", "RestEngine.kt", "Mic.kt", "FileTranscriber.kt", "SpokenWords.kt")
        val bad = main.walkTopDown().filter { it.extension == "kt" && it.name !in own }.filter { f ->
            val s = f.readText()
            val opens = "AudioRecord(MediaRecorder" in s || Regex("""\bMediaRecorder\(""").containsMatchIn(s) && "fun newRecorder" !in s || "newRecorder(ctx" in s && "fun newRecorder" !in s || "PhoneSpeech.create(" in s
            opens && "Mic.using(" !in s
        }.map { it.name }.toList()
        assertEquals("these keep the microphone when the app is left", emptyList<String>(), bad)
        assertFalse(own.isEmpty())
    }
}

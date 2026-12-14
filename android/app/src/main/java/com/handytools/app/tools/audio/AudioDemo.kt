package com.handytools.app.tools.audio

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * CI screenshots of the audio tools with a recording loaded (debug builds only): a made-up voice memo — quiet start,
 * "syllables" with short and long pauses, a fan-like hiss, a quiet end — handed to the tool so its waveform, pauses and
 * options are on screen exactly as a person sees them after picking a file.
 */
object AudioDemo {
    fun sample(ctx: Context): Pair<Uri, String> {
        val f = File(ctx.cacheDir, "audio-in/demo-voice-memo.wav").apply { parentFile?.mkdirs() }
        if (!f.exists()) {
            val rate = 16_000
            val sink = AudioCore.WavSink(f, rate, 1)
            val rnd = java.util.Random(7)
            val parts = listOf(1.5 to false, 2.0 to true, 0.3 to false, 1.6 to true, 1.4 to false, 2.2 to true, 0.25 to false, 1.8 to true,
                1.1 to false, 2.4 to true, 0.3 to false, 1.5 to true, 1.6 to false, 2.0 to true, 2.0 to false)
            var t = 0
            for ((sec, voiced) in parts) {
                val n = (sec * rate).toInt()
                val x = FloatArray(n) { i ->
                    val hiss = (rnd.nextFloat() - 0.5f) * 0.006f
                    if (!voiced) hiss else {
                        val tt = (t + i).toDouble() / rate
                        val syll = sin(PI * ((i % 4000) / 4000.0)).toFloat()
                        val pitch = 140 + 20 * sin(2 * PI * 0.7 * tt)
                        val v = (0.6 * sin(2 * PI * pitch * tt) + 0.3 * sin(4 * PI * pitch * tt) + 0.15 * sin(6 * PI * pitch * tt)).toFloat()
                        0.05f * syll * v + hiss
                    }
                }
                sink.write(x, n); t += n
            }
            sink.finish()
        }
        return Uri.fromFile(f) to "Voice memo"
    }

    val tools = listOf("audioedit", "ringtone", "audioclean", "audiomix", "soundboard", "audiocompress", "audioconvert")

    /** The tool's page with the sample already picked. */
    @Composable
    fun Screen(tool: String) {
        val ctx = LocalContext.current
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { AudioInbox.give(tool, withContext(Dispatchers.IO) { sample(ctx) }); ready = true }
        if (!ready) return
        when (tool) {
            "audioedit" -> AudioEditScreen(); "ringtone" -> RingtoneScreen(); "audioclean" -> AudioCleanScreen()
            "audiomix" -> AudioMixScreen(); "soundboard" -> SoundboardScreen(); "audiocompress" -> AudioCompressScreen()
            "audioconvert" -> AudioConvertScreen()
        }
    }
}

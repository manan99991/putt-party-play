package com.handytools.app

import android.net.Uri
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.power.VideoJob
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Where pictures get lost when a video is made again: the library alone, with its own picture dropper, and films with and without reordered pictures. */
@RunWith(AndroidJUnit4::class)
class PaceProbeOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    @Test fun probe() { val fx = listOf<Pair<String, List<Effect>>>("smaller only" to listOf(Presentation.createForHeight(240)), "faster only" to listOf(SpeedChangeEffect(3f)), "its own dropper" to listOf(FrameDropEffect.createSimpleFrameDropEffect(30f, 15f)), "faster and its dropper" to listOf(SpeedChangeEffect(3f), FrameDropEffect.createSimpleFrameDropEffect(90f, 45f)), "faster and smaller" to listOf(SpeedChangeEffect(3f), Presentation.createForHeight(240)))
        for (n in listOf("pace-30-quiet.mp4", "located.mp4")) { val f = File(ctx.cacheDir, n); inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } }
            for ((name, e) in fx) { val out = File(ctx.cacheDir, "probe.mp4"); out.delete(); val t = System.currentTimeMillis()
                val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(f))).setEffects(Effects(emptyList(), e)).setRemoveAudio(true).build()
                val why = runBlocking { VideoJob.run(ctx, listOf(Uri.fromFile(f)), out, {}) { l -> VideoJob.builder(ctx).addListener(l).build().also { it.start(Composition.Builder(EditedMediaItemSequence(item)).build(), out.path) } } }
                android.util.Log.i("NEWWORK", "NEWWORK|probe|api ${android.os.Build.VERSION.SDK_INT} $n, $name: ${count(f)} to ${if (out.exists()) count(out) else -1} pictures in ${System.currentTimeMillis() - t} ms, $why") } } }
    private fun count(f: File): Int { val x = android.media.MediaExtractor(); x.setDataSource(f.path); for (i in 0 until x.trackCount) if (x.getTrackFormat(i).getString("mime")!!.startsWith("video/")) x.selectTrack(i); var k = 0; while (x.sampleTime >= 0) { k++; if (!x.advance()) break }; x.release(); return k }
}

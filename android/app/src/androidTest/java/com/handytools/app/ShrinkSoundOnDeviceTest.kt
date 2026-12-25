package com.handytools.app

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.autoruns.HeavyVideos
import com.handytools.app.tools.power.Pace
import com.handytools.app.tools.shrink.Keepsake
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Shrink Videos' sound (iPhone 2107b8222): copied as it is, else written again as AAC; the copy never goes without its sound. */
@RunWith(AndroidJUnit4::class)
class ShrinkSoundOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private fun film(): Uri { val f = File(ctx.cacheDir, "sound-src.mp4"); f.writeBytes(inst.context.assets.open("tools-a/located.mp4").use { it.readBytes() }); return Uri.fromFile(f) }
    private fun soundKind(f: File): String? { val x = MediaExtractor(); try { x.setDataSource(f.path); return (0 until x.trackCount).map { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty() }.firstOrNull { it.startsWith("audio/") } } finally { x.release() } }

    @Test fun theSoundWrittenAgainAsAacIsWholeAndAsLong() { val u = film(); assertTrue("the film has sound", Pace.look(ctx, u).sound)
        val asIs = runBlocking { HeavyVideos.encode(ctx, u, 900_000, "video/avc") }!!; val aac = runBlocking { HeavyVideos.encode(ctx, u, 900_000, "video/avc", aac = true) }!!
        for ((n, f) in listOf("as is" to asIs, "AAC" to aac)) { assertTrue("$n: has its sound", Pace.look(ctx, Uri.fromFile(f)).sound); assertTrue("$n: all of it, ${Keepsake.unlike}", runBlocking { Keepsake.matches(ctx, u, f) }) }
        assertEquals("written again as AAC", MediaFormat.MIMETYPE_AUDIO_AAC, soundKind(aac)) }

    @Test fun whenTheSoundCantBeCopiedTheShrinkerUsesAac() { val u = film(); val f = File(u.path!!)
        com.handytools.app.tools.shrink.ShrinkEngine.refuseAsIs = true
        try { var why: String? = null; var couldnt = false
            val m = runBlocking { com.handytools.app.tools.shrink.ShrinkEngine.video(ctx, com.handytools.app.tools.shrink.ShrinkEngine.Item(u, 12_000_000, "s.mp4", 0, 0, 0, 0, null, "video/mp4"), { couldnt = true }, { why = it }) { } }
            android.util.Log.i("NEWWORK", "NEWWORK|sound|made ${m != null} $why $couldnt ${com.handytools.app.tools.shrink.ShrinkEngine.soundAs}")
            // A copy may still be turned down for its looks or for saving too little (said nowhere, as on the iPhone); what is checked here is how its sound was written.
            assertEquals("the copy's sound written again as AAC", "AAC", com.handytools.app.tools.shrink.ShrinkEngine.soundAs)
            if (m != null) assertTrue("its sound", Pace.look(ctx, Uri.fromFile(m.file)).sound)
        } finally { com.handytools.app.tools.shrink.ShrinkEngine.refuseAsIs = false; f.delete() } }
}

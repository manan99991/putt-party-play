package com.handytools.app

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.audio.AudioCore
import com.handytools.app.tools.pdf.PdfCore
import com.handytools.app.tools.power.FileTranscriber
import com.handytools.app.tools.power.MomentFinder
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.random.Random

/**
 * 26 Dec (owner: "never a crash on any audio format or any other format"). Every file — good, cut short, empty, one byte,
 * random bytes, a header with nothing after it, and named as something it isn't (incl. amr, 3gp, opus, wma, aiff, caf,
 * flac) — goes through every engine door a file reaches: audio info and analysis, the transcriber's decoder, frames and
 * loudness, PDF pages and picture decoding. A door that throws (a crash for the screen calling it) or doesn't answer in
 * time fails the test. The twin of iOS CrashMatrixTests.
 */
@RunWith(AndroidJUnit4::class)
class CrashMatrixOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val dir by lazy { File(ctx.cacheDir, "crash-matrix").apply { deleteRecursively(); mkdirs() } }
    private val pool = Executors.newCachedThreadPool()

    private fun asset(name: String): ByteArray = inst.context.assets.open("files/$name").use { it.readBytes() }
    private fun file(name: String, bytes: ByteArray) = File(dir, name).apply { writeBytes(bytes) }

    private fun door(label: String, what: String, seconds: Long, work: () -> Unit) {
        val f = pool.submit<Throwable?> { try { work(); null } catch (t: Throwable) { t } }
        val err = try { f.get(seconds, TimeUnit.SECONDS) } catch (_: TimeoutException) { f.cancel(true); fail("$label: $what didn't answer in $seconds s"); null }
        if (err != null) fail("$label: $what threw ${err.javaClass.simpleName}: ${err.message}")
    }

    private fun everyDoor(f: File, label: String) {
        val uri = Uri.fromFile(f)
        door(label, "audio info", 20) { AudioCore.info(ctx, uri) }
        door(label, "audio analysis", 60) { val t = System.currentTimeMillis(); AudioCore.analyze(ctx, uri, cancelled = { System.currentTimeMillis() - t > 30_000 }) }
        door(label, "the transcriber's decoder", 60) { FileTranscriber.monoPcm(f)?.first?.delete() }
        door(label, "a frame", 20) { MomentFinder.frameAt(ctx, uri, 0.5, 256)?.recycle() }
        door(label, "loudness", 60) { MomentFinder.loudness(ctx, uri) }
        door(label, "PDF pages", 20) { PdfCore.pageCount(f) }
        door(label, "picture decode", 20) { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 4 })?.recycle() }
        door(label, "name and size", 10) { AudioCore.displayName(ctx, uri); AudioCore.sizeOf(ctx, uri); AudioCore.extension(ctx, uri) }
        android.util.Log.i("AUDIT", "crash-matrix $label: ok")
    }

    private val names = listOf("mp3", "m4a", "wav", "aiff", "aif", "caf", "flac", "amr", "3gp", "opus", "ogg", "wma", "aac", "mp4", "mov", "webm",
        "mkv", "avi", "jpg", "heic", "png", "gif", "pdf", "docx", "epub", "zip", "rar", "7z", "txt")
    private val good = listOf("sound.m4a", "sound.mp3", "clip.mov", "clip.mkv", "clip.avi", "clip.wmv", "dvd-ac3.vob", "img.jpg", "img.heic", "img.webp", "letter.pdf", "bundle.zip", "note.txt")

    @Test fun everyFileGoodCutShortAndMisnamed() {
        for (g in good) {
            val b = asset(g); val ext = g.substringAfterLast('.')
            everyDoor(file("good-$g", b), "good $g")
            everyDoor(file("cut-$g", b.copyOf(maxOf(1, b.size / 10))), "cut $g")
            for (n in names) if (n != ext) everyDoor(file("${g.substringBefore('.')}-$ext-as.$n", b), "$g named .$n")
        }
    }

    @Test fun emptyOneByteRandomAndHeaderOnly() {
        val junk = Random(7).nextBytes(4096)
        val heads = mapOf("wav" to "RIFF\u00ff\u00ff\u00ff\u007fWAVEfmt ".toByteArray(Charsets.ISO_8859_1), "flac" to "fLaC".toByteArray(),
            "amr" to "#!AMR\n".toByteArray(), "ogg" to "OggS".toByteArray(), "opus" to "OggS".toByteArray() + ByteArray(20),
            "mp4" to byteArrayOf(0, 0, 0, 0x20) + "ftypisom".toByteArray(), "3gp" to byteArrayOf(0, 0, 0, 0x18) + "ftyp3gp4".toByteArray(),
            "pdf" to "%PDF-1.7\n".toByteArray(), "zip" to byteArrayOf(0x50, 0x4B, 3, 4, -1, -1),
            "wma" to byteArrayOf(0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11),
            "caf" to "caff".toByteArray() + byteArrayOf(0, 1, 0, 0), "aiff" to "FORM\u007f\u00ff\u00ff\u00ffAIFF".toByteArray(Charsets.ISO_8859_1))
        for (n in names) {
            everyDoor(file("empty.$n", ByteArray(0)), "empty .$n")
            everyDoor(file("one.$n", byteArrayOf(0)), "one byte .$n")
            everyDoor(file("junk.$n", junk), "random .$n")
            heads[n]?.let { everyDoor(file("head.$n", it), "header only .$n") }
        }
    }
}

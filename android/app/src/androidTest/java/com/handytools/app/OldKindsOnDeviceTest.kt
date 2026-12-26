package com.handytools.app

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.handytools.app.tools.DamagedFile
import com.handytools.app.tools.power.FileArrivals
import com.handytools.app.tools.power.FileViewer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Bug hunt 26 Dec: readable files called "damaged" (avi, flv, aiff, wma, tiff, dng, a ZIP named .pdf), shown as raw data
 * (doc, xls, 7z, caf) or seen as the wrong kind (a sound-only MP4, a DVD .vob). Each is a real file made like the hunt's
 * (ffmpeg, LibreOffice, Pillow, tifffile), read here as the file page reads it, and opened with "Open with" on screen.
 */
@RunWith(AndroidJUnit4::class)
class OldKindsOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private val damaged = Regex("(?i)damaged|corrupt|can.t be (read|opened|played)|part of it is missing")

    private fun uri(name: String): Uri {
        val f = File(File(ctx.cacheDir, "oldkinds").also { it.mkdirs() }, name)
        inst.context.assets.open("oldkinds/$name").use { i -> f.outputStream().use { i.copyTo(it) } }
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
    }
    private fun fault(u: Uri) = com.handytools.app.tools.power.fault(ctx, u)
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|oldkinds|$s")

    @Test fun readableFilesAreNeverCalledDamaged() {
        val bad = ArrayList<String>()
        for ((name, family) in listOf("old.avi" to "video/", "flash.flv" to "video/", "mpeg2.vob" to "video/", "tone.aiff" to "audio/", "tone.wma" to "audio/",
                "tone.caf" to "audio/", "audio-only.mp4" to "audio/", "photo.tiff" to "image/", "photo-lzw.tiff" to "image/", "camera.dng" to "image/")) {
            val u = uri(name); val mime = FileArrivals.mimeOf(ctx, u); val why = fault(u); val m = FileViewer.probe(ctx, u)
            log("$name mime=$mime fault=${why ?: "-"} kind=${m.kind} label=${m.typeLabel}")
            if (!mime.startsWith(family)) bad += "$name seen as $mime, not $family"
            if (why != null && why !in DamagedFile.KINDS) bad += "$name called “$why”"
            if (m.kind == FileViewer.Kind.BINARY) bad += "$name shown as raw data"
            if (family == "audio/" && m.kind != FileViewer.Kind.AUDIO) bad += "$name not a recording on its page (${m.kind})"
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun tiffAndDngOpenAsPhotos() {
        for (name in listOf("photo.tiff", "photo-lzw.tiff", "camera.dng")) {
            val u = uri(name)
            val b = SafeBitmap.decode(ctx, u, 2560); assertNotNull("$name decodes", b)
            assertEquals(name, 64 to 48, b!!.width to b.height)
            assertEquals("$name: no fault", null, fault(u))
        }
    }

    /** AIFF, CAF and WMA become an M4A through the same FFmpeg reader as old video, about as long as the original (2 s). */
    @Test fun soundThePhoneCantPlayBecomesAnM4a() {
        val bad = ArrayList<String>()
        for (name in listOf("tone.aiff", "tone.caf", "tone.wma")) {
            val u = uri(name)
            if (!com.handytools.app.tools.power.LegacyVideo.soundToConvert(ctx, u)) { bad += "$name not seen as sound to convert"; continue }
            val src = File(ctx.cacheDir, "oldkinds/$name"); val out = File(ctx.cacheDir, "oldkinds/${name.substringBefore('.')}.m4a")
            val r = runCatching { com.handytools.app.tools.power.LegacyVideo.convert(src, out, {}, { false }) }
            val ms = com.handytools.app.tools.power.LegacyVideo.durationMs(out)
            log("$name -> m4a ${out.length()} bytes, $ms ms ${r.exceptionOrNull()?.message ?: ""}")
            if (r.isFailure || ms !in 1_500..2_600) bad += "$name: ${r.exceptionOrNull()?.message ?: "length $ms ms"}"
        }
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun oldWordAndExcelAreRead() {
        val doc = uri("letter.doc"); val xls = uri("costs.xls")
        assertEquals(FileViewer.Kind.DOC, FileViewer.probe(ctx, doc).kind); assertEquals(FileViewer.Kind.DOC, FileViewer.probe(ctx, xls).kind)
        val t = FileViewer.officeText(ctx, doc); log("doc=" + t.replace('\n', '/'))
        assertTrue(t, t.contains("Paint the fence: \$120"))
        assertEquals(listOf(listOf("Item", "Cost"), listOf("Paint", "120")), FileViewer.sheetRows(ctx, xls)?.take(2))
        val zu = uri("bundle.7z"); val z = FileViewer.probe(ctx, zu); assertEquals("7-Zip archive", z.typeLabel); assertEquals(FileViewer.Kind.ARCHIVE, z.kind)
        assertEquals(listOf("trip/note.txt", "trip/photo.bin"), FileViewer.zipEntries(ctx, zu).filter { !it.isDir }.map { it.name }.sorted())
        assertEquals("hello from seven zip", String(FileViewer.zipEntryBytes(ctx, zu, "trip/note.txt")!!).lines().first())
        val p = uri("really-zip.pdf"); assertEquals("application/zip", FileArrivals.mimeOf(ctx, p)); assertEquals(null, fault(p))
    }

    /** Each one opened as Files sends it: no "damaged" on the page, and a kind the phone can't play says so with the way on. */
    @Test fun theirPagesSayWhatTheyAre() {
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        val bad = ArrayList<String>()
        for ((name, type) in listOf("old.avi" to "video/x-msvideo", "flash.flv" to "video/x-flv", "tone.aiff" to "audio/x-aiff", "tone.wma" to "audio/x-ms-wma", "tone.caf" to "audio/x-caf",
                "photo.tiff" to "image/tiff", "camera.dng" to "image/x-adobe-dng", "letter.doc" to "application/msword", "costs.xls" to "application/vnd.ms-excel",
                "bundle.7z" to "application/x-7z-compressed", "really-zip.pdf" to "application/pdf", "audio-only.mp4" to "video/mp4", "mpeg2.vob" to "application/octet-stream")) {
            val u = uri(name)
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, type).setPackage(ctx.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            device.waitForIdle(8_000)
            device.wait(androidx.test.uiautomator.Until.hasObject(By.pkg(ctx.packageName).text(java.util.regex.Pattern.compile(".*\\Q${name}\\E.*"))), 12_000); Thread.sleep(1_000)
            val texts = device.findObjects(By.pkg(ctx.packageName)).flatMap { all(it) }.mapNotNull { runCatching { it.text ?: it.contentDescription }.getOrNull() }.filter { it.isNotBlank() }
            Shots.save("oldkinds-" + name.replace('.', '-'))
            log("$name page: " + texts.take(14).joinToString(" | ").take(400))
            texts.firstOrNull { damaged.containsMatchIn(it) }?.let { bad += "$name says “$it”" }
            texts.firstOrNull { Regex("""(?:\b[0-9A-Fa-f]{2}\s){6,}""").containsMatchIn(it) }?.let { bad += "$name shows bytes: $it" }
            if (texts.any { it in DamagedFile.KINDS } && texts.none { it.contains("Open with another app") }) bad += "$name: a kind it can't play with no way on"
            // Not Home between files: Android won't let a test start Tenzy again from behind the home screen.
            if (texts.none { name in it }) bad += "$name: its page didn't open"
        }
        assertEquals(emptyList<String>(), bad)
    }
    private fun all(o: androidx.test.uiautomator.UiObject2): List<androidx.test.uiautomator.UiObject2> = listOf(o) + runCatching { o.children.flatMap { all(it) } }.getOrDefault(emptyList())
}

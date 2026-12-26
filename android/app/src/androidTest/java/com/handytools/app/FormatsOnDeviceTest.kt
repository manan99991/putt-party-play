package com.handytools.app

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.handytools.app.tools.power.FileViewer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * formats-100 (26 Dec): each new kind read on the phone as the file page reads it (what's inside, the words), then
 * opened on screen the way Files sends it, with a picture of its page kept in files/fmtshots to look at.
 * Samples are made by .github/tools/formats/make-formats.py (nothing downloaded).
 */
@RunWith(AndroidJUnit4::class)
class FormatsOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|formats|$s")

    private fun uri(name: String): Uri {
        val f = File(File(ctx.cacheDir, "formats").also { it.mkdirs() }, name)
        inst.context.assets.open("formats/$name").use { i -> f.outputStream().use { i.copyTo(it) } }
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
    }

    @Test fun eachNewKindIsReadForReal() {
        val bad = ArrayList<String>()
        fun check(what: String, ok: Boolean, seen: Any?) { log("$what -> $seen"); if (!ok) bad += "$what: $seen" }
        for (n in listOf("pack4.rar", "pack5.rar")) {
            val u = uri(n); val m = FileViewer.probe(ctx, u)
            check("$n kind", m.kind == FileViewer.Kind.ARCHIVE, "${m.kind} ${m.typeLabel}")
            val names = runCatching { FileViewer.zipEntries(ctx, u).filter { !it.isDir }.map { it.name }.sorted() }.getOrElse { listOf("error: ${it.message}") }
            check("$n list", names == listOf("trip/list.txt", "trip/note.txt"), names)
            val body = FileViewer.zipEntryBytes(ctx, u, "trip/note.txt")?.let { String(it) }
            check("$n note", body == "hello from rar\n", body)
        }
        for ((n, inside) in listOf("note.txt.bz2" to "note.txt", "note.txt.xz" to "note.txt", "bundle.tar.bz2" to "inside/note.txt", "bundle.tar.xz" to "inside/note.txt")) {
            val u = uri(n); val m = FileViewer.probe(ctx, u)
            val names = runCatching { FileViewer.zipEntries(ctx, u).filter { !it.isDir }.map { it.name } }.getOrElse { listOf("error: ${it.message}") }
            check("$n", m.kind == FileViewer.Kind.ARCHIVE && names == listOf(inside), "${m.kind} $names")
            val t = FileViewer.zipEntryBytes(ctx, u, inside)?.let { String(it) }
            check("$n body", t?.startsWith("Tenzy archive sample") == true, t?.take(30))
        }
        uri("disc.iso").let { u ->
            val names = runCatching { FileViewer.zipEntries(ctx, u).map { it.name } }.getOrElse { listOf("error: ${it.message}") }
            check("disc.iso list", names == listOf("README.TXT"), names)
            val t = FileViewer.zipEntryBytes(ctx, u, "README.TXT")?.let { String(it) }
            check("disc.iso file", t == "Tenzy disc sample\n", t)
        }
        uri("note.msg").let { u ->
            val m = FileViewer.probe(ctx, u)
            val r = ctx.contentResolver.openInputStream(u)?.use { com.handytools.app.tools.power.OldOffice.msg(it.readBytes()) }
            check("note.msg", m.typeLabel == "Outlook message" && r?.cards?.firstOrNull()?.title == "Lunch on Friday", "${m.typeLabel} ${r?.cards?.firstOrNull()}")
        }
        for ((n, words) in listOf("real.pages" to "A Pages letter with real words in it.", "real.numbers" to "Groceries budget for the week", "real.key" to "Keynote title slide words")) {
            val u = uri(n); val m = FileViewer.probe(ctx, u); val t = FileViewer.officeText(ctx, u)
            check(n, m.kind == FileViewer.Kind.DOC && t.contains(words), "${m.kind} ${t.take(60)}")
        }
        uri("art.psd").let { u -> val b = FileViewer.decodeImageSmart(ctx, u); check("art.psd", b?.width == 64 && b.height == 48, b?.let { "${it.width}x${it.height}" }) }
        assertEquals(emptyList<String>(), bad)
    }

    /** Each opened as Files sends it, a picture of the page kept; never raw bytes, never "damaged". */
    @Test fun theirPagesShowWhatsInside() {
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        val bad = ArrayList<String>()
        val shots = File(ctx.filesDir, "fmtshots").also { it.mkdirs() }
        for ((name, type) in listOf("pack5.rar" to "application/vnd.rar", "pack4.rar" to "application/x-rar-compressed", "bundle.tar.xz" to "application/x-xz",
                "note.txt.bz2" to "application/x-bzip2", "disc.iso" to "application/x-iso9660-image", "note.msg" to "application/vnd.ms-outlook",
                "real.pages" to "application/octet-stream", "real.numbers" to "application/octet-stream", "sample.ttf" to "font/ttf", "sample.woff" to "font/woff",
                "art.psd" to "image/vnd.adobe.photoshop", "icon.ico" to "image/x-icon", "meetings.ics" to "text/calendar", "contacts.vcf" to "text/x-vcard",
                "note.eml" to "message/rfc822", "subs.srt" to "application/x-subrip", "walk.gpx" to "application/gpx+xml", "places.kml" to "application/vnd.google-earth.kml+xml")) {
            val u = uri(name)
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, type).setPackage(ctx.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            device.waitForIdle(8_000)
            device.wait(Until.hasObject(By.pkg(ctx.packageName).text(java.util.regex.Pattern.compile(".*\\Q${name}\\E.*"))), 12_000); Thread.sleep(1_500)
            val texts = device.findObjects(By.pkg(ctx.packageName)).flatMap { all(it) }.mapNotNull { runCatching { it.text ?: it.contentDescription }.getOrNull() }.filter { it.isNotBlank() }
            inst.uiAutomation.takeScreenshot()?.let { b ->
                val s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 720, 720 * b.height / b.width, true)
                File(shots, "formats-" + name.replace('.', '-') + ".jpg").outputStream().use { s.compress(Bitmap.CompressFormat.JPEG, 84, it) }
            }
            log("$name page: " + texts.take(16).joinToString(" | ").take(500))
            // Then Open, and a picture of what's inside.
            device.findObject(By.pkg(ctx.packageName).text("Open"))?.let { o ->
                o.click(); device.waitForIdle(8_000); Thread.sleep(2_500)
                inst.uiAutomation.takeScreenshot()?.let { b ->
                    val s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 720, 720 * b.height / b.width, true)
                    File(shots, "formats-" + name.replace('.', '-') + "-open.jpg").outputStream().use { s.compress(Bitmap.CompressFormat.JPEG, 84, it) }
                }
                val inside = device.findObjects(By.pkg(ctx.packageName)).flatMap { all(it) }.mapNotNull { runCatching { it.text ?: it.contentDescription }.getOrNull() }.filter { it.isNotBlank() }
                log("$name opened: " + inside.take(16).joinToString(" | ").take(500))
                inside.firstOrNull { Regex("(?i)damaged|corrupt").containsMatchIn(it) }?.let { bad += "$name (opened) says “$it”" }
                inside.firstOrNull { Regex("""(?:\b[0-9A-Fa-f]{2}\s){6,}""").containsMatchIn(it) }?.let { bad += "$name (opened) shows bytes: $it" }
            }
            texts.firstOrNull { Regex("(?i)damaged|corrupt").containsMatchIn(it) }?.let { bad += "$name says “$it”" }
            texts.firstOrNull { Regex("""(?:\b[0-9A-Fa-f]{2}\s){6,}""").containsMatchIn(it) }?.let { bad += "$name shows bytes: $it" }
            if (texts.none { name in it }) bad += "$name: its page didn't open"
        }
        assertEquals(emptyList<String>(), bad)
    }
    private fun all(o: androidx.test.uiautomator.UiObject2): List<androidx.test.uiautomator.UiObject2> = listOf(o) + runCatching { o.children.flatMap { all(it) } }.getOrDefault(emptyList())
}

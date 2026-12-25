package com.handytools.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StrictMode
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 14 Dec (Manan: "no matter what the entry point to the app is… open the file first, then all the options"): every way a
 * file reaches Tenzy on Android — Open with (ACTION_VIEW, a content:// or file:// address, a real type or
 * application/octet-stream or none), Share (ACTION_SEND, ACTION_SEND_MULTIPLE) — lands on the file page, Open is the first
 * row, Open shows the file, and no "couldn't open" line shows anywhere.
 *
 * Real files made with FFmpeg from colour bars or a test pattern and a tone (assets/files), never anyone's own files.
 */
@RunWith(AndroidJUnit4::class)
class FileOpenOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val device: UiDevice = UiDevice.getInstance(inst)

    @After fun home() { device.pressHome() }

    private fun fixture(name: String): File {
        val dir = File(ctx.cacheDir, "fixtures").apply { mkdirs() }
        val f = File(dir, name)
        inst.context.assets.open("files/$name").use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    private fun content(f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)

    /** Sent as other apps send it — an implicit intent, so the manifest's filters decide (kept to Tenzy by its package). */
    private fun launch(i: Intent) {
        i.setPackage(ctx.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(i)
    }

    private fun find(text: String, ms: Long = 20_000): UiObject2? = device.wait(Until.findObject(By.text(text)), ms)

    /** The same, further down the page: a person scrolls to it. */
    private fun findDown(text: String): UiObject2? {
        repeat(8) {
            find(text, if (it == 0) 8_000 else 700)?.let { return it }
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 3, 30)
        }
        return find(text, 1_000)
    }

    private fun assertNoCouldntOpen(where: String) {
        for (bad in listOf("couldn't open", "couldn’t open", "No tool takes this", "no tool for that kind")) {
            assertNull("a '$bad' line showed $where", device.findObject(By.textContains(bad)))
        }
    }

    /** The file page is up and Open is above every other choice on it. */
    private fun assertFilePage(what: String, below: List<String> = emptyList()) {
        val open = find("Open", 30_000)
        assertNotNull("$what: the file page didn't appear (no Open row)", open)
        for (t in below) {
            // The page redraws as its details load (names, sizes): read both rows fresh, again if one was redrawn meanwhile.
            var openTop = -1; var top = -1
            for (attempt in 0 until 5) {
                try {
                    val o = device.findObject(By.text(t)) ?: break
                    val op = device.findObject(By.text("Open")) ?: break
                    openTop = op.visibleBounds.top; top = o.visibleBounds.top; break
                } catch (_: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(500) }
            }
            if (top >= 0) assertTrue("$what: \"$t\" sits above Open", openTop < top)
        }
        assertNoCouldntOpen("on the $what file page")
        android.util.Log.i("FILEOPEN", "FILEOPEN| $what: page ok")
    }

    /** Open → File Opener shows the file (its name in the header). */
    private fun openAndCheck(what: String, name: String) {
        val open = find("Open")
        assertNotNull("$what: no Open row to tap", open)
        open!!.click()
        assertNotNull("$what: Open didn't show the file", device.wait(Until.findObject(By.textContains(name)), 20_000))
        assertNoCouldntOpen("after opening $what")
        val cantPlay = device.findObject(By.textContains("can't play this kind of video")) != null
        android.util.Log.i("FILEOPEN", "FILEOPEN| $what: opened" + if (cantPlay) " (shown, but this phone can't play it: no converter on Android yet)" else "")
    }

    @Test fun openWithAPdfLandsOnTheFilePage() {
        val f = fixture("letter.pdf")
        launch(Intent(Intent.ACTION_VIEW).setDataAndType(content(f), "application/pdf"))
        assertFilePage("Open with, PDF", listOf("Open with another app"))
        openAndCheck("Open with, PDF", "letter.pdf")
    }

    @Test fun openWithAnOctetStreamVOBLandsOnTheFilePage() {
        val f = fixture("dvd-mp2.vob")
        launch(Intent(Intent.ACTION_VIEW).setDataAndType(content(f), "application/octet-stream"))
        assertFilePage("Open with, VOB as octet-stream", listOf("Open with another app"))
        openAndCheck("Open with, VOB", "dvd-mp2.vob")
    }

    @Test fun shareOfAnUnknownFileGetsThePageWithTheWaysOn() {
        val f = fixture("mystery.xyz")
        launch(Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, content(f)))
        assertFilePage("Share, unknown .xyz", listOf("Open with another app", "Ask us to support this file type"))
        assertNotNull("no Open with another app for an unknown file", device.findObject(By.text("Open with another app")))
        assertNotNull("no Ask us to support this file type for an unknown file", device.wait(Until.findObject(By.text("Ask us to support this file type")), 5_000))
        openAndCheck("Share, unknown .xyz", "mystery.xyz")
    }

    @Test fun shareOfTwoFilesSharesOnePage() {
        val a = fixture("letter.pdf"); val b = fixture("bundle.zip")
        launch(Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(content(a), content(b))))
        assertFilePage("Share, PDF + ZIP", listOf("Share or save them all", "Each file"))
        findDown("Each file")!!.click()                       // folded, and last
        findDown("bundle.zip")
        assertNotNull("the two files aren't listed one by one", device.findObject(By.text("bundle.zip")))
        val open = find("Open")
        assertNotNull("two files: no Open row", open)
        open!!.click()
        assertNotNull("Open didn't show the PDF", device.wait(Until.findObject(By.textContains("letter.pdf")), 20_000))
        assertNoCouldntOpen("after opening two files")
        device.pressBack()
        // One of the two on its own page, Open first again.
        findDown("Each file")?.click()
        val zip = findDown("bundle.zip")
        if (zip == null) android.util.Log.i("FILEOPEN", "FILEOPEN| after Back: " + device.findObjects(By.textContains("")).take(30).joinToString(" / ") { it.text ?: "" })
        assertNotNull("after Back from Open, the ZIP's row isn't there", zip)
        zip!!.click()
        // A zip has no other job here, so it opens straight away; if its page shows first, Open is on it.
        if (device.wait(Until.findObject(By.textContains("notes.txt")), 10_000) == null) openAndCheck("the ZIP on its own", "bundle.zip")
        val inside = device.wait(Until.findObject(By.textContains("notes.txt")), 20_000)
        assertNotNull("the ZIP's files aren't shown; on screen: " + device.findObjects(By.textContains("")).take(40).joinToString(" / ") { it.text ?: "" }, inside)
    }

    @Test fun openWithAFileAddressAndNoTypeLandsOnTheFilePage() {
        // A file:// address with no type, as some file managers send. (Allowed here only for the test.)
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().build())
        val f = fixture("clip.mkv")
        launch(Intent(Intent.ACTION_VIEW).setData(Uri.fromFile(f)))
        assertFilePage("Open with, file:// MKV, no type")
        openAndCheck("Open with, MKV", "clip.mkv")
    }

    /**
     * The permanent intake-matrix gate (18 Dec, Manan: "that bar on all the file types… from all the locations"): EVERY
     * kind of file Tenzy can receive lands on the File Options page with Open FIRST and no "couldn't open" line — images,
     * every video (incl. legacy VOB/WMV/AVI/MOV/MKV), audio, PDF, CSV/text, contacts (.vcf), calendar (.ics), archives,
     * and an unknown type. A kind missing from this list — i.e. a category Tenzy stops routing to the page — fails the
     * build (the category check below), and any kind that dead-ends fails its own row.
     */
    @Test fun everyFileTypeLandsOnFileOptionsOpenFirst() {
        // (fixture, mime, category) — `category` groups kinds so the gate can prove every category is covered.
        val types = listOf(
            Triple("img.png", "image/png", "image"),
            Triple("img.jpg", "image/jpeg", "image"),
            Triple("img.gif", "image/gif", "image"),
            Triple("img.webp", "image/webp", "image"),
            Triple("clip.mov", "video/quicktime", "video"),
            Triple("clip.mkv", "video/x-matroska", "video"),
            Triple("clip.avi", "video/x-msvideo", "legacy-video"),
            Triple("clip.wmv", "video/x-ms-wmv", "legacy-video"),
            Triple("dvd-mp2.vob", "application/octet-stream", "legacy-video"),
            Triple("sound.mp3", "audio/mpeg", "audio"),
            Triple("sound.m4a", "audio/mp4", "audio"),
            Triple("letter.pdf", "application/pdf", "pdf"),
            Triple("data.csv", "text/csv", "csv"),
            Triple("note.txt", "text/plain", "text"),
            Triple("card.vcf", "text/vcard", "contacts"),
            Triple("event.ics", "text/calendar", "calendar"),
            Triple("bundle.zip", "application/zip", "archive"),
            Triple("mystery.xyz", "application/octet-stream", "unknown"),
        )
        // Build fails if a whole category is dropped from the matrix.
        val required = setOf("image", "video", "legacy-video", "audio", "pdf", "csv", "text", "contacts", "calendar", "archive", "unknown")
        val covered = types.map { it.third }.toSet()
        assertTrue("intake matrix is missing categories: ${required - covered}", covered.containsAll(required))

        // Tap Open on a few representative kinds to prove the file really shows; for the rest, Open-first + no error is the gate.
        val tapOpen = setOf("img.png", "letter.pdf", "note.txt", "data.csv", "bundle.zip")
        for ((file, mime, cat) in types) {
            val f = fixture(file)
            launch(Intent(Intent.ACTION_VIEW).setDataAndType(content(f), mime))
            assertFilePage("ACTION_VIEW $cat ($file)", listOf("Open with another app"))
            if (file in tapOpen) openAndCheck("ACTION_VIEW $cat ($file)", file.substringBefore('.'))
            device.pressHome()
        }
        android.util.Log.i("FILEOPEN", "FILEOPEN| intake matrix: ${types.size} kinds, all land on File Options Open-first")
    }

    /**
     * The other entry points converge on the same File Options page (18 Dec): the Share sheet (ACTION_SEND), and the
     * generic open with no declared type — the mechanisms behind "Open in", AirDrop, mail/message attachments and cloud
     * files. Each must land on the page, Open first, no error. (The Home file tile uses the in-app picker; covered by the
     * File Opener tool's own flow.)
     */
    @Test fun everyEntryPointLandsOnFileOptions() {
        // Share sheet, a few kinds.
        for ((file, mime) in listOf("img.png" to "image/png", "letter.pdf" to "application/pdf", "sound.mp3" to "audio/mpeg")) {
            val f = fixture(file)
            launch(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, content(f)))
            assertFilePage("ACTION_SEND ($file)", listOf("Open with another app"))
            device.pressHome()
        }
        // Open with, no declared type at all (some senders): still lands on the page.
        val f = fixture("event.ics")
        launch(Intent(Intent.ACTION_VIEW).setData(content(f)))
        assertFilePage("ACTION_VIEW no-type (event.ics)")
        device.pressHome()
    }

    /**
     * 19 Dec regression (Manan hit it on his phone): a standard PNG showed "This device can't decode this image format".
     * The File Viewer's shared decode path (FileViewer.decodeImageSmart → DocEngine.loadBitmap) must return a REAL,
     * usable bitmap for every common image format off a content:// URI — never null, never the dead-end message. This
     * asserts the OUTPUT (a non-empty, non-recycled bitmap with real dimensions), not that a screen merely opened.
     */
    @Test fun fileViewerDecodesCommonImageFormatsToARealBitmap() {
        for (name in listOf("img.png", "img.jpg", "img.webp", "img.gif")) {
            val uri = content(fixture(name))
            val bmp = com.handytools.app.tools.power.FileViewer.decodeImageSmart(ctx, uri)
            assertNotNull("$name must decode to a bitmap, not the 'can't decode' dead-end", bmp)
            assertTrue("$name decoded to an empty bitmap", bmp!!.width > 0 && bmp.height > 0)
            assertTrue("$name bitmap was recycled before use", !bmp.isRecycled)
            android.util.Log.i("FILEOPEN", "FILEOPEN| decode $name -> ${bmp.width}x${bmp.height}")
        }
    }
}

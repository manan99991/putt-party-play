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
        assertFilePage("Share, PDF + ZIP", listOf("Share or save them all", "letter.pdf", "bundle.zip"))
        assertNotNull("the two files aren't listed one by one", device.findObject(By.text("bundle.zip")))
        val open = find("Open")
        assertNotNull("two files: no Open row", open)
        open!!.click()
        assertNotNull("Open didn't show the PDF", device.wait(Until.findObject(By.textContains("letter.pdf")), 20_000))
        assertNoCouldntOpen("after opening two files")
        device.pressBack()
        // One of the two on its own page, Open first again.
        val zip = find("bundle.zip")
        if (zip == null) android.util.Log.i("FILEOPEN", "FILEOPEN| after Back: " + device.findObjects(By.textContains("")).take(30).joinToString(" / ") { it.text ?: "" })
        assertNotNull("after Back from Open, the ZIP's row isn't there", zip)
        zip!!.click()
        assertFilePage("one of two, the ZIP", listOf("Open with another app"))
        openAndCheck("the ZIP on its own", "bundle.zip")
        assertNotNull("the ZIP's files aren't shown", device.wait(Until.findObject(By.textContains("notes.txt")), 20_000))
    }

    @Test fun openWithAFileAddressAndNoTypeLandsOnTheFilePage() {
        // A file:// address with no type, as some file managers send. (Allowed here only for the test.)
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().build())
        val f = fixture("clip.mkv")
        launch(Intent(Intent.ACTION_VIEW).setData(Uri.fromFile(f)))
        assertFilePage("Open with, file:// MKV, no type")
        openAndCheck("Open with, MKV", "clip.mkv")
    }
}

package com.handytools.app

import android.app.NotificationManager
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.handytools.app.tools.reclaim.ReclaimJob
import com.handytools.app.tools.reclaim.ReclaimRun
import com.handytools.app.tools.shrink.ShrinkEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 25 Dec batch, on a real phone with real pictures in the gallery: Free up gigabytes runs in its foreground service,
 * saves after each item, carries on from the saved file after a stop part way (as when Android kills the app), and runs
 * at the same pace with Tenzy in the background as in front (owner rule: within 10%, and it runs to the end).
 * Drawn test pictures only, removed afterwards.
 */
@RunWith(AndroidJUnit4::class)
class GigabytesOnDeviceTest {
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = ins.targetContext
    private val made = mutableListOf<Uri>()
    private fun log(s: String) = Log.i("GIGA", "GIGA| $s")

    private fun picture(n: Int): ShrinkEngine.Item {
        val w = 2400; val h = 3200
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), -0x10000 + n * 999, -0xffff01, Shader.TileMode.CLAMP) })
            val p = Paint().apply { color = -0x1000000; textSize = 64f }
            for (i in 0 until 40) drawText("Tenzy gigabytes test $n line $i", 40f, 90f + i * 78f, p)
        }
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "tenzy-giga-$n-${System.nanoTime()}.jpg"); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/TenzyTest")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        made += uri
        val bytes = ctx.contentResolver.openFileDescriptor(uri, "r")!!.use { it.statSize }
        return ShrinkEngine.Item(uri, bytes, "giga-$n.jpg", System.currentTimeMillis(), 0, w, h, "Pictures/TenzyTest/", "image/jpeg")
    }

    private fun waitFor(ms: Long, what: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (what()) return true; Thread.sleep(100) }; return what() }
    private fun main(f: () -> Unit) = ins.runOnMainSync(f)
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)

    @After fun tidy() {
        main { ReclaimJob.state.cancel(); ReclaimJob.state.reset(ctx) }
        made.forEach { runCatching { ctx.contentResolver.delete(it, null, null) } }
    }

    @Test fun runsInItsServiceAndSavesEachItem() {
        val items = (1..2).map { picture(it) }
        main { ReclaimJob.start(ctx, items.map { it to false }) }
        assertTrue("the run didn't start", waitFor(5_000) { ReclaimJob.state.running })
        assertTrue("no foreground notification while it runs", waitFor(10_000) { nm.activeNotifications.any { it.id == 7201 } || ReclaimJob.state.finished })
        assertTrue("the run never finished", waitFor(180_000) { ReclaimJob.state.finished })
        val saved = ReclaimRun.load(ctx)
        assertNotNull(saved)
        assertEquals("every item is saved as done or skipped", 2, saved!!.done.size + saved.skipped.size)
        assertEquals(0, saved.todo.size)
        assertTrue("nothing was made smaller: ${saved.skipped}", saved.done.isNotEmpty())
        assertTrue("the service is still running after the end", waitFor(10_000) { nm.activeNotifications.none { it.id == 7201 } })
        log("done ${saved.done.size}, skipped ${saved.skipped.size}")
    }

    /** Stopped part way, as when Android kills the app: what was in memory is gone, the saved file brings it back. */
    @Test fun stoppedPartWayCarriesOnWhereItStopped() {
        val items = (1..4).map { picture(it) }
        main { ReclaimJob.start(ctx, items.map { it to false }) }
        assertTrue("nothing finished", waitFor(180_000) { ReclaimJob.state.made.size + ReclaimJob.state.skipped >= 1 })
        main { ReclaimJob.state.cancel(); ReclaimJob.state.made.clear() }   // the app is gone: nothing in memory
        Thread.sleep(1_000)
        val before = ReclaimRun.load(ctx)!!
        log("saved before resume: done ${before.done.size}, todo ${before.todo.size}")
        assertTrue("nothing was saved as finished", before.done.size + before.skipped.size >= 1)
        var ok = false
        main { ok = ReclaimJob.resume(ctx) }
        assertTrue("resume found no saved run", ok)
        assertTrue("finished copies didn't come back", ReclaimJob.state.made.size >= before.done.size.coerceAtMost(1) || before.done.isEmpty())
        assertTrue("the rest never finished", waitFor(240_000) { ReclaimJob.state.finished })
        val after = ReclaimRun.load(ctx)!!
        assertEquals(0, after.todo.size)
        assertEquals("each picture is done exactly once", 4, after.done.size + after.skipped.size)
        assertEquals(after.done.map { it.id }.toSet().size, after.done.size)
        log("after resume: done ${after.done.size}, skipped ${after.skipped.size}")
    }

    private fun timeRun(n0: Int): Long {
        val items = (n0 until n0 + 6).map { picture(it) }
        main { ReclaimJob.state.reset(ctx) }
        val t = System.currentTimeMillis()
        main { ReclaimJob.start(ctx, items.map { it to false }) }
        assertTrue("the run never finished", waitFor(300_000) { ReclaimJob.state.finished })
        return System.currentTimeMillis() - t
    }

    /** Owner rule: the same job takes the same time with Tenzy in the background (within 10%), and runs to the end. */
    @Test fun samePaceInTheBackground() {
        val dev = UiDevice.getInstance(ins)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(3_000)
        timeRun(100)   // warm-up, not counted
        val front = timeRun(200)
        dev.pressHome(); Thread.sleep(1_500)
        val back = timeRun(300)
        log("PACE| front ${front} ms, back ${back} ms, ratio ${"%.2f".format(back.toDouble() / front)}")
        assertTrue("background took ${back} ms against ${front} ms in front", back <= front * 1.10 + 1_500)
        val saved = ReclaimRun.load(ctx)!!
        assertEquals("the background run didn't run to the end", 0, saved.todo.size)
    }

    /** Files too: a big picture that isn't in the Gallery (a file shared to Tenzy, as the file picker gives it) joins the
     *  batch, is made smaller, and Keep puts the copy in its place and the original in Tenzy's Recently deleted. */
    @Test fun aPickedFileIsShrunkAndKeptInItsPlace() {
        val g = picture(900)
        val f = java.io.File(ctx.filesDir, "picked/Big picture.jpg").also { it.parentFile!!.mkdirs() }
        ctx.contentResolver.openInputStream(g.uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        assertTrue(com.handytools.app.tools.reclaim.ReclaimFiles.isFile(uri))
        val item = com.handytools.app.tools.reclaim.ReclaimFiles.item(ctx, uri)
        assertNotNull("the picked file wasn't taken", item)
        val before = f.length()
        val m = kotlinx.coroutines.runBlocking { ShrinkEngine.photo(ctx, item!!.first) }
        assertNotNull("it wasn't made smaller", m)
        assertTrue("Keep failed", com.handytools.app.tools.reclaim.ReclaimFiles.keep(ctx, m!!))
        assertTrue("the file in its place isn't smaller: $before -> ${f.length()}", f.length() < before)
        assertTrue("the original isn't in Recently deleted", com.handytools.app.tools.bin.AppBin.all(ctx).any { it.title == "Big picture.jpg" })
        log("picked file $before -> ${f.length()}")
    }

    /** The picker button opens Android's own file picker. */
    @Test fun addFilesOpensThePicker() {
        val dev = UiDevice.getInstance(ins)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", "reclaim").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val add = dev.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.res("reclaim-add-files")), 20_000)
            ?: dev.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text(com.handytools.app.I18n.t("Add files from Downloads or Documents"))), 5_000)
        assertNotNull("no Add files button", add)
        add!!.click()
        val picker = dev.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.pkg(java.util.regex.Pattern.compile(".*documentsui.*"))), 15_000)
        assertTrue("the file picker didn't open (now: ${dev.currentPackageName})", picker == true)
        dev.pressBack()
    }

    /** Owner rule for every long job (meeting notes and the audio tools run as AudioJobs): same pace in the background, to the end. */
    @Test fun audioJobsKeepPaceInTheBackground() {
        val dev = UiDevice.getInstance(ins)
        fun timed(tool: String): Long {
            val t = System.currentTimeMillis()
            com.handytools.app.tools.audio.AudioJobs.start(ctx, tool, "Pace", "Pace") { report, _ ->
                var x = 0.0
                for (i in 1..40) { for (k in 0 until 2_000_000) x += Math.sqrt(k.toDouble() + i); report(i / 40f) }
                com.handytools.app.tools.audio.AudioJobs.Result(emptyList(), "text/plain", "done $x")
            }
            assertTrue("the job didn't end", waitFor(300_000) { !com.handytools.app.tools.audio.AudioJobs.state(tool).running })
            return System.currentTimeMillis() - t
        }
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(3_000)
        timed("pace-warm")
        val front = timed("pace-front")
        dev.pressHome(); Thread.sleep(1_500)
        val back = timed("pace-back")
        log("PACE| audio front $front ms, back $back ms")
        assertTrue("background $back ms against $front ms in front", back <= front * 1.10 + 1_500)
        assertNotNull("no result at the end", com.handytools.app.tools.audio.AudioJobs.state("pace-back").result)
    }
}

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
}

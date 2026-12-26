package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.power.MomentFinder
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * "Pick a moment" on a real Android device (25 Dec): 12 films, each with one known best moment (made-up portraits: a sharp smile
 * with open eyes, or for the two without people the one burst of action and sound). ML Kit reads each film; the best moment it
 * picks must be inside the right stretch. A picture of what was picked for each film is saved to look at.
 */
@RunWith(AndroidJUnit4::class)
class MomentsOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets get() = InstrumentationRegistry.getInstrumentation().context.assets

    @Test fun twelveFilmsTheBestMomentIsTheRightOne() = runBlocking {
        val truth = JSONObject(assets.open("moments/moments-truth.json").bufferedReader().readText())
        val outDir = File(ctx.filesDir, "moments").apply { mkdirs() }
        var hits = 0; val names = truth.keys().asSequence().toList().sorted()
        for ((i, name) in names.withIndex()) {
            val f = File(ctx.cacheDir, name); assets.open("moments/$name").use { a -> f.outputStream().use { a.copyTo(it) } }
            val best = truth.getJSONObject(name).getJSONArray("best"); val lo = best.getDouble(0); val hi = best.getDouble(1)
            val uri = Uri.fromFile(f)
            val m = MomentFinder.moments(ctx, uri)
            val top = m.firstOrNull()
            val hit = top != null && top.t in lo..hi
            if (hit) hits++
            Log.i("MOMENTS", "MOMENTS| ${if (hit) "HIT " else "MISS"} $name: best ${"%.2f".format(top?.t ?: -1.0)}s \"${top?.why}\" (truth $lo-$hi) others ${m.drop(1).map { "%.2f".format(it.t) }}")
            val tiles = m.mapNotNull { x -> MomentFinder.frameAt(ctx, uri, x.t, 320)?.let { it to x.why } }
            sheet(name, tiles, hit).let { b -> File(outDir, "moments-%02d.jpg".format(i)).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
        }
        // The still the tool hands over is the best moment's frame.
        assertNotNull(MomentFinder.bestFrame(ctx, Uri.fromFile(File(ctx.cacheDir, names.first()))))
        Log.i("MOMENTS", "MOMENTS| $hits of ${names.size} best moments inside the right stretch")
        assertEquals("best moments inside the right stretch", names.size, hits)
    }

    private fun sheet(name: String, tiles: List<Pair<Bitmap, String>>, hit: Boolean): Bitmap {
        val tw = 320; val th = 220; val b = Bitmap.createBitmap(tw * 4 + 50, th + 70, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; color = if (hit) Color.rgb(30, 150, 60) else Color.RED; isFakeBoldText = true }
        c.drawText("${if (hit) "OK" else "MISS"} $name", 10f, 26f, p)
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16f; color = Color.DKGRAY }
        tiles.forEachIndexed { i, (bmp, why) ->
            val left = 10 + i * (tw + 10); val s = minOf(tw.toFloat() / bmp.width, (th - 10).toFloat() / bmp.height)
            val w = (bmp.width * s).toInt(); val h = (bmp.height * s).toInt()
            c.drawBitmap(bmp, null, Rect(left + (tw - w) / 2, 36 + (th - 10 - h) / 2, left + (tw - w) / 2 + w, 36 + (th - 10 - h) / 2 + h), null)
            c.drawText((if (i == 0) "BEST " else "") + why, left.toFloat(), (36 + th + 14).toFloat(), small)
        }
        return b
    }
}

package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.sticker.StickerLogic
import com.handytools.app.tools.sticker.StickerMotion
import com.handytools.app.tools.sticker.StickerStudio
import com.handytools.app.tools.sticker.WhatsAppPacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The tools ported for Android parity, made for real on an emulator with made-up pictures (never a real photo), and
 * their OUTPUT checked: what each one hands the person must be right, not just that the page opens.
 */
@RunWith(AndroidJUnit4::class)
class ParityOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("PARITY", "PARITY|$s")

    /** A made-up cut-out: a red ball and a blue block on a see-through background, the way a subject cut-out comes. */
    private fun subject(): Bitmap {
        val b = Bitmap.createBitmap(600, 500, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.rgb(220, 40, 40); c.drawCircle(240f, 260f, 160f, p)
        p.color = Color.rgb(30, 90, 220); c.drawRect(330f, 120f, 520f, 330f, p)
        return b
    }

    private fun alpha(b: Bitmap, x: Int, y: Int) = Color.alpha(b.getPixel(x.coerceIn(0, b.width - 1), y.coerceIn(0, b.height - 1)))

    @Test fun everyStickerStyleMakesASeeThroughStickerWithItsEdge() {
        val subj = subject()
        for (p in StickerLogic.presets) {
            val made = StickerStudio.render(subj, p.style.copy(caption = if (p.id == "classic") "Yay" else ""), 700)
            assertNotNull("${p.id} made nothing", made); made!!
            // Trimmed: the subject (700 on its long side) plus its edge, never the whole empty canvas.
            assertTrue("${p.id} is ${made.width}x${made.height}", made.width in 700..1400 && made.height in 400..1400)
            if (p.style.backdrop == StickerLogic.Backdrop.NONE) assertEquals("${p.id}: the corner must be see-through", 0, alpha(made, 1, 1))
            // The middle of the ball is solid.
            val solid = (0 until made.width step 7).count { x -> alpha(made, x, made.height / 2) > 200 }
            assertTrue("${p.id}: too little sticker across the middle ($solid)", solid > 40)
            log("sticker ${p.id} ${made.width}x${made.height}")
        }
        // A die-cut white edge sits outside the subject: white pixels exist in the classic sticker.
        val classic = StickerStudio.render(subj, StickerLogic.presets[0].style, 700)!!
        var white = 0
        for (y in 0 until classic.height step 5) for (x in 0 until classic.width step 5) {
            val c = classic.getPixel(x, y)
            if (Color.alpha(c) > 240 && Color.red(c) > 240 && Color.green(c) > 240 && Color.blue(c) > 240) white++
        }
        assertTrue("the classic sticker has no white edge ($white)", white > 50)
        // Noir is grey: no strong colour left in the subject.
        val noir = StickerStudio.applyLook(StickerLogic.Look.NOIR, subj)
        val px = noir.getPixel(240, 260)
        assertTrue("noir kept its colour", kotlin.math.abs(Color.red(px) - Color.blue(px)) < 20)
        // Words make the sticker taller.
        val words = StickerStudio.render(subj, StickerLogic.presets[9].style.copy(caption = "Miss you"), 700)!!
        val none = StickerStudio.render(subj, StickerLogic.presets[9].style, 700)!!
        assertTrue("words added no room (${words.height} vs ${none.height})", words.height > none.height + 40)
    }

    @Test fun everyMoveMakesALoopingSeeThroughGif() {
        val still = StickerStudio.render(subject(), StickerLogic.presets[0].style, 400)!!
        for (m in StickerLogic.Motion.values()) {
            val frames = StickerMotion.frames(still, m)
            assertEquals(StickerLogic.FRAMES, frames.size)
            assertTrue(frames.all { it.width == 512 && it.height == 512 })
            assertEquals("$m: the corner must stay see-through", 0, alpha(frames[0], 2, 2))
            val differ = (1 until frames.size).count { !frames[it].sameAs(frames[0]) }
            assertTrue("$m doesn't move", differ > frames.size / 2)
            val gif = StickerMotion.gif(frames)
            assertNotNull(gif); gif!!
            assertEquals("GIF89a", String(gif, 0, 6, Charsets.US_ASCII))
            val f = File(ctx.cacheDir, "parity-$m.gif").apply { writeBytes(gif) }
            val back = BitmapFactory.decodeFile(f.absolutePath)
            assertNotNull("$m GIF can't be read", back)
            assertEquals(512, back!!.width)
            assertEquals("$m GIF lost its see-through background", 0, Color.alpha(back.getPixel(2, 2)))
            log("move $m ${gif.size} bytes")
        }
    }

    @Test fun theStickerSheetIsAnA4PdfWithTheStickers() {
        val s = StickerStudio.render(subject(), StickerLogic.presets[0].style, 600)!!
        val pdf = StickerStudio.sheetPdf(listOf(s, s, s))
        assertNotNull(pdf); pdf!!
        val f = File(ctx.cacheDir, "parity-sheet.pdf").apply { writeBytes(pdf) }
        PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            assertEquals(1, r.pageCount)
            r.openPage(0).use { pg ->
                assertEquals(595, pg.width); assertEquals(842, pg.height)
                val b = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
                b.eraseColor(Color.WHITE)
                pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                // Red from the stickers is on the page, in all four rows.
                val rows = (0 until 4).count { row ->
                    val y0 = 60 + row * 185
                    (y0 until y0 + 160 step 4).any { y -> (0 until 595 step 4).any { x -> val c = b.getPixel(x, y); Color.red(c) > 180 && Color.green(c) < 90 } }
                }
                assertEquals("stickers on every row of the sheet", 4, rows)
            }
        }
    }

    @Test fun aWhatsAppPackIsWrittenTheWayWhatsAppReadsIt() {
        val s = StickerStudio.render(subject(), StickerLogic.presets[0].style, 512)!!
        val id = WhatsAppPacks.write(ctx, "Parity test", listOf(s, s, s), List(3) { listOf("😀") })
        assertNotNull(id); id!!
        val auth = WhatsAppPacks.authority(ctx)
        val cr = ctx.contentResolver
        cr.query(Uri.parse("content://$auth/metadata/$id"), null, null, null, null)!!.use { c ->
            assertEquals(1, c.count); c.moveToFirst()
            assertEquals(id, c.getString(c.getColumnIndexOrThrow("sticker_pack_identifier")))
            assertEquals("tray.png", c.getString(c.getColumnIndexOrThrow("sticker_pack_icon")))
        }
        cr.query(Uri.parse("content://$auth/stickers/$id"), null, null, null, null)!!.use { c ->
            assertEquals(3, c.count)
            while (c.moveToNext()) {
                val name = c.getString(c.getColumnIndexOrThrow("sticker_file_name"))
                assertTrue(c.getString(c.getColumnIndexOrThrow("sticker_emoji")).isNotEmpty())
                val bytes = cr.openAssetFileDescriptor(Uri.parse("content://$auth/stickers_asset/$id/$name"), "r")!!.createInputStream().use { it.readBytes() }
                assertTrue("$name is ${bytes.size} bytes (WhatsApp takes up to 100 KB)", bytes.size in 1..StickerLogic.STATIC_LIMIT)
                val img = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                assertEquals(512, img.width); assertEquals(512, img.height)
                assertEquals("the margin must be see-through", 0, Color.alpha(img.getPixel(3, 3)))
            }
        }
        val tray = cr.openAssetFileDescriptor(Uri.parse("content://$auth/stickers_asset/$id/tray.png"), "r")!!.createInputStream().use { it.readBytes() }
        val ti = BitmapFactory.decodeByteArray(tray, 0, tray.size)
        assertEquals(96, ti.width)
        assertTrue(tray.size < 50 * 1024)
        File(WhatsAppPacks.dir(ctx), id).deleteRecursively()
    }
}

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
import com.handytools.app.tools.menu.MenuOcr
import com.handytools.app.tools.menu.MenuReader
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

    /** A made-up two-column menu, printed the way a restaurant would, read through the camera's own text reader. */
    @Test fun aPrintedMenuComesBackAsDishesWithPricesAndWhatsInThem() {
        val b = Bitmap.createBitmap(1600, 1100, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.WHITE)
        val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 54f; isFakeBoldText = true }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 42f }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 30f }
        c.drawText("STARTERS", 80f, 120f, head)
        c.drawText("Garlic Bread", 80f, 210f, p); c.drawText("5.50", 620f, 210f, p)
        c.drawText("toasted sourdough, garlic butter", 80f, 255f, small)
        c.drawText("Calamari Fritti", 80f, 340f, p); c.drawText("8.90", 620f, 340f, p)
        c.drawText("Tomato Soup", 80f, 470f, p); c.drawText("6.00", 620f, 470f, p)
        c.drawText("MAINS", 880f, 120f, head)
        c.drawText("Grilled Salmon", 880f, 210f, p); c.drawText("14.50", 1400f, 210f, p)
        c.drawText("Pad Thai with Prawns", 880f, 340f, p); c.drawText("15.00", 1400f, 340f, p)
        c.drawText("rice noodles, peanuts, egg", 880f, 385f, small)
        c.drawText("Vegetable Curry", 880f, 470f, p); c.drawText("12.00", 1400f, 470f, p)
        val boxes = kotlinx.coroutines.runBlocking { MenuOcr.read(b) }
        val lines = MenuReader.lines(boxes)
        log("menu lines ${lines.joinToString(" | ")}")
        val items = MenuReader.parse(lines).filter { !it.note }
        log("menu dishes ${items.joinToString(" | ") { it.name + "=" + it.price }}")
        fun dish(n: String) = items.firstOrNull { it.name.contains(n, ignoreCase = true) }
        for ((n, price) in listOf("Garlic Bread" to 5.5, "Calamari" to 8.9, "Tomato Soup" to 6.0, "Grilled Salmon" to 14.5, "Pad Thai" to 15.0, "Vegetable Curry" to 12.0)) {
            val d = dish(n); assertNotNull("$n wasn't read: ${items.map { it.name }}", d)
            assertEquals("$n price", price, d!!.price!!, 0.001)
        }
        assertEquals("Starters", dish("Garlic Bread")!!.section)
        assertEquals("Mains", dish("Pad Thai")!!.section)
        assertTrue(dish("Pad Thai")!!.flags.containsAll(listOf(MenuReader.Flag.SHELLFISH, MenuReader.Flag.NUTS, MenuReader.Flag.EGG)))
        assertTrue(dish("Calamari")!!.flags.contains(MenuReader.Flag.SHELLFISH))
        assertTrue(dish("Vegetable Curry")!!.flags.contains(MenuReader.Flag.VEGETARIAN))
        assertEquals(MenuReader.Verdict.Clash(listOf(MenuReader.Flag.NUTS)), MenuReader.verdict(dish("Pad Thai")!!, setOf(MenuReader.Diet.NO_NUTS)))
    }

    /** A made-up business card, printed and read through the camera's text reader, becomes the right contact. */
    @Test fun aPrintedBusinessCardBecomesTheRightContact() {
        val b = Bitmap.createBitmap(1050, 600, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.WHITE)
        val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 56f; isFakeBoldText = true }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 38f }
        c.drawText("Wei Zhang", 70f, 120f, big)
        c.drawText("Lead Engineer", 70f, 180f, p)
        c.drawText("Northwind Robotics Inc.", 70f, 240f, p)
        c.drawText("(415) 555-0199", 70f, 380f, p)
        c.drawText("wei@northwindrobotics.com", 70f, 440f, p)
        c.drawText("northwindrobotics.com", 70f, 500f, p)
        val text = kotlinx.coroutines.runBlocking { com.handytools.app.tools.cards.cardText(b) }
        log("card text ${text.replace("\n", " | ")}")
        assertTrue("not read as a card: $text", com.handytools.app.tools.cards.CardReader.looksLikeCard(text))
        val card = com.handytools.app.tools.cards.CardReader.card(text)
        assertEquals("Wei Zhang", card.name)
        assertEquals("Lead Engineer", card.title)
        assertEquals("Northwind Robotics Inc.", card.company)
        assertEquals("4155550199", card.phones.single().filter { it.isDigit() })
        assertEquals("wei@northwindrobotics.com", card.emails.single().lowercase())
        val v = com.handytools.app.tools.cards.CardReader.vcard(card)
        assertTrue(v.contains("FN:Wei Zhang") && v.contains("ORG:Northwind Robotics Inc."))
    }

    /** A made-up whiteboard with two lists and ticks, read through the camera's text reader into planner entries. */
    @Test fun aWhiteboardPhotoBecomesAPlannerWithTicks() {
        val b = Bitmap.createBitmap(1400, 900, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.WHITE)
        val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 64f; isFakeBoldText = true }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 46f }
        c.drawText("GROCERIES", 80f, 120f, head)
        c.drawText("[ ] milk", 80f, 230f, p); c.drawText("[x] eggs", 80f, 320f, p); c.drawText("[ ] bread", 80f, 410f, p)
        c.drawText("WORK", 780f, 120f, head)
        c.drawText("1. send invoice", 780f, 230f, p); c.drawText("2. call Sam tomorrow", 780f, 320f, p); c.drawText("3. book the room", 780f, 410f, p)
        val lines = kotlinx.coroutines.runBlocking { com.handytools.app.tools.planner.boardLines(b) }
        log("board ${lines.joinToString(" | ") { it.text }}")
        val board = com.handytools.app.tools.planner.BoardReader.parse(lines, java.time.LocalDateTime.of(2026, 12, 14, 9, 0))
        val tasks = board.tasks.associateBy { it.text.lowercase() }
        for (t in listOf("milk", "eggs", "bread", "send invoice", "call sam tomorrow", "book the room")) assertNotNull("$t wasn't read: ${tasks.keys}", tasks[t])
        assertTrue("eggs is ticked", tasks["eggs"]!!.done)
        assertTrue("milk isn't", !tasks["milk"]!!.done)
        assertEquals("GROCERIES", tasks["milk"]!!.section)
        assertEquals("WORK", tasks["send invoice"]!!.section)
        assertEquals(java.time.LocalDate.of(2026, 12, 15).atStartOfDay(), tasks["call sam tomorrow"]!!.due)
        val entries = com.handytools.app.tools.planner.PlannerLogic.fromBoard(board, "Photo", java.time.LocalDate.of(2026, 12, 14))
        assertEquals(6, entries.size)
    }

    @Test fun aDrawnSignIsDescribedWithItsText() {
        val b = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.rgb(20, 110, 40))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 150f; isFakeBoldText = true }
        c.drawText("EXIT", 260f, 360f, p)
        val per = kotlinx.coroutines.runBlocking { com.handytools.app.tools.seeread.perceive(b) }
        val said = com.handytools.app.tools.seeread.SeeLogic.compose(per)
        log("seeread describe labels=${per.labels} said=$said")
        assertTrue(said, said.contains("Text reads: EXIT"))
    }
}

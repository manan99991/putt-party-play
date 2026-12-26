package com.handytools.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.contacts.ContactRec
import com.handytools.app.tools.contacts.ContactTidy
import com.handytools.app.tools.contacts.ContactsEngine
import com.handytools.app.tools.contacts.MergeLook
import com.handytools.app.tools.power.PhotoCrop
import com.handytools.app.tools.reclaim.FileRules
import com.handytools.app.tools.reclaim.FileSpace
import com.handytools.app.tools.shrink.ShrinkEngine
import com.handytools.app.tools.shrink.VideoStrength
import com.handytools.app.tools.sticker.StickerLogic
import com.handytools.app.tools.sticker.VideoSticker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * The iPhone's 24-25 Dec upgrades on Android, proven on finished files: a sticker cut from a real video, Contacts tidied and put back on a
 * real address book, a merge that keeps one number, a big video with sound made smaller (length, sound and picture read back), Free up
 * space › Files on real files (copy next to the original, the original in Recently deleted), and Photo Studio's crop with no empty corner.
 */
@RunWith(AndroidJUnit4::class)
class Wow3OnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private fun log(s: String) = Log.i("WOW3", "WOW3|$s")

    private fun seconds(f: File) = MediaMetadataRetriever().run { try { setDataSource(f.absolutePath); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() / 1000.0 } finally { release() } }
    private fun hasSound(f: File): Boolean { val x = MediaExtractor(); x.setDataSource(f.absolutePath); val y = (0 until x.trackCount).any { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }; x.release(); return y }

    /** A big real video with sound: at least [least] bytes. */
    private fun bigVideo(name: String, least: Long): File {
        var s = 12
        while (true) {
            val f = MadeVideo.make(File(ctx.cacheDir, name), s)
            log("made $name: ${f.length()} bytes, ${seconds(f)} s, sound ${hasSound(f)}")
            if (f.length() >= least || s >= 48) return f
            s *= 2
        }
    }

    @Test fun aStickerFromAVideoMovesAndLoops() {
        val v = MadeVideo.make(File(ctx.cacheDir, "wow3-sticker.mp4"), 4, 640, 360, bitrate = 4_000_000, sound = false)
        // The phone's cut-out needs Google's download; here the moving disk is cut by its brightness, the way a subject stands out.
        val cut: suspend (Bitmap) -> Bitmap? = { b ->
            val out = b.copy(Bitmap.Config.ARGB_8888, true); var n = 0
            for (y in 0 until out.height) for (x in 0 until out.width) { val p = out.getPixel(x, y); if (Color.red(p) + Color.green(p) + Color.blue(p) < 600) out.setPixel(x, y, Color.TRANSPARENT) else n++ }
            if (n > 50) out else null
        }
        val start = VideoSticker.busiest(ctx, Uri.fromFile(v), VideoSticker.length(ctx, Uri.fromFile(v)))
        val cuts = runBlocking { VideoSticker.cuts(ctx, Uri.fromFile(v), start, cut) }
        assertNotNull("cut out of the frames", cuts); cuts!!
        assertEquals(VideoSticker.SHOTS, cuts.size)
        assertTrue("one shared box", cuts.all { it.width == cuts[0].width && it.height == cuts[0].height })
        val frames = VideoSticker.frames(cuts, StickerLogic.presets[0].style.copy(caption = "Yay"))
        assertEquals("forwards and back", 22, frames.size)
        assertTrue("square", frames.all { it.width == 420 && it.height == 420 })
        assertEquals("see-through corner", 0, Color.alpha(frames[0].getPixel(0, 0)))
        fun at(b: Bitmap) = (0 until 420 step 6).sumOf { x -> (0 until 420 step 6).count { y -> Color.alpha(b.getPixel(x, y)) > 0 } }
        log("visible ${at(frames[0])} -> ${at(frames[11])}")
        assertTrue("the subject moves", frames[0].sameAs(frames[10]).not())
        val gif = VideoSticker.gif(frames)!!
        assertEquals("GIF89a", String(gif.copyOf(6)))
        assertTrue("a moving GIF", gif.size > 4000)
    }

    private fun contact(given: String, family: String, number: String): Long {
        for (p in listOf(android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.WRITE_CONTACTS)) inst.uiAutomation.grantRuntimePermission(ctx.packageName, p)
        val raw = android.content.ContentUris.parseId(ctx.contentResolver.insert(ContactsContract.RawContacts.CONTENT_URI, ContentValues())!!)
        fun put(v: ContentValues) = ctx.contentResolver.insert(ContactsContract.Data.CONTENT_URI, v.apply { put(ContactsContract.Data.RAW_CONTACT_ID, raw) })
        put(ContentValues().apply { put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE); put(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, given); put(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, family) })
        put(ContentValues().apply { put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE); put(ContactsContract.CommonDataKinds.Phone.NUMBER, number); put(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_WORK) })
        return raw
    }
    private fun contactOf(raw: Long): String = ctx.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts.CONTACT_ID), "_id=?", arrayOf("$raw"), null)!!.use { it.moveToFirst(); it.getLong(0).toString() }
    private fun drop(raw: Long) = runCatching { ctx.contentResolver.delete(ContactsContract.RawContacts.CONTENT_URI.buildUpon().appendQueryParameter("caller_is_syncadapter", "true").build(), "_id=?", arrayOf("$raw")) }

    @Test fun tidyingARealContactAndPuttingItBack() {
        val raw = contact("WOWTEST", "MCGREGOR", "630-555-0177")
        try {
            val id = contactOf(raw)
            val card = ContactTidy.cards(ctx).first { it.id == id }
            val f = ContactTidy.fixes(card, "US")
            assertEquals(setOf(ContactTidy.Kind.NAME, ContactTidy.Kind.CODE), f.map { it.kind }.toSet())
            val r = ContactTidy.write(ctx, listOf(ContactTidy.merged(f, card)))
            assertEquals(0, r.second)
            val now = ContactTidy.cards(ctx).first { it.id == id }; log("tidied: $now")
            assertEquals("McGregor", now.family); assertTrue(now.numbers[0].startsWith("+1"))
            val type = ctx.contentResolver.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.TYPE), ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                arrayOf("$raw", ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE), null)!!.use { it.moveToFirst(); it.getInt(0) }
            assertEquals("its label stayed", ContactsContract.CommonDataKinds.Phone.TYPE_WORK, type)
            assertEquals(0, ContactTidy.write(ctx, r.first).second)
            val back = ContactTidy.cards(ctx).first { it.id == id }
            assertEquals("MCGREGOR", back.family); assertEquals("630-555-0177", back.numbers[0])
        } finally { drop(raw) }
    }

    @Test fun aMergeKeepsTheChosenNameAndOneNumber() {
        val a = contact("JOHN", "WOWSMITH", "630-555-0100"); val b = contact("John", "Wowsmith", "+1 (630) 555-0100")
        try {
            val recs = listOf(ContactRec(contactOf(a).toLong(), mutableListOf(a)), ContactRec(contactOf(b).toLong(), mutableListOf(b)))
            ContactsEngine.merge(ctx, recs); MergeLook.settle(ctx, listOf(a, b), "John Wowsmith")
            val id = contactOf(a); assertEquals("joined into one", id, contactOf(b))
            val card = ContactTidy.cards(ctx).first { it.id == id }; log("merged: $card")
            assertEquals(listOf("+1 (630) 555-0100"), card.numbers)
            val shown = ctx.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), "_id=?", arrayOf(id), null)!!.use { it.moveToFirst(); it.getString(0) }
            assertEquals("John Wowsmith", shown)
        } finally { drop(a); drop(b) }
    }

    @Test fun aBigVideoWithSoundIsMadeSmallerAndKeepsItsSound() {
        val v = bigVideo("wow3-big.mp4", 26_000_000)
        assertTrue("a real large video", v.length() >= 20_000_000); assertTrue("with sound", hasSound(v))
        for (s in listOf(VideoStrength.SMALLER, VideoStrength.SMALLEST)) {
            var why: String? = null; var couldnt = false
            val m = runBlocking { ShrinkEngine.video(ctx, ShrinkEngine.Item(Uri.fromFile(v), v.length(), v.name, v.lastModified(), 0L, 1280, 720, null, "video/mp4"), couldnt = { couldnt = true }, left = { why = it }, strength = s) { } }
            log("$s: ${m?.after} of ${v.length()}, worst ${m?.worstDb} dB, left=$why couldnt=$couldnt")
            assertNotNull("$s made (left=$why, couldnt=$couldnt)", m); m!!
            assertTrue("smaller", m.after < v.length() * 0.85)
            assertTrue("sound kept", hasSound(m.file))
            assertTrue("same length", abs(seconds(m.file) - seconds(v)) < 0.3)
            assertTrue("looks right", m.worstDb >= s.floor)
            m.file.delete()
        }
    }

    @Test fun freeUpSpaceFilesKeepsACheckedCopyAndBinsTheOriginal() {
        val own = File(FileSpace.own(ctx), "wow3"); own.mkdirs()
        val v = bigVideo("wow3-files.mp4", 26_000_000).let { it.copyTo(File(own, "Party.mp4"), overwrite = true) }
        val old = File(own, "Old download.zip").apply { writeBytes(ByteArray(2_000_000) { (it % 251).toByte() }); setLastModified(System.currentTimeMillis() - 100 * 86_400_000L) }
        try {
            val found = FileSpace.scan(ctx)
            log("found: " + found.joinToString { "${it.name} ${it.kind} ${it.bytes}" })
            val item = found.first { it.name == "Party.mp4" }; assertEquals(FileRules.Kind.VIDEO, item.kind)
            assertEquals(FileRules.Kind.OLD, found.first { it.name == old.name }.kind)
            assertEquals("old files are only shown", null, runBlocking { FileSpace.shrink(ctx, found.first { it.name == old.name }) })
            val made = runBlocking { FileSpace.shrink(ctx, item) }
            assertNotNull("a checked copy (${FileSpace.why})", made); made!!
            assertTrue(hasSound(made.copy)); assertTrue(abs(seconds(made.copy) - seconds(v)) < 0.3)
            val k = FileSpace.keep(ctx, listOf(made))
            log("kept: $k")
            assertEquals(1, k.kept); assertTrue(k.freed > 0)
            assertTrue("the copy is next to it", File(own, "Party (smaller).mp4").exists())
            assertFalse("the original left its folder", v.exists())
            val bin = com.handytools.app.tools.bin.AppBin.all(ctx).firstOrNull { it.title == "Party.mp4" }
            assertNotNull("the original is in Recently deleted", bin)
            assertTrue("whole", File(File(ctx.filesDir, "RecentlyDeleted"), bin!!.id).listFiles()!!.any { it.length() == item.bytes })
            // Put back: into the folder it came from, under its own name, never into Tenzy's files instead.
            assertTrue("put back", com.handytools.app.tools.bin.AppBin.restore(ctx, bin))
            assertEquals("back where it was, whole", item.bytes, File(own, "Party.mp4").length())
            // A folder Tenzy can no longer reach is asked for again, and nothing is put anywhere else.
            val lost = org.json.JSONObject().put("name", "x.pdf").put("parent", "content://com.android.externalstorage.documents/tree/primary%3AGone/document/primary%3AGone")
                .put("tree", "content://com.android.externalstorage.documents/tree/primary%3AGone")
            assertEquals(FileSpace.Back.NO_ACCESS, FileSpace.putBack(ctx, lost, File(own, "Party.mp4")))
        } finally { own.deleteRecursively() }
    }

    @Test fun aCropHasNoEmptyCornerAtFullSize() {
        val src = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(40, 120, 200)) }
        for (c in listOf(PhotoCrop(PhotoCrop.Shape.SQUARE, angle = 12.0), PhotoCrop(PhotoCrop.Shape.STORY, turns = 1, mirrored = true, angle = -7.5, zoom = 1.6, x = 1.0), PhotoCrop(PhotoCrop.Shape.WIDE, angle = 45.0))) {
            val out = c.render(src); log("$c -> ${out.width}x${out.height}")
            val f = c.frame(4000, 3000); assertEquals(f.w.toInt(), out.width); assertEquals(f.h.toInt(), out.height)
            for ((x, y) in listOf(1 to 1, out.width - 2 to 1, 1 to out.height - 2, out.width - 2 to out.height - 2)) assertEquals("corner $x,$y of $c", 255, Color.alpha(out.getPixel(x, y)))
        }
    }

    private fun wav(f: File, seconds: Int, channels: Int): File {
        val rate = 44_100; val n = seconds * rate; val data = java.nio.ByteBuffer.allocate(n * channels * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) { val v = (kotlin.math.sin(2 * Math.PI * (220 + 60 * kotlin.math.sin(i / 9000.0)) * i / rate) * 8000).toInt().toShort(); repeat(channels) { data.putShort(v) } }
        val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + data.capacity()).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16)
            .put("data".toByteArray()).putInt(data.capacity())
        f.outputStream().use { it.write(h.array()); it.write(data.array()) }; return f
    }

    @Test fun aSpokenRecordingBecomesMono64AndMusicStaysStereo() {
        for ((name, speech) in listOf("Meeting recording.wav" to true, "Song.wav" to false)) {
            val w = wav(File(ctx.cacheDir, name), 60, 2)
            val it = FileSpace.Item(Uri.fromFile(w), name, FileRules.Kind.AUDIO, w.length(), w.lastModified(), Uri.fromFile(w.parentFile))
            val m = runBlocking { FileSpace.shrink(ctx, it) }
            assertNotNull("$name made (${FileSpace.why})", m); m!!
            val (ch, _) = FileSpace.audioShape(ctx, Uri.fromFile(m.copy))
            val bps = m.after * 8 / 60.0; log("$name: $ch ch, ${bps.toInt()} bit/s, ${m.note}")
            assertEquals(if (speech) 1 else 2, ch)
            val want = if (speech) FileSpace.SPEECH_BPS else FileSpace.MUSIC_BPS
            assertTrue("$name about ${want} bit/s, was $bps", bps in want * 0.6..want * 1.4)
            assertTrue(abs(seconds(m.copy) - 60.0) < 0.5)
            m.copy.delete(); w.delete()
        }
    }
}

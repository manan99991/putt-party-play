package com.handytools.app

import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.power.Pace
import com.handytools.app.tools.reclaim.ShrinkPhotosJob
import com.handytools.app.tools.shrink.Keepsake
import com.handytools.app.tools.shrink.ShrinkEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Shrink Photos, Shrink Videos and Free up space never put something poorer in an original's place without a word (24 Dec). The files are put on the phone by
 * someone else than Tenzy, as a camera does, so Android hides from us what it hides from every app. Read back from the finished copies in the phone's own list.
 */
@RunWith(AndroidJUnit4::class)
class KeepsakeOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext; private val folder = "DCIM/KeepTest"; private val mine = ArrayList<Uri>()
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|keep|Android ${Build.VERSION.SDK_INT}|$s")
    private fun sh(c: String) = ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { String(it.readBytes()) }
    @After fun clear() { Keepsake.cutAt = 0; Keepsake.spoil = null; mine.forEach { runCatching { ctx.contentResolver.delete(it, null, null) } }; sh("rm -rf /sdcard/$folder"); ShrinkPhotosJob.state.reset() }

    /** Put on the phone by the shell, and looked at by Android. */
    private fun onPhone(name: String, bytes: ByteArray, video: Boolean): ShrinkEngine.Item {
        // Through Downloads, where both Tenzy and the shell may look; the copy in the camera's folder is the shell's own.
        val way = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, android.content.ContentValues().apply { put("_display_name", "way-$name.bin"); put("mime_type", "application/octet-stream") })!!; ctx.contentResolver.openOutputStream(way)!!.use { it.write(bytes) }
        sh("mkdir -p /sdcard/$folder"); sh("cp /sdcard/Download/way-$name.bin /sdcard/$folder/$name"); ctx.contentResolver.delete(way, null, null)
        var uri: Uri? = null; val done = java.util.concurrent.CountDownLatch(1); MediaScannerConnection.scanFile(ctx, arrayOf("/sdcard/$folder/$name"), null) { _, u -> uri = u; done.countDown() }; done.await(30, java.util.concurrent.TimeUnit.SECONDS)
        val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        ctx.contentResolver.query(base, arrayOf("_id", "_size", "datetaken", "duration", "width", "height", "relative_path", "mime_type"), "_display_name=?", arrayOf(name), null)!!.use { c -> assertTrue("$name is in the phone's list ($uri)", c.moveToFirst())
            return ShrinkEngine.Item(ContentUris.withAppendedId(base, c.getLong(0)), c.getLong(1), name, c.getLong(2), c.getLong(3), c.getInt(4), c.getInt(5), c.getString(6), c.getString(7)) } }
    private fun asset(n: String) = inst.context.assets.open("tools-a/$n").use { it.readBytes() }

    /** A photo that compresses well, with everything a camera writes. */
    private fun photo(): ByteArray { val b = BitmapFactory.decodeStream(inst.context.assets.open("tools-a/person.jpg")).let { Bitmap.createScaledBitmap(it, 3000, 3000 * it.height / it.width, true) }
        val f = File(ctx.cacheDir, "plain.jpg"); f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        ExifInterface(f.path).apply { setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2021:07:04 18:22:31"); setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "-05:00"); setAttribute(ExifInterface.TAG_DATETIME, "2021:07:04 18:22:31"); setLatLong(41.6020, -88.2034); setAltitude(190.0); setAttribute(ExifInterface.TAG_MAKE, "Tenzy"); setAttribute(ExifInterface.TAG_MODEL, "Test camera"); setAttribute(ExifInterface.TAG_LENS_MODEL, "Wide 1.8"); setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, "The garden in July"); setAttribute(ExifInterface.TAG_ARTIST, "A friend"); saveAttributes() }
        return withXmp(f.readBytes(), "xmp:Rating=\"5\"") }
    private fun withXmp(b: ByteArray, words: String): ByteArray { val x = "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"><rdf:Description xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\" $words/></rdf:RDF></x:xmpmeta>".toByteArray(Charsets.ISO_8859_1); val n = x.size + 2
        return b.copyOf(2) + byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (n shr 8).toByte(), n.toByte()) + x + b.copyOfRange(2, b.size) }

    @Test fun aPhotoKeepsEveryDetailOrIsLeftAlone() { val plain = photo(); val gain = ByteArray(0) + java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        val special = linkedMapOf("motion.jpg" to (withXmp(plain, "xmlns:GCamera=\"http://ns.google.com/photos/1.0/camera/\" GCamera:MotionPhoto=\"1\"") + asset("pace-30.mp4") to Keepsake.MOTION), "samsung.jpg" to (plain + asset("pace-30.mp4") to Keepsake.MOTION),
            "hdr.jpg" to (withXmp(plain, "xmlns:hdrgm=\"http://ns.adobe.com/hdr-gain-map/1.0/\" hdrgm:Version=\"1.0\"") + gain to Keepsake.HDR_PHOTO), "depth.jpg" to (withXmp(plain, "xmlns:GDepth=\"http://ns.google.com/photos/1.0/depthmap/\" GDepth:Format=\"RangeInverse\"") to Keepsake.DEPTH), "round.jpg" to (withXmp(plain, "xmlns:GPano=\"http://ns.google.com/photos/1.0/panorama/\" GPano:ProjectionType=\"equirectangular\"") to Keepsake.ROUND))
        // Android 14 writes the real thing itself.
        if (Build.VERSION.SDK_INT >= 34) special["ultra.jpg"] = java.io.ByteArrayOutputStream().also { o -> BitmapFactory.decodeByteArray(plain, 0, plain.size).copy(Bitmap.Config.ARGB_8888, true).also { b -> b.gainmap = android.graphics.Gainmap(Bitmap.createBitmap(750, 500, Bitmap.Config.ARGB_8888)) }.compress(Bitmap.CompressFormat.JPEG, 100, o) }.toByteArray() to Keepsake.HDR_PHOTO
        val item = onPhone("plain.jpg", plain, false); val others = special.map { (n, v) -> onPhone(n, v.first, false) }; val before = (others + item).associate { it.name to ctx.contentResolver.openInputStream(Keepsake.whole(ctx, it.uri))!!.use { s -> s.readBytes() } }
        assertEquals("the day in the phone's list", java.time.LocalDateTime.of(2021, 7, 4, 18, 22, 31).toInstant(java.time.ZoneOffset.ofHours(-5)).toEpochMilli(), item.taken)
        val s = ShrinkPhotosJob.state; ShrinkPhotosJob.start(ctx, (others + item).map { it to false }); val end = System.currentTimeMillis() + 180_000; while (!s.finished && System.currentTimeMillis() < end) Thread.sleep(300)
        log("left alone: ${s.left.toList()}; made: ${s.made.map { it.first.item.name + " " + it.first.item.bytes + " to " + it.first.after }}")
        assertEquals("each left alone, and why", special.mapValues { it.value.second }, s.left.toMap()); assertEquals(listOf("plain.jpg"), s.made.map { it.first.item.name })
        // The finished copy, as the phone has it.
        val copy = ShrinkEngine.saveCopy(ctx, s.made.single().first, false)!!.also { mine += it }; val bytes = ctx.contentResolver.openInputStream(Keepsake.whole(ctx, copy))!!.use { it.readBytes() }; val a = ExifInterface(before["plain.jpg"]!!.inputStream()); val b = ExifInterface(bytes.inputStream())
        assertTrue("smaller", bytes.size < plain.size * 0.8); for (t in listOf(ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_LENS_MODEL, ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_ARTIST, ExifInterface.TAG_ORIENTATION)) { assertTrue("$t was there", t == ExifInterface.TAG_ORIENTATION || a.getAttribute(t) != null); assertEquals(t, a.getAttribute(t), b.getAttribute(t)) }
        assertTrue("its rating too", "Rating=\"5\"" in String(bytes, 0, 70_000, Charsets.ISO_8859_1)); assertArrayEquals("the place", doubleArrayOf(41.6020, -88.2034), b.latLong!!, 0.0001)
        ctx.contentResolver.query(copy, arrayOf("datetaken", "relative_path", "width"), null, null, null)!!.use { it.moveToFirst(); assertEquals("the same day in the list", item.taken, it.getLong(0)); assertEquals("the same album", item.folder, it.getString(1)); assertEquals("the same size", 3000, it.getInt(2)) }
        for (i in others + item) assertArrayEquals("${i.name}: the original is as it was", before[i.name], ctx.contentResolver.openInputStream(Keepsake.whole(ctx, i.uri))!!.use { it.readBytes() })
        // Read the way Android gives it to an app that may not know the place: it's seen that something is hidden.
        val hidden = ctx.contentResolver.openInputStream(item.uri)!!.use { it.readBytes() }; val why = Keepsake.photoLoss(hidden, placed = false); log("without the right to the place: ${ExifInterface(hidden.inputStream()).latLong?.toList()}, $why"); if (ExifInterface(hidden.inputStream()).latLong == null) assertEquals(Keepsake.PLACE, why)
    }

    @Test fun aVideoKeepsItsDayPlaceAndColorsOrIsLeftAlone() { val wrong = ArrayList<String>()
        fun small(i: ShrinkEngine.Item): Pair<ShrinkEngine.Made?, String?> { var why: String? = null; var couldnt = false; val m = runBlocking { ShrinkEngine.video(ctx, i.copy(bytes = 12_000_000), { couldnt = true }, { why = it }) { } }; return m to (why ?: if (couldnt) "couldn't" else null) }
        val slow = onPhone("slow.mp4", asset("pace-slow-240.mp4"), true); small(slow).let { (m, why) -> log("slow motion: ${m != null}, $why"); if (m != null || why != Keepsake.SLOW) wrong += "slow motion: $why" }
        val hdr = onPhone("hdr.mp4", asset("pace-hdr.mp4"), true); small(hdr).let { (m, why) -> val kept = m?.let { Pace.look(ctx, Uri.fromFile(it.file)).hdr }; log("HDR: made ${m != null}, still HDR $kept, $why"); if (m != null && kept != true) wrong += "HDR lost" ; if (m == null && why == null) wrong += "HDR: no reason" }
        for (n in listOf("dated.mp4", "located.mp4")) { val i = onPhone("film-$n", asset(n), true); val u = Keepsake.whole(ctx, i.uri)
        fun say(v: Uri, k: Int) = MediaMetadataRetriever().run { try { setDataSource(ctx, v); extractMetadata(k) } finally { release() } }
        val place = say(u, MediaMetadataRetriever.METADATA_KEY_LOCATION); val day = say(u, MediaMetadataRetriever.METADATA_KEY_DATE); val turned = say(u, MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION); assertTrue("the film has a place", place != null)
        var (m, why) = small(i)
        // Android 14's emulator has no encoder for the smaller kind of film at this size: there it's made in the other kind, and given its day and place by the same hands.
        if (m == null && why == "couldn't") { val f = runBlocking { com.handytools.app.tools.autoruns.HeavyVideos.encode(ctx, i.uri, 900_000, "video/avc") }!!; assertTrue("$n carried over", runBlocking { Keepsake.carry(ctx, i.uri, f, i.taken) }); m = ShrinkEngine.Made(i, f, f.length(), 40.0) }
        log("$n: $place, $day, turned $turned; made ${m != null}, $why"); if (m == null) wrong += "placed: $why" else { val copy = ShrinkEngine.saveCopy(ctx, m, true)!!.also { mine += it }; val c = Keepsake.whole(ctx, copy); val p = say(c, MediaMetadataRetriever.METADATA_KEY_LOCATION); val d = say(c, MediaMetadataRetriever.METADATA_KEY_DATE)
            fun numbers(s: String?) = Regex("[+-]\\d+\\.\\d{1,3}").findAll(s.orEmpty()).map { it.value }.toList()
            log("the copy: $p, $d"); if (numbers(p).take(2) != numbers(place).take(2)) wrong += "place: $p, not $place"; if (day != null && !day.startsWith("1904") && d != day) wrong += "day: $d, not $day"; if (say(c, MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) != turned && say(c, MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) == say(u, MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)) wrong += "turned"
            if (Pace.look(ctx, i.uri).sound != Pace.look(ctx, copy).sound) wrong += "sound"
            ctx.contentResolver.query(copy, arrayOf("datetaken", "relative_path"), null, null, null)!!.use { it.moveToFirst(); val due = Keepsake.day(ctx, i.uri, i.taken); if (due == 0L || kotlin.math.abs(it.getLong(0) - due) > 1000) wrong += "$n: day in the list ${it.getLong(0)}, not $due"; if (it.getString(1) != i.folder) wrong += "album ${it.getString(1)}" } } }
        assertEquals(emptyList<String>(), wrong)
    }
    /** [f] with only its first [share], or without its sound. */
    private fun part(f: File, share: Double, sound: Boolean) { val out = File(f.path + ".part"); val x = android.media.MediaExtractor(); x.setDataSource(f.path); val m = android.media.MediaMuxer(out.path, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); val to = HashMap<Int, Int>(); var end = 0L
        for (i in 0 until x.trackCount) { val g = x.getTrackFormat(i); val film = g.getString("mime")!!.startsWith("video/"); if (film) end = (g.getLong("durationUs") * share).toLong(); if (film || sound) { to[i] = m.addTrack(g); x.selectTrack(i) } }; m.start(); val b = java.nio.ByteBuffer.allocateDirect(4 shl 20)
        while (x.sampleTrackIndex >= 0) { b.clear(); val n = x.readSampleData(b, 0); if (n < 0) break; if (x.sampleTime <= end) m.writeSampleData(to[x.sampleTrackIndex]!!, b, android.media.MediaCodec.BufferInfo().apply { set(0, n, x.sampleTime, if (x.sampleFlags and 1 != 0) 1 else 0) }); if (!x.advance()) break }
        m.stop(); m.release(); x.release(); assertTrue(out.renameTo(f)) }

    /** The copy the place is put into stops half way, or the finished one is short, or has lost its sound: none of them takes the original's place, and why is said. */
    @Test fun aCopyCutOffHalfWayNeverReplacesTheOriginal() { val i = onPhone("whole.mp4", asset("located.mp4"), true); val was = ctx.contentResolver.openInputStream(Keepsake.whole(ctx, i.uri))!!.use { it.readBytes() }; val wrong = ArrayList<String>()
        fun encoded() = runBlocking { com.handytools.app.tools.autoruns.HeavyVideos.encode(ctx, i.uri, 900_000, "video/avc") }!!
        fun told(name: String, u: Uri) { val r = runBlocking { Pace.through(ctx, u) }; log("$name: ${r.all} pictures, ${r.times.size} shown, from ${r.times.firstOrNull()} to ${r.times.lastOrNull()}, ${r.us} long, ${r.why}; fault ${runBlocking { Pace.faulty(ctx, u) }}; sound ${Pace.look(ctx, u).let { "${it.sound} from ${it.soundAt}" }}") }
        told("the original", i.uri); val first = encoded(); told("its copy", Uri.fromFile(first)); val self = runBlocking { Keepsake.matches(ctx, i.uri, first) }; log("before the place goes in: $self ${Keepsake.unlike}")
        val moved = runBlocking { Keepsake.carry(ctx, i.uri, first, i.taken) }; log("the place goes in: $moved ${Keepsake.unlike}"); told("with its place", Uri.fromFile(first)); val whole = runBlocking { Keepsake.matches(ctx, i.uri, first) }; log("as it will be kept: $whole ${Keepsake.unlike}")
        assertTrue("before it too: ${Keepsake.unlike}", self); assertTrue("a whole one matches: $self $moved $whole ${Keepsake.unlike}", moved && whole)
        Keepsake.cutAt = 200; encoded().let { f -> val sum = f.readBytes(); if (runBlocking { Keepsake.carry(ctx, i.uri, f, i.taken) }) wrong += "cut off while the place goes in: taken for good"; if (!f.readBytes().contentEquals(sum)) wrong += "and it took the good one's place" }; Keepsake.cutAt = 0
        for ((name, spoil) in listOf<Pair<String, (File) -> Unit>>("half of it" to { f -> part(f, 0.5, true) }, "nine tenths" to { f -> part(f, 0.9, true) }, "no sound" to { f -> part(f, 1.0, false) }, "cut in the file" to { f -> f.writeBytes(f.readBytes().let { it.copyOf(it.size / 2) }) })) { val f = encoded(); spoil(f); val good = runBlocking { Keepsake.matches(ctx, i.uri, f) }; log("$name: taken for good $good"); if (good) wrong += "$name: taken for good" }
        // The whole way, as Shrink Videos, Free up space and the autorun go.
        fun small(): Pair<ShrinkEngine.Made?, String?> { var why: String? = null; var couldnt = false; val m = runBlocking { ShrinkEngine.video(ctx, i.copy(bytes = 12_000_000), { couldnt = true }, { why = it }) { } }; return m to (why ?: if (couldnt) "couldn't" else null) }
        val (fine, reason) = small(); log("as it is: made ${fine != null}, $reason")
        if (fine != null) { Keepsake.cutAt = 200; small().let { (m, why) -> log("cut off while the place goes in: made ${m != null}, $why"); if (m != null || why != Keepsake.DATE) wrong += "the whole way, cut: ${m != null}, $why" }; Keepsake.cutAt = 0
            Keepsake.spoil = { f -> part(f, 0.5, true) }; small().let { (m, why) -> log("half of it: made ${m != null}, $why"); if (m != null || why != Keepsake.BROKEN) wrong += "the whole way, half: ${m != null}, $why" }; Keepsake.spoil = null
            // What the gallery took isn't what was made.
            val copy = ShrinkEngine.saveCopy(ctx, fine, true); if (copy == null) wrong += "a good copy wasn't saved" else { mine += copy; if (!Keepsake.arrived(ctx, fine.file, copy)) wrong += "a good copy isn't known again"; val other = File(ctx.cacheDir, "other.mp4").also { f -> f.writeBytes(fine.file.readBytes().let { it.copyOf(it.size / 2) }) }; if (Keepsake.arrived(ctx, other, copy)) wrong += "half a copy in the gallery is taken for good" } }
        else if (reason != "couldn't") wrong += "nothing made: $reason"
        assertArrayEquals("the original is as it was", was, ctx.contentResolver.openInputStream(Keepsake.whole(ctx, i.uri))!!.use { it.readBytes() }); assertEquals(emptyList<String>(), wrong) }
    /** The place taken out byte for byte the way Android does it for an app without the right to it: the same pieces of the details, written over with nothing. */
    @Test fun aHiddenPlaceIsNoticed() { val b = photo(); assertEquals("whole, it can be made smaller", null, Keepsake.photoLoss(b, placed = true)); val x = ExifInterface(b.inputStream()); val gone = b.copyOf(); var n = 0
        for (t in listOf(ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF)) x.getAttributeRange(t)?.let { (at, long) -> java.util.Arrays.fill(gone, at.toInt(), (at + long).toInt(), 0); n++ }
        assertTrue("$n pieces", n >= 4); assertEquals("it's gone", null, ExifInterface(gone.inputStream()).latLong); assertEquals(Keepsake.PLACE, Keepsake.photoLoss(gone, placed = false))
        val f = File(ctx.cacheDir, "gone.jpg").also { it.writeBytes(gone) }; assertEquals("the page that makes it safe says it may be there", null, Keepsake.photoPlace(ctx, Uri.fromFile(f)))
        val none = File(ctx.cacheDir, "none.jpg").also { o -> o.outputStream().use { Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) } }; assertEquals("a photo without one isn't suspected", false, Keepsake.photoPlace(ctx, Uri.fromFile(none))); assertEquals(null, Keepsake.photoLoss(none.readBytes(), placed = false))
    }

    /** "Make a photo safe to share" sees the place that Android hid from it until now, says so, and the clean copy has none; refused, it says it may be there. And refused, the shrinker leaves the photo alone. */
    @Test fun aPhotoMadeSafeToShareLosesItsPlaceWithAndWithoutThePermission() { val item = onPhone("safe.jpg", photo(), false); val film = onPhone("safe.mp4", asset("located.mp4"), true); val scrub = com.handytools.app.tools.power.ScrubberEngine
        assertEquals("with it: seen", true, Keepsake.photoPlace(ctx, item.uri)); val clean = scrub.writeBitmap(ctx, BitmapFactory.decodeStream(ctx.contentResolver.openInputStream(item.uri)), png = false)!!
        ExifInterface(clean.path).let { assertEquals("the clean copy has no place", null, it.latLong); for (t in listOf(ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_MODEL, ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_ARTIST)) assertEquals(t, null, it.getAttribute(t)) }; assertTrue("nothing of the details in the file at all", !String(clean.readBytes(), Charsets.ISO_8859_1).contains("Test camera"))
        assertTrue("the film has a place", Keepsake.place(ctx, Keepsake.whole(ctx, film.uri)) != null); val out = File(ctx.cacheDir, "safe-out.mp4"); runBlocking { scrub.scrubVideo(ctx, film.uri, out, faces = true, text = false) }; assertEquals("the clean film has none", null, Keepsake.place(ctx, Uri.fromFile(out)))
        // Refused: the switch the phone itself uses, as taking the permission away would end this test's app.
        sh("appops set --uid ${ctx.packageName} ACCESS_MEDIA_LOCATION ignore"); Thread.sleep(1500)
        try { val said = Keepsake.photoPlace(ctx, item.uri); var why: String? = null; val made = runBlocking { ShrinkEngine.photo(ctx, item) { why = it } }; var film2: String? = null; val made2 = runBlocking { ShrinkEngine.video(ctx, film.copy(bytes = 12_000_000), {}, { film2 = it }) { } }
            log("refused: the photo's place is ${said ?: "kept from us"}; photo made ${made != null}, $why; film made ${made2 != null}, $film2")
            // Where the switch took: nothing is made of what is hidden. Where Android showed it all the same, nothing was lost either.
            val shown = ctx.contentResolver.openInputStream(item.uri)!!.use { ExifInterface(it).latLong != null }; if (!shown) { assertEquals("refused: it says it may be there", null, said); assertEquals(null, made); assertEquals(Keepsake.PLACE, why) } else log("the switch didn't take here"); val filmShown = Keepsake.place(ctx, film.uri) != null; log("the film's place shown: $filmShown"); ctx.contentResolver.openInputStream(film.uri)!!.use { it.readBytes() }.let { b -> val at = String(b, Charsets.ISO_8859_1).indexOf("udta"); log("its details as we get them: " + b.copyOfRange(at + 94, minOf(b.size, at + 140)).joinToString("") { x -> "%02x".format(x) }) }; if (made2 != null) assertTrue("a film made keeps its place", Keepsake.place(ctx, Uri.fromFile(made2.file)) != null); if (!filmShown) assertEquals(Keepsake.PLACE, film2)
        } finally { sh("appops set --uid ${ctx.packageName} ACCESS_MEDIA_LOCATION allow") }
    }
}

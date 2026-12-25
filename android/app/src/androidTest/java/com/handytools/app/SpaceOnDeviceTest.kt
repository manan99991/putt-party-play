package com.handytools.app

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.provider.MediaStore
import com.handytools.app.tools.reclaim.ReclaimJob
import com.handytools.app.tools.reclaim.ShrinkVideosJob
import com.handytools.app.tools.shrink.ShrinkEngine
import com.handytools.app.tools.shrink.ShrinkReminder

/** Free up space and Shrink Videos with much in the gallery, Android's question answered both ways, and films as large as a phone makes them. */
@RunWith(AndroidJUnit4::class)
class SpaceOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    private val photos = MediaStore.Images.Media.EXTERNAL_CONTENT_URI; private val videos = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    @Before fun up() { h = Hands(); wipe(); inst.runOnMainSync { ReclaimJob.state.reset(); ShrinkVideosJob.state.reset() } }
    @After fun down() { ShrinkEngine.countStand = null; h.close(); wipe() }
    private fun ids(table: Uri, bin: Boolean = false): List<Uri> = h.ctx.contentResolver.query(table, arrayOf("_id"), Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, if (bin) MediaStore.MATCH_ONLY else MediaStore.MATCH_EXCLUDE)
        putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, "relative_path LIKE '%Heavy%'") }, null)!!.use { c -> List(c.count) { c.moveToNext(); android.content.ContentUris.withAppendedId(table, c.getLong(0)) } }
    private fun wipe() { for (t in listOf(photos, videos)) for (b in listOf(false, true)) ids(t, b).forEach { u -> runCatching { h.ctx.contentResolver.delete(u, null, null) } } }
    private fun add(name: String, mime: String, table: Uri, write: (java.io.OutputStream) -> Unit): Uri {
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, if (table == videos) "Movies/Heavy" else "Pictures/Heavy") }
        return h.ctx.contentResolver.insert(table, v)!!.also { u -> h.ctx.contentResolver.openOutputStream(u)!!.use(write) }
    }
    private fun photo(n: Int, w: Int, hh: Int): Uri {
        val b = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888); val r = java.util.Random(n.toLong()); val c = Canvas(b); c.drawColor(Color.rgb(60 + n * 7 % 150, 110, 170))
        repeat(w * hh / 1400) { c.drawCircle(r.nextInt(w).toFloat(), r.nextInt(hh).toFloat(), 8f + r.nextInt(30), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, r.nextInt(255), r.nextInt(255), r.nextInt(255)) }) }
        return add("heavy$n.jpg", "image/jpeg", photos) { b.compress(Bitmap.CompressFormat.JPEG, 100, it) }.also { b.recycle() }
    }
    /** A film made on the build machine with a phone's own size and rate. */
    private fun film(n: String): Uri = add(n, "video/mp4", videos) { o -> android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("cat /data/local/tmp/audit/fixtures/$n")).use { it.copyTo(o, 1 shl 20) } }
    private fun size(u: Uri) = h.ctx.contentResolver.openFileDescriptor(u, "r")!!.use { it.statSize }
    private fun settle() { Thread.sleep(4000) }
    private fun find(route: String, button: String) { h.open(route); h.tap(button); h.ui.wait(Until.findObject(By.textStartsWith("Allow all")), 2500)?.click() }
    private fun shrink(what: String) { h.tap(what); h.ui.wait(Until.findObject(By.text("Allow")), 3000)?.click() }

    private fun keep() { val b = By.text(java.util.regex.Pattern.compile("Keep \\d+ smaller copies|Keep the smaller copy")); var k = 0; while (h.ui.findObject(b).let { it == null || it.visibleBounds.height() < 60 } && k++ < 60) h.swipe(true); h.ui.findObject(b).click(); Thread.sleep(700) }

    @Test fun aMixedBatchDeniedThenAllowed() {
        repeat(3) { photo(it, 3000, 2200) }; film("film1080.mp4"); settle(); val p0 = ids(photos).toSet(); val v0 = ids(videos).toSet(); assertEquals(3 to 1, p0.size to v0.size)
        find("reclaim", "Find the biggest"); assertTrue(h.until(30, "4 photos and videos")); h.shot("mixed-found"); shrink("Shrink 4"); assertTrue(h.until(900, "You'll get back||None of these||Nothing was made")); h.shot("mixed-made"); assertTrue(h.says("You'll get back"))
        keep(); val no = h.ui.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("Deny|Don.t allow"))), 30_000); assertTrue("Android asks", no != null); h.shot("mixed-asks"); no.click()
        assertTrue("in plain words", h.until(15, "Nothing was changed")); Thread.sleep(2500); h.shot("mixed-denied")
        assertEquals("the photos are as they were, no copy left behind", p0, ids(photos).toSet()); assertEquals(v0, ids(videos).toSet()); assertTrue("nothing in the bin", ids(photos, true).isEmpty() && ids(videos, true).isEmpty())
        keep(); val yes = h.ui.wait(Until.findObject(By.text("Allow")), 30_000); assertTrue("asked again", yes != null); yes.click(); assertTrue(h.until(20, "reclaimed")); Thread.sleep(1500); h.shot("mixed-done")
        val binned = ids(photos, true) + ids(videos, true); assertTrue("the originals are in the bin: $binned", binned.isNotEmpty() && (p0 + v0).containsAll(binned)); assertEquals("one copy for each", binned.size, (ids(photos) - p0).size + (ids(videos) - v0).size)
    }
    @Test fun manyAtOnce() {
        repeat(25) { photo(it, 2000, 1500) }; settle(); val p0 = ids(photos).toSet(); assertEquals(25, p0.size)
        find("reclaim", "Find the biggest"); assertTrue(h.until(30, "25 photos and videos")); assertTrue(h.says("Biggest 20")); h.shot("many-found"); h.tap("Pick all"); shrink("Shrink 25")
        assertTrue(h.until(900, "You'll get back")); h.shot("many-made"); keep(); val yes = h.ui.wait(Until.findObject(By.text("Allow")), 40_000); assertTrue("Android asks once for all", yes != null); h.shot("many-asks"); yes.click()
        assertTrue(h.until(30, "reclaimed")); Thread.sleep(2000); val binned = ids(photos, true); assertTrue("${binned.size}", binned.size >= 20); assertEquals(25, ids(photos).size); assertTrue(ids(photos).sumOf(::size) < 25 * 1_300_000L)
    }
    private fun big(name: String) {
        val u = film(name); val s = size(u); settle(); android.util.Log.i("NEWWORK", "NEWWORK| $name is $s"); assertTrue("over 25 MB: $s", s > 25_000_000)
        find("shrinkvideos", "Find big videos"); assertTrue(h.until(30, name.substringBefore('.'))); shrink("Shrink 1"); assertTrue(h.until(2000, "You'll get back||None of these||Nothing was made")); h.shot("$name-made")
        android.util.Log.i("NEWWORK", "NEWWORK| $name: ${if (h.says("You'll get back")) "made smaller" else "left as it is"}"); if (!h.says("You'll get back")) why(u, name); assertTrue(h.says("You'll get back")); keep(); h.ui.wait(Until.findObject(By.text("Allow")), 30_000)!!.click(); assertTrue(h.until(20, "reclaimed"))
        Thread.sleep(1500); val new = ids(videos).single(); assertTrue(size(new) < s * 8 / 10); android.media.MediaMetadataRetriever().run { setDataSource(h.ctx, new); assertTrue(getFrameAtTime(1_000_000) != null); android.util.Log.i("NEWWORK", "NEWWORK| $name now ${size(new)}, ${extractMetadata(18)} x ${extractMetadata(19)}"); release() }
    }
    /** Why nothing was offered: could the film be made again at all, how big, at what size, and which frames could be read back. */
    private fun why(u: Uri, name: String) = kotlinx.coroutines.runBlocking {
        val it = ShrinkEngine.candidates(h.ctx, true).first { c -> c.uri == u || c.name == name }; val r = com.handytools.app.tools.autoruns.SmartRuns.smallerBitrates(it.bytes, it.durationMs / 1000.0).first()
        val f = com.handytools.app.tools.autoruns.HeavyVideos.encode(h.ctx, u, r, "video/avc")
        fun say(t: String) { android.util.Log.i("NEWWORK", "NEWWORK| $name $t") }
        say("at $r: ${f?.length()}")
        fun look(what: String, open: (android.media.MediaMetadataRetriever) -> Unit) { val m = android.media.MediaMetadataRetriever(); runCatching { open(m) }.onFailure { e -> say("$what can't be opened: $e") }
            say("$what ${m.extractMetadata(18)} x ${m.extractMetadata(19)}, ${m.extractMetadata(9)} ms, turned ${m.extractMetadata(24)}")
            for (t in listOf(0L, 1_000_000L, 2_500_000L)) for (o in listOf(3, 2)) { val t0 = System.currentTimeMillis(); val b = runCatching { m.getFrameAtTime(t, o) }; say("$what at $t option $o: ${b.getOrNull()?.let { x -> "${x.width} x ${x.height}" } ?: b.exceptionOrNull()} in ${System.currentTimeMillis() - t0} ms") }
            say("$what small: ${runCatching { m.getScaledFrameAtTime(1_000_000L, 3, 640, 360)?.width }}"); m.release() }
        look("film") { m -> m.setDataSource(h.ctx, u) }; f?.let { o -> look("copy") { m -> m.setDataSource(o.path) }; say("match ${ShrinkEngine.worstVideoMatch(h.ctx, u, o, it.durationMs)}"); o.delete() }
    }
    /** Prints what the reader does; run by name when a film is refused. */
    @org.junit.Ignore("a diagnosis, not a check") @Test fun whyAFilm() { val u = film("film1080.mp4"); settle(); why(u, "film1080.mp4") }
    @Test fun aFilmIn1080() = big("film1080.mp4")
    /** The phone here can't make films taller than 1080: then a 4K film stays as it is, and is never swapped for a smaller picture. One that can makes it smaller. */
    @Test fun aFilmIn4k() {
        val u = film("film4k.mp4"); settle(); val was = size(u); find("shrinkvideos", "Find big videos"); assertTrue(h.until(30, "film4k")); shrink("Shrink 1"); assertTrue(h.until(2000, "You'll get back||None of these||Nothing was made")); h.shot("film4k-made")
        val made = h.says("You'll get back"); android.util.Log.i("NEWWORK", "NEWWORK| 4K: ${if (made) "made smaller" else "left as it is, said so: ${h.says("this phone couldn't make or check")}"}")
        if (made) { keep(); h.ui.wait(Until.findObject(By.text("Allow")), 30_000)!!.click(); assertTrue(h.until(20, "reclaimed")); Thread.sleep(1500); android.media.MediaMetadataRetriever().run { setDataSource(h.ctx, ids(videos).single()); assertEquals("3840", extractMetadata(18)); release() } }
        else { assertTrue(h.says("this phone couldn't make or check")); assertEquals("untouched", listOf(was), ids(videos).map(::size)) }
    }
    /** Twelve videos over 1 GB can't be put on an emulator: the count is a stand-in here, and the counting itself is tried on one file of that size that takes no room. */
    @Test fun theReminderForVideosOverOneGigabyte() {
        assertEquals(0, ShrinkEngine.gigVideos(h.ctx))
        val u = add("giant.mp4", "video/mp4", videos) { it.write(ByteArray(64)) }; h.ctx.contentResolver.openFileDescriptor(u, "rw")!!.use { android.system.Os.ftruncate(it.fileDescriptor, 1_100_000_000L) }
        h.ctx.contentResolver.openFileDescriptor(u, "rw")!!.close(); inst.uiAutomation.executeShellCommand("content call --uri content://media --method scan_volume --arg external_primary").close(); Thread.sleep(6000)
        android.util.Log.i("NEWWORK", "NEWWORK| counted ${ShrinkEngine.gigVideos(h.ctx)} of 1 over 1 GB"); assertEquals("counted for real", 1, ShrinkEngine.gigVideos(h.ctx)); h.ctx.contentResolver.delete(u, null, null)
        ShrinkReminder.set(h.ctx, false, 10); h.open("shrinkvideos"); h.find("When I have lots of videos over 1 GB"); h.ui.findObjects(By.checkable(true)).maxBy { it.visibleBounds.top }.click(); h.ui.wait(Until.findObject(By.text("Allow")), 2500)?.click(); Thread.sleep(800)
        assertTrue("on", ShrinkReminder.on(h.ctx)); h.shot("giga-on"); ShrinkEngine.countStand = 9; ShrinkReminder.check(h.ctx); assertFalse("nine isn't ten", shade("You have "))
        ShrinkEngine.countStand = 12; ShrinkReminder.check(h.ctx); assertTrue("told", shade("You have 12 videos over 1 GB")); h.ui.openNotification(); h.shot("giga-note"); h.ui.wait(Until.findObject(By.textContains("You have 12 videos")), 5000).click(); assertTrue("a tap opens the page, already looking for the big videos (what it's about, not the start page)", h.until(20, "Nothing big enough||Biggest 20||in all") && !h.says("Find big videos")); h.shot("giga-opened")
        ShrinkReminder.check(h.ctx); assertFalse("once a day", shade("You have ")); ShrinkReminder.set(h.ctx, false, 10)
    }
    private fun shade(t: String): Boolean { h.ui.openNotification(); val y = h.ui.wait(Until.hasObject(By.textContains(t)), 4000) == true; h.ui.pressBack(); Thread.sleep(800); return y }
}

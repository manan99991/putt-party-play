package com.handytools.app

import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import com.handytools.app.tools.autoruns.Autoruns
import com.handytools.app.tools.autoruns.HeavyVideos
import com.handytools.app.tools.autoruns.SmallerRun
import com.handytools.app.tools.autoruns.SmartRuns
import com.handytools.app.tools.vault.VaultStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** An original never goes without its copy: the ones that didn't get saved are named and stay, also when the phone is turned or the page is left in the middle of it. */
@RunWith(AndroidJUnit4::class)
class SafeOriginalsOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands; private val put = ArrayList<Uri>()
    private fun log(s: String) = android.util.Log.i("NEWWORK", "NEWWORK|safe|$s")
    private val videos = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    @Before fun up() { h = Hands(); for (p in listOf("READ_MEDIA_VIDEO", "READ_EXTERNAL_STORAGE", "POST_NOTIFICATIONS")) runCatching { inst.uiAutomation.grantRuntimePermission(h.ctx.packageName, "android.permission.$p") } }
    @After fun down() { HeavyVideos.refuse = { false }; VaultStore.spoil = null; VaultStore.full = false; inst.runOnMainSync { SmallerRun.forget() }; h.ui.setOrientationNatural(); h.ui.unfreezeRotation(); (put + copies().map { it.second }).forEach { runCatching { h.ctx.contentResolver.delete(it, null, null) } }; h.close() }
    private fun bytes() = inst.context.assets.open("tools-a/located.mp4").use { it.readBytes() }
    private fun original(n: Int): HeavyVideos.Smaller { val name = "SafeTest $n.mp4"; val u = h.ctx.contentResolver.insert(videos, ContentValues().apply { put("_display_name", name); put("mime_type", "video/mp4") })!!; h.ctx.contentResolver.openOutputStream(u)!!.use { it.write(bytes()) }; put += u
        val f = File(h.ctx.cacheDir, "safe-$n.mp4").also { it.writeBytes(bytes()) }; return HeavyVideos.Smaller(HeavyVideos.Item(u, name, 40_000_000, 6.0, 1280, 720, System.currentTimeMillis()), f, f.length(), 45.0) }
    /** The smaller copies the gallery has now. */
    private fun copies(): List<Pair<String, Uri>> { val out = ArrayList<Pair<String, Uri>>(); h.ctx.contentResolver.query(videos, arrayOf("_id", "_display_name"), "_display_name LIKE 'SafeTest%smaller%'", null, null)!!.use { c -> while (c.moveToNext()) out += c.getString(1) to ContentUris.withAppendedId(videos, c.getLong(0)) }; return out }
    /** Whether an original is still in the gallery, and not in its trash. */
    private fun there(u: Uri) = h.ctx.contentResolver.query(u, arrayOf("_id") + if (Build.VERSION.SDK_INT >= 30) arrayOf("is_trashed") else emptyArray(), null, null, null)?.use { it.moveToFirst() && (it.columnCount < 2 || it.getInt(1) == 0) } ?: false
    private fun page() { Autoruns.pending = SmartRuns.Kind.HEAVY_VIDEOS.id; h.open("autoruns") }
    private fun wait(secs: Int, what: () -> Boolean): Boolean { val end = System.currentTimeMillis() + secs * 1000L; while (System.currentTimeMillis() < end) { if (what()) return true; Thread.sleep(250) }; return false }

    @Test fun oneOfFourIsNotSaved() { val four = (1..4).map(::original); inst.runOnMainSync { SmallerRun.put(four) }; HeavyVideos.refuse = { it.item.name == "SafeTest 3.mp4" }
        page(); h.tap("Save 4 smaller copies"); assertTrue("it names the one that wasn't saved", h.until(60, "Couldn't save the smaller copy of “SafeTest 3.mp4”. The original was kept.")); h.shot("safe-one-missed")
        assertTrue(h.find("3 smaller copies saved") != null); assertEquals("three copies are there", 3, copies().size)
        var asked = emptyList<Uri>(); inst.runOnMainSync { asked = SmallerRun.originals() }; assertEquals("only those three may go", listOf(0, 1, 3).map { four[it].item.uri }, asked)
        assertTrue("and that's what the button says", h.find("Delete the 3 originals") != null); assertTrue("it can be tried again", h.find("Try again") != null)
        if (Build.VERSION.SDK_INT >= 30) { h.tap("Delete the 3 originals"); Thread.sleep(2500); h.shot("safe-asked"); val yes = h.ui.findObject(By.text(java.util.regex.Pattern.compile("allow|move to trash|move|ok", java.util.regex.Pattern.CASE_INSENSITIVE))); assertNotNull("Android asks", yes); yes.click()
            assertTrue("answered", h.until(20, "The originals are in the phone's trash for 30 days.")); assertEquals("the one without a copy is still there, the others are in the trash", listOf(false, false, true, false), four.map { there(it.item.uri) }) }
        // Tried again, and this time it's taken: one more copy, none twice.
        HeavyVideos.refuse = { false }; h.tap("Try again"); assertTrue(h.until(60, "1 smaller copy saved||4 smaller copies saved")); assertEquals("each copy once", 4, copies().map { it.first }.distinct().size); assertEquals(4, copies().size); h.shot("safe-tried-again"); assertTrue(h.find(if (Build.VERSION.SDK_INT >= 30) "Delete the 1 original" else "Saves") != null); log("one of four: named, kept, tried again") }

    @Test fun turnedAndLeftWhileItSaves() { val four = (11..14).map(::original); inst.runOnMainSync { SmallerRun.put(four) }; HeavyVideos.refuse = { Thread.sleep(3_500); it.item.name == "SafeTest 12.mp4" }
        page(); h.tap("Save 4 smaller copies"); Thread.sleep(1_500); h.ui.setOrientationLeft(); Thread.sleep(2_500); h.shot("safe-turned"); var busy = false; inst.runOnMainSync { busy = SmallerRun.saving }; assertTrue("still saving after the turn", busy); h.ui.setOrientationNatural(); Thread.sleep(1_500)
        // Left altogether, and opened again.
        h.open("video"); inst.runOnMainSync { busy = SmallerRun.saving }; log("left while saving: $busy"); page(); if (h.says("Save 4 smaller copies")) h.tap("Save 4 smaller copies")
        assertTrue("done", wait(60) { var b = true; inst.runOnMainSync { b = SmallerRun.saving }; !b }); Thread.sleep(1000); h.shot("safe-came-back"); assertEquals("three copies, none twice: ${copies()}", 3, copies().size); var asked = emptyList<Uri>(); inst.runOnMainSync { asked = SmallerRun.originals() }
        assertEquals(listOf(0, 2, 3).map { four[it].item.uri }, asked); assertTrue(h.says("SafeTest 12.mp4")); assertTrue(h.find("Delete the 3 originals") != null); assertTrue("all originals still there", four.all { there(it.item.uri) }) }

    /** The phone fills up while something is locked in: into an empty Vault, and into one that holds things. Nothing of it stays, and everything else still opens, also after the key is read from its file again. */
    @Test fun aFailedItemNeverCostsTheOthers() { val ctx = h.ctx; val dir = VaultStore.dir(ctx); val aside = File(ctx.cacheDir, "vault-aside"); aside.deleteRecursively(); val had = dir.listFiles().orEmpty().toList(); aside.mkdirs(); had.forEach { it.copyTo(File(aside, it.name), true); it.delete() }
        fun files() = dir.listFiles().orEmpty().map { it.name }.filter { it != ".key" }.toSet()
        fun words(n: Int) = "Something kept, number $n, ".repeat(200).toByteArray()
        try { for (spoiled in listOf(false, true)) {
            dir.listFiles().orEmpty().forEach { it.delete() }; VaultStore.forget(); assertEquals("empty, without even a key", 0, dir.list().orEmpty().size)
            fun fails(n: Int) { if (spoiled) VaultStore.spoil = { f -> f.writeBytes(ByteArray(5)) } else VaultStore.full = true; val before = files(); assertEquals("not taken for locked", null, VaultStore.lock(ctx, VaultStore.Kind.PHOTO, "gone $n", words(n), "jpg")); VaultStore.spoil = null; VaultStore.full = false; assertEquals("nothing half stays", before, files()) }
            fails(0); assertTrue("the key is kept", File(dir, ".key").exists()); assertEquals(emptySet<String>(), files())
            val kept = ArrayList<VaultStore.Item>(); for (n in 1..3) kept += VaultStore.lock(ctx, if (n == 2) VaultStore.Kind.VIDEO else VaultStore.Kind.PHOTO, "kept $n", words(n), "jpg")!!
            fails(9); fails(10); val key = File(dir, ".key").readBytes()
            VaultStore.forget()
            kept.forEachIndexed { i, it -> assertTrue("${it.title} opens", VaultStore.data(ctx, it)!!.contentEquals(words(i + 1))) }; assertEquals(3, VaultStore.all(ctx).size); assertTrue(key.contentEquals(File(dir, ".key").readBytes())); log("a failed item (${if (spoiled) "written badly" else "phone full"}): empty Vault and a Vault with 3 things, all 3 open") }
        } finally { dir.listFiles().orEmpty().forEach { it.delete() }; aside.listFiles().orEmpty().forEach { it.copyTo(File(dir, it.name), true) }; aside.deleteRecursively(); VaultStore.forget() } }

    @Test fun aHalfWrittenVaultItem() { val ctx = h.ctx; val before = VaultStore.dir(ctx).list().orEmpty().toSet(); val had = VaultStore.all(ctx).size
        val two = (1..2).map { n -> ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put("_display_name", "SafeTest photo $n.jpg"); put("mime_type", "image/jpeg") })!!.also { u -> ctx.contentResolver.openOutputStream(u)!!.use { o -> inst.context.assets.open("tools-a/person.jpg").use { it.copyTo(o) } }; put += u } }
        var n = 0; VaultStore.spoil = { f -> if (n++ == 0) f.writeBytes(f.readBytes().let { it.copyOf(it.size / 2) }) }
        val told = ArrayList<String>(); val got = runBlocking { VaultStore.take(ctx, two, { }) { i, _ -> told += i.id } }
        assertEquals("only the whole one may leave the gallery", listOf(two[1]), got.safe); assertEquals(1, got.failed); assertEquals("nothing half stays", 1, told.size); assertEquals(setOf("${told[0]}.item", "${told[0]}.blob"), VaultStore.dir(ctx).list().orEmpty().toSet() - before - ".key")
        val all = VaultStore.all(ctx); assertEquals(had + 1, all.size); assertTrue("it opens as it was", VaultStore.data(ctx, all.first { it.id == told[0] })!!.contentEquals(inst.context.assets.open("tools-a/person.jpg").use { it.readBytes() })); assertTrue(two.all { u -> ctx.contentResolver.openInputStream(u)!!.use { it.read() } >= 0 })
        VaultStore.drop(ctx, all.first { it.id == told[0] }); assertFalse(File(VaultStore.dir(ctx), "${told[0]}.blob").exists()); log("a half written one is thrown out") }
}

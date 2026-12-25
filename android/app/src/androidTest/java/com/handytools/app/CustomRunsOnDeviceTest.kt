package com.handytools.app

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.autoruns.CustomRuns
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.OwnRun
import com.handytools.app.tools.builder.Outcome
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.Schedule
import com.handytools.app.tools.builder.Step
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 25 Dec: a tool the person built, run on its own on real photos by the real steps: each result is a real, smaller photo; the same photos a
 *  second time add nothing; two new photos add exactly two. */
@RunWith(AndroidJUnit4::class)
class CustomRunsOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    private fun asset(n: String) = File(ctx.cacheDir, n).also { f -> inst.context.assets.open("tools-a/$n").use { i -> f.outputStream().use { i.copyTo(it) } } }

    @Test fun realPhotosThroughARealToolNewItemsOnly() = runBlocking {
        val tool = Chain("own-test", "Small copies", listOf(Step(Block.STRIP_LOCATION), Step(Block.SHRINK, mapOf("mb" to "0.3"))), schedule = Schedule(20, 0), ownRun = OwnRun(auto = false))
        val photos = listOf("receipt1.jpg", "person.jpg", "menu.jpg", "letter.jpg", "board.jpg").associateWith { asset(it) }
        fun items(vararg names: String) = names.map { n -> CustomRuns.Item("p:$n") make@{ d ->
            val done = ChainRunner.run(tool, Payload.Pic(BitmapFactory.decodeFile(photos.getValue(n).path), Uri.fromFile(photos.getValue(n)))) as? Outcome.Done ?: return@make null
            File(d, "$n-small.jpg").also { f -> when (val v = done.value) { is Payload.Doc -> f.writeBytes(v.bytes); is Payload.Pic -> f.outputStream().use { v.bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }; else -> return@make null } }
        } }
        val store = object : CustomRuns.Store { val m = HashMap<String, String>(); override fun get(key: String) = m[key]; override fun put(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value } }
        val ledger = CustomRuns.Ledger(store); val dir = File(ctx.cacheDir, "customrun-test").also { it.deleteRecursively() }; val kept = File(ctx.cacheDir, "customrun-kept").also { it.deleteRecursively(); it.mkdirs() }
        val save: (File) -> Pair<String, String?>? = { f -> f.copyTo(File(kept, f.name), overwrite = true); "kept" to null }
        val first = CustomRuns.run(tool.id, items("receipt1.jpg", "person.jpg", "menu.jpg"), ledger, emptySet(), auto = true, dir = dir, now = 1L, save = save)
        assertEquals(3, first.made.size); assertEquals(3, first.saved)
        for (f in kept.listFiles()!!) {
            val b = BitmapFactory.decodeFile(f.path); assertTrue("${f.name} is a real picture", b != null && b.width > 50)
            assertTrue("${f.name} is under the size asked for: ${f.length()}", f.length() <= 320_000)
        }
        assertEquals("the same photos again add nothing", 0, CustomRuns.run(tool.id, items("receipt1.jpg", "person.jpg", "menu.jpg"), ledger, emptySet(), true, dir, 2L, save).made.size)
        val two = CustomRuns.run(tool.id, items("receipt1.jpg", "person.jpg", "menu.jpg", "letter.jpg", "board.jpg"), ledger, emptySet(), true, dir, 3L, save)
        assertEquals(listOf("p:letter.jpg", "p:board.jpg"), two.made.map { it.source })
        assertEquals(5, kept.listFiles()!!.size)
    }
}

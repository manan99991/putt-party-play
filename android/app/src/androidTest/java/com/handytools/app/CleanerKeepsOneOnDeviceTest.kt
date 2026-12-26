package com.handytools.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.handytools.app.tools.power.CleanCategory
import com.handytools.app.tools.power.CleanScan
import com.handytools.app.tools.power.CleanupEngine
import com.handytools.app.tools.power.KeepOne
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/**
 * Cleaner never takes the last copy: real copies in the gallery, the page a person taps, Android's own question answered,
 * and the gallery counted afterwards (23 Dec: one tap had binned every copy). Drawn pictures only.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class CleanerKeepsOneOnDeviceTest {
    @get:Rule val rule = createEmptyComposeRule()
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private var open: ActivityScenario<*>? = null
    private val added = ArrayList<Uri>()

    private fun picture(n: Int): ByteArray {
        val b = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(40 * n, 90, 200 - 30 * n))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 200f }
        for (i in 0..6) c.drawText("$n", 60f + 70 * i, 160f + 100 * i, p)
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }
    private fun add(name: String, bytes: ByteArray) {
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/KeepOne") }
        val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
        ctx.contentResolver.openOutputStream(u)!!.use { it.write(bytes) }; added += u
    }
    /** How many are in the gallery now (the bin isn't), by the first letter of their names. */
    private fun left(): Map<Char, Int> {
        val out = HashMap<Char, Int>()
        ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE 'Pictures/KeepOne%'", null, null)!!
            .use { c -> while (c.moveToNext()) out.merge(c.getString(0)[0], 1, Int::plus) }
        return out
    }

    @Before fun fill() {
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        val a = picture(1); val b = picture(2)
        repeat(3) { add("a$it.jpg", a) }; repeat(2) { add("b$it.jpg", b) }; add("c.jpg", picture(3))
        assertEquals(mapOf('a' to 3, 'b' to 2, 'c' to 1), left())
        // The gallery writes a new picture's size down a moment after it is saved.
        val until = System.currentTimeMillis() + 20_000
        while (sizes().let { s -> s.size != 6 || s.any { it <= 0 } || s.toSet().size > 3 } && System.currentTimeMillis() < until) Thread.sleep(300)
        assertEquals("sizes " + sizes(), 3, sizes().toSet().size)
    }
    private fun sizes(): List<Long> = added.mapNotNull { u -> ctx.contentResolver.query(u, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null } }
    @After fun clear() { runCatching { open?.close() }; added.forEach { runCatching { ctx.contentResolver.delete(it, null, null) } } }

    private fun says(t: String) = rule.onAllNodesWithText(t, substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun until(ms: Long = 60_000, what: () -> Boolean) = rule.waitUntil(ms) { runCatching(what).getOrDefault(false) }
    private fun tap(t: String) { until { says(t) }; rule.onAllNodesWithText(t, substring = true, ignoreCase = true, useUnmergedTree = true).onFirst().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; rule.waitForIdle() }
    private fun allow() { val b = device.wait(Until.findObject(By.text("Allow")), 15_000); assertTrue("Android asks", b != null); Shots.save("cleaner-android-asks"); b.click(); device.waitForIdle() }
    private fun review() {
        open = ActivityScenario.launch<MainActivity>(android.content.Intent(ctx, MainActivity::class.java).putExtra("route", "cleanup"))
        tap("Scan photos"); until { says("extra copies") }
        rule.onNode(hasText("Review") and hasAnyAncestor(hasTestTag("clean-review-dupes")), useUnmergedTree = true).let { n -> runCatching { n.performScrollTo() }; n.performClick() }
        until { says("keep one of each") }
    }
    private fun trash() { rule.onNodeWithTag("clean-trash").let { n -> runCatching { n.performScrollTo() }; n.performClick() }; rule.waitForIdle() }

    @Test fun whatIsTickedForYouLeavesOneOfEach() {
        review(); assertTrue("three extra copies are ticked, not five", says("Move 3 to Trash")); Shots.save("cleaner-copies")
        trash(); allow(); until { left() == mapOf('a' to 1, 'b' to 1, 'c' to 1) }
    }
    @Test fun tickingEveryCopyAsksAndKeepsOne() {
        review(); tap("Select all"); assertTrue(says("Move 5 to Trash")); trash()
        until { says("Delete every copy?") }; Shots.save("cleaner-every-copy")
        assertEquals("nothing has gone", 6, left().values.sum())
        rule.onNode(hasText("Keep one of each") and hasAnyAncestor(hasTestTag("clean-every-copy")), useUnmergedTree = true).performClick(); rule.waitForIdle(); allow(); until { left() == mapOf('a' to 1, 'b' to 1, 'c' to 1) }
    }
    /** "Free 1 GB" takes from the same lists: it may offer the copies, never the last one. */
    @Test fun freeOneGigabyteNeverPicksTheLastCopy() {
        val scan = CleanupEngine.scan(ctx) { _, _ -> }
        val mine = CleanScan(scan.photos, scan.videos, scan.categories.map { c -> CleanCategory(c.id, c.title, c.grouped, c.items.filter { it.uri in added }) })
        assertEquals("both sets found", listOf(2, 3), mine.sets.map { it.size }.sorted())
        val all = CleanupEngine.pickBiggest(mine, Long.MAX_VALUE)
        assertTrue("no set goes whole", KeepOne.wiped(mine.sets, all).isEmpty())
        for (id in listOf("dupes", "videos", "blurry", "shots")) assertTrue("$id opens safely", KeepOne.wiped(mine.sets, mine.categories.first { it.id == id }.suggested).isEmpty())
    }
    /** Quick Sort, swiped card by card: both copies thrown away is said before they go; a picture with no copy is the person's own choice. */
    @Test fun quickSortKnowsWhenBothCopiesWouldGo() {
        val engine = com.handytools.app.tools.spaceclean.SpaceCleanerEngine
        assertEquals(listOf(added.subList(0, 3).toSet()), engine.wholeSets(ctx, added.subList(0, 3) + added[5]).map { it.toSet() })
        assertTrue(engine.wholeSets(ctx, added.subList(0, 2)).isEmpty()); assertTrue(engine.wholeSets(ctx, listOf(added[5])).isEmpty())
        open = ActivityScenario.launch<MainActivity>(android.content.Intent(ctx, MainActivity::class.java).putExtra("route", "cleanup"))
        fun there(t: String) = rule.onAllNodes(hasTestTag(t)).fetchSemanticsNodes().isNotEmpty()
        tap("Quick Sort: swipe"); until { there("quicksort-recent") }; rule.onNodeWithTag("quicksort-recent").performClick(); until { there("quicksort-delete") }; Shots.save("quicksort-card")
        repeat(20) { if (there("quicksort-delete")) { rule.onNodeWithTag("quicksort-delete").performClick(); rule.waitForIdle() } }
        until { says("Your delete pile") }; Shots.save("quicksort-pile"); rule.onNodeWithTag("quicksort-delete-pile").performClick(); until { says("Delete every copy?") }; Shots.save("quicksort-every-copy")
        assertEquals("nothing has gone", 6, left().values.sum())
        rule.onNode(hasText("Keep one of each") and hasAnyAncestor(hasTestTag("quicksort-every-copy")), useUnmergedTree = true).performClick(); rule.waitForIdle(); allow(); until { left()['a'] == 1 && left()['b'] == 1 }
    }
    /** Saved again by a messenger: other bytes, the same picture, so it's a copy. One number changed: another picture, never offered. */
    @Test fun aCopySavedAgainIsFoundAndALookAlikeIsNot() {
        fun shot(n: String, wide: Int): Bitmap { val b = Bitmap.createBitmap(wide, wide * 4 / 3, Bitmap.Config.ARGB_8888); val k = wide / 1200f; Canvas(b).apply { scale(k, k); for (y in 0 until 1600 step 40) { val p = Paint(); p.color = Color.rgb(60 + y / 12, 90 + y / 20, 200 - y / 16); drawRect(0f, y.toFloat(), 1200f, y + 40f, p) }
            val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = Color.rgb(40, 90, 50); drawCircle(300f, 1100f, 260f, p); p.color = Color.rgb(230, 200, 120); drawCircle(900f, 300f, 140f, p); p.color = Color.WHITE; p.textSize = 220f; drawText(n, 420f, 820f, p) }; return b }
        fun jpeg(b: Bitmap, q: Int) = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
        add("d1.jpg", jpeg(shot("96", 1200), 95)); add("e2.jpg", jpeg(shot("96", 1200), 70)); add("f3.jpg", jpeg(shot("41", 1200), 95)); Thread.sleep(4000)
        val mine = added.takeLast(3); val sets = CleanupEngine.scan(ctx) { _, _ -> }.sets.map { s -> s.map { it.uri } }
        assertEquals("the one saved again, and only that", listOf(mine.take(2).toSet()), sets.filter { s -> s.any { it in mine } }.map { it.toSet() })
        assertEquals("the best one is the one kept", mine[0], sets.first { mine[0] in it }.first())
        assertEquals("throwing both away is still noticed", 1, com.handytools.app.tools.spaceclean.SpaceCleanerEngine.wholeSets(ctx, mine.take(2)).size)
    }
}

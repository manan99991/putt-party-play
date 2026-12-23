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
class OldCleanerOnDeviceTest {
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
        Thread.sleep(3000); Shots.save("old-review")
    }
    private fun trash() { rule.onNodeWithTag("clean-trash").let { n -> runCatching { n.performScrollTo() }; n.performClick() }; rule.waitForIdle() }

    /** 1.0.24, as it was: Review, then Move to Trash, then Android's Allow, nothing else touched. The same rule as now: one of each is left. */
    @Test fun oneOfEachIsLeft() {
        val h = Hands(); h.open("cleanup"); Thread.sleep(4000); for (k in 0..5) if (h.says("Tap Scan to find")) { h.ui.findObject(By.textStartsWith("Scan photos"))?.visibleBounds?.let { r -> h.ui.click(r.centerX(), r.centerY()) }; Thread.sleep(3000) }; assertTrue(run { Thread.sleep(8000); h.find("Duplicate copies") != null }); Thread.sleep(2000); val d = h.find("Duplicate copies")!!; Thread.sleep(500); h.shot("old-found")
        val y = h.find("Duplicate copies")!!.visibleBounds.centerY(); h.ui.findObjects(By.textContains("Review")).minBy { kotlin.math.abs(it.visibleBounds.centerY() - y) }.click(); Thread.sleep(3000); h.shot("old-review")
        h.tap("to Trash"); allow(); Thread.sleep(4000); h.shot("old-after"); android.util.Log.i("NEWWORK", "NEWWORK| 1.0.24 left in the gallery: ${left()} of {a=3, b=2, c=1}"); h.close()
        assertEquals(mapOf('a' to 1, 'b' to 1, 'c' to 1), left())
    }
}

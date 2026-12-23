package com.handytools.app

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.tools.cutout.Cutout
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The order the cut-out goes in, with stand-ins for Google's part: a download is waited for, people never wait, and each ending is told as it is. */
@RunWith(AndroidJUnit4::class)
class CutoutOnDeviceTest {
    private val pic = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
    private class Fake(var here: Boolean, val arrives: Boolean = true, val somebody: Bitmap? = null, val subject: () -> Bitmap?) : Cutout.Parts {
        var early = false; var asked = 0; var fetched = 0
        override suspend fun here() = here
        override suspend fun fetch(progress: (Float) -> Unit): Boolean { fetched++; for (i in 1..4) { delay(20); progress(i / 4f) }; here = arrives; return arrives }
        override suspend fun subject(photo: Bitmap): Bitmap? { asked++; if (!here) early = true; return subject() }
        var crude: Bitmap? = null; override suspend fun rough(photo: Bitmap): Bitmap? = crude
        override suspend fun person(photo: Bitmap): Bitmap? = somebody
    }
    private fun run(f: Fake, p: (Float) -> Unit = {}) = runBlocking { Cutout.run(f, pic, p) }

    @Test fun aCatWaitsForTheDownloadAndIsThenCutOut() { val seen = ArrayList<Float>(); val f = Fake(here = false) { pic }; assertEquals(Cutout.Result.Cut(pic), run(f) { seen += it }); assertFalse("never tried before it had arrived", f.early); assertEquals(listOf(.25f, .5f, .75f, 1f), seen) }
    @Test fun aPersonDoesNotWait() { val f = Fake(here = false, somebody = pic) { null }; assertEquals(Cutout.Result.Cut(pic, shipped = true), run(f)); assertEquals(0, f.asked) }
    @Test fun noDownloadIsSaidSo() = assertEquals(Cutout.Result.NotDownloaded, run(Fake(here = false, arrives = false) { pic }))
    @Test fun withoutTheDownloadAPetIsRough() = assertEquals(Cutout.Result.Cut(pic, shipped = true, rough = true), run(Fake(here = false, arrives = false) { null }.also { it.crude = pic }))
    @Test fun crumbsGo() { val m = floatArrayOf(.9f, .9f, 0f, .8f,  .9f, .9f, 0f, 0f,  0f, 0f, 0f, .9f); Cutout.biggest(m, 4); assertEquals(listOf(.9f, .9f, 0f, 0f, .9f, .9f, 0f, 0f, 0f, 0f, 0f, 0f), m.toList()) }
    @Test fun nothingThereIsSaidSo() = assertEquals(Cutout.Result.Nothing, run(Fake(here = true) { null }))
    @Test fun aFaultIsNotNothing() = assertEquals(Cutout.Result.Failed, run(Fake(here = true) { error("stopped") }))
    @Test fun aFaultIsTriedAgain() { var n = 0; assertEquals(Cutout.Result.Cut(pic), run(Fake(here = true) { if (n++ == 0) error("stopped") else pic })) }
    @Test fun eachEndingHasItsOwnWords() { val said = listOf(Cutout.Result.Nothing, Cutout.Result.NotDownloaded, Cutout.Result.Failed).map { Cutout.message(it) }; assertEquals(3, said.toSet().size); assertTrue(said.none { it.isNullOrBlank() }) }

    // The page while the download is on its way: the rough one at once, progress with a time, free to leave, told when it's done.

    private val inst = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation(); private val ctx get() = inst.targetContext
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createEmptyComposeRule()
    private var open: androidx.test.core.app.ActivityScenario<*>? = null
    @org.junit.After fun shut() { runCatching { open?.close() }; Cutout.stand = null; Cutout.patience = 300_000L; inst.runOnMainSync { com.handytools.app.tools.sticker.StickerSession.reset() } }

    /** Google's part held back until the test lets it come. */
    private class Slow(val crude: Boolean = true, val comes: Boolean = true) : Cutout.Parts {
        @Volatile var part = 0f; @Volatile var go = false; private var there = false
        private fun blob(p: Bitmap, c: Int) = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).drawOval(p.width * .2f, p.height * .1f, p.width * .8f, p.height * .95f, android.graphics.Paint(1).apply { color = c }) }
        override suspend fun here() = there
        override suspend fun fetch(progress: (Float) -> Unit): Boolean { while (!go) { progress(part); delay(200) }; there = comes; return comes }
        override suspend fun subject(photo: Bitmap): Bitmap? = blob(photo, BLUE)
        override suspend fun person(photo: Bitmap): Bitmap? = null
        override suspend fun rough(photo: Bitmap): Bitmap? = if (crude) blob(photo, ORANGE) else null
        companion object { const val BLUE = 0xFF2040E0.toInt(); const val ORANGE = 0xFFE08020.toInt() }
    }
    private fun openWithCat(route: String) {
        com.handytools.app.ui.Onboarding.markSeen(ctx); runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.POST_NOTIFICATIONS) }
        val f = java.io.File(java.io.File(ctx.cacheDir, "tools-b").also { it.mkdirs() }, "cat.jpg").also { f -> inst.context.assets.open("tools-b/cat.jpg").use { i -> f.outputStream().use { i.copyTo(it) } } }
        inst.runOnMainSync { com.handytools.app.tools.sticker.StickerSession.reset(); com.handytools.app.tools.cutout.CutoutComing.forget(); com.handytools.app.tools.ToolInbox.give(ctx, route, listOf(com.handytools.app.tools.Share.address(ctx, f))) }
        open = androidx.test.core.app.ActivityScenario.launch<MainActivity>(android.content.Intent(ctx, MainActivity::class.java).putExtra("route", route))
    }
    private fun tag(t: String) = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(t), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun says(t: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun until(ms: Long = 40_000, what: () -> Boolean) = try { rule.waitUntil(ms) { runCatching(what).getOrDefault(false) } } catch (e: Throwable) { Shots.save("cut-waited"); throw e }
    private fun shot(n: String) { runCatching { rule.waitForIdle() }; Thread.sleep(900); Shots.save("cut-$n") }
    private fun middle() = com.handytools.app.tools.sticker.StickerSession.subjects.single().let { it.getPixel(it.width / 2, it.height / 2) }

    @Test fun theRoughStickerIsThereAtOnceAndTheBetterOneFollows() {
        val g = Slow(); Cutout.stand = g; openWithCat("sticker")
        until { tag("sticker-preview") }; assertEquals("the rough one, before anything has arrived", Slow.ORANGE, middle())
        until { tag("cutout-coming") }; assertTrue(says("on its way")); assertTrue("how long, not a promise", says("Usually one to two minutes")); shot("1-rough")
        g.part = 0.25f; Thread.sleep(2_500); g.part = 0.5f; until { says("About") && says("left") }; shot("2-half")
        g.go = true; until { middle() == Slow.BLUE }; until { !tag("cutout-coming") && tag("sticker-first") }; shot("3-better")
        rule.onNode(androidx.compose.ui.test.hasTestTag("sticker-first")).performClick(); until { middle() == Slow.ORANGE }
    }

    @Test fun whoeverLeftIsToldAndTheNoticeOpensThePage() {
        val g = Slow(); Cutout.stand = g; openWithCat("sticker"); until { tag("cutout-coming") }
        val dev = androidx.test.uiautomator.UiDevice.getInstance(inst); dev.pressHome(); Thread.sleep(2_000); g.go = true
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        val end = System.currentTimeMillis() + 20_000; while (System.currentTimeMillis() < end && nm.activeNotifications.none { it.id == "sticker".hashCode() }) Thread.sleep(300)
        val n = nm.activeNotifications.first { it.id == "sticker".hashCode() }; assertEquals("The better cut-out is here.", n.notification.extras.getCharSequence("android.text").toString())
        dev.openNotification(); Thread.sleep(1_500); shot("4-told"); dev.pressBack(); n.notification.contentIntent.send(); until { tag("sticker-preview") }; assertEquals(Slow.BLUE, middle()); nm.cancelAll()
    }

    @Test fun withNothingToShowItWaitsAndSaysSo() {
        val g = Slow(crude = false, comes = false); Cutout.stand = g; Cutout.patience = 0; openWithCat("sticker"); until { tag("cutout-coming") }; assertTrue(says("You can leave this page")); assertTrue("another photo can be picked meanwhile", tag("sticker-pick")); shot("5-nothing-yet")
        g.go = true; until { tag("sticker-error") }; assertTrue(says("one-time download")); assertTrue(tag("sticker-again")); shot("6-didnt-come")
    }

    @Test fun theSceneIsDrawnWithTheRoughOneAndAgainWithTheBetter() {
        val g = Slow(); Cutout.stand = g; openWithCat("scenes"); until { tag("cutout-coming") }
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("🚔 In jail"))[0].let { it.performScrollTo(); it.performClick() }; until { tag("scenes-result") }; rule.onNode(androidx.compose.ui.test.hasTestTag("cutout-coming")).performScrollTo(); shot("7-scene-rough")
        g.go = true; until { tag("scenes-first") && !tag("cutout-coming") }; rule.onNode(androidx.compose.ui.test.hasTestTag("scenes-first")).performScrollTo(); shot("8-scene-better")
    }
}

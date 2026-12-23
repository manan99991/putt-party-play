package com.handytools.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.handytools.app.tools.LookFirst
import com.handytools.app.tools.Share
import com.handytools.app.tools.ToolInbox
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunScreen
import com.handytools.app.tools.builder.Step
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The eight Play Store pictures: real results the app makes, each with things that are ours — made-up shops and letters, drawn
 * landscapes, and a face that belongs to nobody (made by a picture model). Run on its own with classes=StoreShotsTest; the
 * headlines are put above them afterwards by tools/store_slides.py. Nothing here uploads anything.
 */
@RunWith(AndroidJUnit4::class)
class StoreShotsTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation(); private val ctx: Context get() = inst.targetContext
    private val ui get() = UiDevice.getInstance(inst)
    private var open: ActivityScenario<*>? = null
    private val put = ArrayList<Uri>()

    @Before fun tidy() {
        com.handytools.app.ui.Onboarding.markSeen(ctx); LookFirst.files = emptyList(); File(ctx.filesDir, "lists").deleteRecursively()
        for (p in listOf("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "POST_NOTIFICATIONS", "CAMERA", "RECORD_AUDIO", "READ_EXTERNAL_STORAGE")) runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.$p") }
        ui.executeShellCommand("settings put global sysui_demo_allowed 1")
        for (c in listOf("enter", "clock -e hhmm 0941", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4 -e fully true -e mobile hide", "notifications -e visible false"))
            ui.executeShellCommand("am broadcast -a com.android.systemui.demo -e command $c")
    }
    @After fun away() { runCatching { open?.close() }; LookFirst.files = emptyList(); put.forEach { runCatching { ctx.contentResolver.delete(it, null, null) } }; ui.executeShellCommand("am broadcast -a com.android.systemui.demo -e command exit") }

    private fun asset(path: String): File = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, path.substringAfterLast('/')).also { f -> inst.context.assets.open(path).use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun there(t: String) = rule.onAllNodes(hasTestTag(t), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun says(t: String) = rule.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun until(ms: Long = 60_000, what: () -> Boolean) = try { rule.waitUntil(ms) { runCatching(what).getOrDefault(false) } } catch (e: Throwable) { shoot("missed-" + System.currentTimeMillis() % 100_000); throw e }
    private fun tap(tag: String) { until { there(tag) }; rule.onAllNodes(hasTestTag(tag)).onFirst().let { n -> runCatching { n.performScrollTo() }; n.performClick() }; rule.waitForIdle() }
    private fun page(route: String, vararg files: File) {
        if (files.isNotEmpty()) inst.runOnMainSync { ToolInbox.give(ctx, route, files.map { Share.address(ctx, it) }) }
        open = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra("route", route)); rule.waitForIdle()
    }
    /** Pages are drawn while the test lets them, so it keeps nudging. */
    private fun live(ms: Long) { val t = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < t) { runCatching { rule.waitForIdle() }; Thread.sleep(150) } }
    /** Full size: Google wants at least 1080 across. */
    private fun shoot(name: String) { runCatching { ui.pressBackIfKeyboard() }; live(1_500); val b = inst.uiAutomation.takeScreenshot()
        File(File(ctx.filesDir, "shots").also { it.mkdirs() }, "store-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun UiDevice.pressBackIfKeyboard() { if (executeShellCommand("dumpsys input_method").contains("mInputShown=true")) pressBack() }

    /** A drawn landscape with fine grain, as heavy as a phone's own photo. */
    private fun landscape(i: Int): Bitmap {
        val sky = listOf(0xFFFF9A5A to 0xFFFFD9A0, 0xFF4A90E2 to 0xFFCDE9FF, 0xFF3B2A6B to 0xFFE07A9B, 0xFF1FA2A6 to 0xFFD8F5E3)[i % 4]; val hill = listOf(0xFF7A3E48, 0xFF2F7D4F, 0xFF241A45, 0xFF14595B)[i % 4].toInt()
        val w = 3000; val h = 2250; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h * .75f, sky.first.toInt(), sky.second.toInt(), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        p.color = Color.argb(235, 255, 247, 220); c.drawCircle(700f + i * 420f, 700f, 190f, p)
        for (k in 0..2) { val y = 1200f + k * 260f; val part = { v: Int -> (v * (1.5f - k * 0.3f)).toInt().coerceAtMost(255) }; p.color = Color.rgb(part(Color.red(hill)), part(Color.green(hill)), part(Color.blue(hill)))
            c.drawPath(Path().apply { moveTo(0f, h.toFloat()); lineTo(0f, y); cubicTo(620f + k * 150, y - 430, 1050f, y + 220, 1600f + i * 70, y - 110); cubicTo(2150f, y - 450, 2500f, y + 110, w.toFloat(), y - 220); lineTo(w.toFloat(), h.toFloat()); close() }, p) }
        val r = java.util.Random(i.toLong()); val row = IntArray(w); for (y in 0 until h) { b.getPixels(row, 0, w, 0, y, w, 1); for (x in 0 until w) { val n = r.nextInt(7) - 3; val q = row[x]
            row[x] = Color.rgb((Color.red(q) + n).coerceIn(0, 255), (Color.green(q) + n).coerceIn(0, 255), (Color.blue(q) + n).coerceIn(0, 255)) }; b.setPixels(row, 0, w, 0, y, w, 1) }
        return b
    }
    private fun gallery(b: Bitmap, name: String) { val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg") })!!
        ctx.contentResolver.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.JPEG, 100, it) }; put += u }

    @Test fun s1FourReceiptsToExcel() {
        val u = ArrayList(listOf("harbour-cafe.jpg", "pine-hardware.png", "lakeside-books.webp", "corner-market.webp").map { Share.address(ctx, asset("receipts/$it")) })
        open = ActivityScenario.launch<MainActivity>(Intent(Intent.ACTION_SEND_MULTIPLE).setClass(ctx, MainActivity::class.java).setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u))
        until(120_000) { (0..3).all { there("receipt-row-$it") } && !there("pile-reading") }; tap("receipts-to-excel"); until { there("table-view") && says("HARBOUR CAFE") }; shoot("1-receipts")
    }
    @Test fun s2FaceEffect() {
        page("videofx", asset("store/selfie.mp4")); until { there("fx-preview-make") }; tap("fx-tab-faces"); tap("fx-funny-sunglasses"); tap("fx-preview-make"); live(3_000)
        until(180_000) { rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo)).fetchSemanticsNodes().isEmpty() }; live(2_500)
        ui.swipe(540, 700, 540, 1700, 12); shoot("2-face")
    }
    @Test fun s3SpaceFreed() {
        for (i in 0 until 4) landscape(i).let { gallery(it, "IMG_20260${i + 5}14_1${i}3205.jpg"); it.recycle() }
        page("shrinkphotos"); tap("shrink-find"); until(60_000) { there("shrink-run") }; tap("shrink-run"); until(240_000) { says("You'll get back") }; shoot("3-space")
    }
    @Test fun s4Scam() {
        page("safety"); until { says("Check it") }
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Mum, I dropped my phone and this is my new number. I need to pay a bill today, can you send \$850 in gift cards? Please don't call, my speaker is broken.")
        shoot("4-typed"); rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Check it")).onFirst().performScrollTo().performClick(); live(4_000); shoot("4-scam")
    }
    @Test fun s5CleanScan() { inst.runOnMainSync { com.handytools.app.tools.power.DocsOpenTab.tab = 1 }; page("docs", asset("tools-a/bill.jpg")); until { says("Save PDF") || says("Save as PDF") || says("Add page") }; live(8_000); shoot("5-scan") }
    @Test fun s6FindMyPhone() { page("findphone"); until { says("Turn on") }; rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Turn on")).onFirst().performClick(); live(4_000); shoot("6-find") }
    @Test fun s7BuiltTool() {
        val s = ActivityScenario.launch(androidx.activity.ComponentActivity::class.java); open = s
        val c = Chain("store-tool", "Safe to send", listOf(Step(Block.HIDE_SENSITIVE), Step(Block.SHRINK, mapOf("mb" to "2")), Step(Block.PHOTO_PDF)))
        val f = asset("tools-a/letter.jpg")
        s.onActivity { a -> androidx.core.view.WindowCompat.setDecorFitsSystemWindows(a.window, false); a.setContentView(androidx.compose.ui.platform.ComposeView(a).also { v -> v.setContent { com.handytools.app.ui.HandyTheme { UnderClock { ChainRunScreen(c, initial = Share.address(ctx, f)) {} } } } }) }
        until(120_000) { there("run-preview") }; live(4_000); shoot("7-built")
    }
    @Test fun s8HidePrivate() { page("scrubber", asset("tools-a/letter.jpg")); until(90_000) { says("Hiding") }; live(6_000); shoot("8-private") }
}

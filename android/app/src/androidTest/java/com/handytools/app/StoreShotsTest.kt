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
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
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
import kotlinx.coroutines.launch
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
        cleanBar()
    }
    /** Again after the screen's density changes: the phone then starts its status bar anew, with the real clock. */
    private fun cleanBar() {
        ui.executeShellCommand("settings put global sysui_demo_allowed 1")
        for (c in listOf("enter", "clock -e hhmm 0941", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4 -e fully true -e mobile hide", "notifications -e visible false"))
            ui.executeShellCommand("am broadcast -a com.android.systemui.demo -e command $c")
    }
    /** Side branch only: when the drawing is caught on two threads, who the other one is and what it was doing. */
    private fun who() { val was = Thread.getDefaultUncaughtExceptionHandler(); android.util.Log.i("NEWWORK", "NEWWORK|who|the test itself runs on ${Thread.currentThread().name}, id ${Thread.currentThread().id}")
        Thread.setDefaultUncaughtExceptionHandler { t, e -> val id = Regex("previousThreadId=(\\d+)").find(e.message.orEmpty())?.groupValues?.get(1)?.toLong(); val o = Thread.getAllStackTraces().entries.firstOrNull { it.key.id == id }
            android.util.Log.i("NEWWORK", "NEWWORK|who|crash on ${t.name}; the other is id $id, ${o?.key?.name}"); o?.value?.forEach { android.util.Log.i("NEWWORK", "NEWWORK|who|  $it") }; Thread.sleep(500); was?.uncaughtException(t, e) } }
    private fun rootOf(x: android.view.View): androidx.compose.ui.platform.ViewRootForTest? = x as? androidx.compose.ui.platform.ViewRootForTest ?: (x as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { rootOf(g.getChildAt(it)) } }
    /** A page whose words change all the time, read the way the pictures' test read its rows. */
    private fun busy(read: (androidx.compose.ui.semantics.SemanticsNode) -> Unit) { val s = ActivityScenario.launch(androidx.activity.ComponentActivity::class.java); open = s; s.onActivity { a -> a.setContentView(androidx.compose.ui.platform.ComposeView(a).apply { val own = androidx.compose.runtime.Recomposer(androidx.compose.ui.platform.AndroidUiDispatcher.Main); kotlinx.coroutines.CoroutineScope(androidx.compose.ui.platform.AndroidUiDispatcher.Main).launch { own.runRecomposeAndApplyChanges() }; setParentCompositionContext(own); setContent { val n = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { androidx.compose.runtime.withFrameNanos { }; n.value = n.value + 1 } }
            androidx.compose.foundation.layout.Column { for (i in 0 until 40) androidx.compose.material3.Text("row $i ${n.value}") } } }) }
        Thread.sleep(1500); var owner: androidx.compose.ui.semantics.SemanticsOwner? = null; inst.runOnMainSync { val v = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).first().findViewById<android.view.ViewGroup>(android.R.id.content); owner = rootOf(v)!!.semanticsOwner }
        val end = System.currentTimeMillis() + 60_000; var k = 0; while (System.currentTimeMillis() < end) { read(owner!!.unmergedRootSemanticsNode); k++ }; android.util.Log.i("NEWWORK", "NEWWORK|who|read $k times, $seen rows, $odd odd ends on this thread (${last}), no crash") }
    private var seen = 0L; private var odd = 0; private var last = ""
    private fun rows(n: androidx.compose.ui.semantics.SemanticsNode) { if (n.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Text)) seen++; n.children.forEach { rows(it) } }
    @Test fun yReadBeside() = busy { try { rows(it) } catch (e: Throwable) { odd++; last = e.toString().take(120) } }
    @Test fun yReadOnThePagesThread() = busy { inst.runOnMainSync { rows(it) } }
    @Before fun names() { who(); android.util.Log.i("NEWWORK", "NEWWORK|who|threads now: " + Thread.getAllStackTraces().keys.sortedBy { it.id }.joinToString { "${it.id} ${it.name}" }.take(3000)) }
    /** As in the run that crashed: the pages before it first. */
    @Test fun zAllAgainAndAgain() { for (i in 1..12) for ((n, t) in listOf<Pair<String, () -> Unit>>("found" to { s1FourReceiptsToExcel() }, "scan" to { s5CleanScan() }, "sign" to { s6SignedPdf() }, "built" to { s7BuiltTool() })) { t(); runCatching { open?.close() }; android.util.Log.i("NEWWORK", "NEWWORK|who|round $i $n fine") } }
    @Test fun zSignAgainAndAgain() { who(); for (i in 1..40) { s6SignedPdf(); repeat(10) { wholeRows(null) }; android.util.Log.i("NEWWORK", "NEWWORK|who|round $i fine"); runCatching { open?.close() } } }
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
    private fun shoot(name: String, /** The page's last line in the picture. */ last: String? = null) { runCatching { ui.pressBackIfKeyboard() }; live(1_500); val b = inst.uiAutomation.takeScreenshot()
        File(File(ctx.filesDir, "shots").also { it.mkdirs() }, "store-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        wholeRows(last)?.let { File(File(ctx.filesDir, "shots"), "store-$name.txt").writeText(it) } }
    /** Where the last whole row ends and the phone's bar begins, so the finished picture never stops in the middle of one: "2010 2274". */
    private fun wholeRows(last: String?): String? = runCatching {
        val root = rule.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = true).fetchSemanticsNodes().first(); val h = root.size.height
        val bar = androidx.core.view.ViewCompat.getRootWindowInsets((root.root as androidx.compose.ui.platform.ViewRootForTest).view)!!.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom; val end = h - bar
        val rows = ArrayList<Pair<Int, Int>>()
        fun walk(n: androidx.compose.ui.semantics.SemanticsNode) { val y = n.positionInRoot.y.toInt(); val mine = n.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Text) || n.config.contains(androidx.compose.ui.semantics.SemanticsActions.OnClick) || n.children.isEmpty()
            if (mine && n.size.height in 1 until h / 2) rows += y to y + n.size.height; n.children.forEach { walk(it) } }
        walk(root)
        // Up from the bar until no row is crossed; a tappable row is kept or left out whole.
        var cut = end; while (true) { val crossed = rows.filter { it.first < cut - 2 && it.second > cut + 2 }; if (crossed.isEmpty()) break; cut = crossed.minOf { it.first } - 8 }
        last?.let { t -> rule.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.let { cut = minOf(cut, (it.positionInRoot.y + it.size.height).toInt() + 24) } }
        if (cut < h * 0.6) null else "$cut $end"
    }.getOrNull()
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
        val u = ArrayList(listOf("store/harbor-cafe.jpg", "receipts/pine-hardware.png", "receipts/lakeside-books.webp", "receipts/corner-market.webp").map { Share.address(ctx, asset(it)) })
        open = ActivityScenario.launch<MainActivity>(Intent(Intent.ACTION_SEND_MULTIPLE).setClass(ctx, MainActivity::class.java).setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u))
        until(120_000) { (0..3).all { there("receipt-row-$it") } && !there("pile-reading") }; shoot("1-found"); tap("receipts-to-excel"); until { there("table-view") && says("HARBOR CAFE") }; shoot("1-receipts")
    }
    /** The face is AI-made (Hugging Face Space Z-Image Turbo), nobody real. */
    @Test fun s2FaceEffect() {
        page("videofx", asset("store/selfie.mp4")); until { there("fx-preview-make") }; tap("fx-tab-faces"); tap("fx-funny-sunglasses"); tap("fx-preview-make"); live(3_000)
        until(180_000) { there("fx-preview") }; live(3_000)
        repeat(2) { ui.swipe(540, 700, 540, 1900, 20) }; live(1_500); shoot("2-face")
    }
    @Test fun s3SpaceFreed() {
        for (i in 0 until 4) landscape(i).let { gallery(it, "IMG_20260${i + 5}14_1${i}3205.jpg"); it.recycle() }
        page("shrinkphotos"); tap("shrink-find"); until(60_000) { there("shrink-run") }; tap("shrink-run"); until(240_000) { says("You'll get back") }; shoot("3-space")
    }
    /** Everything a little smaller, so the whole answer is on the picture. */
    @Test fun s4Scam() = try { ui.executeShellCommand("wm density 340"); Thread.sleep(6_000); cleanBar(); Thread.sleep(2_000); scam() } finally { ui.executeShellCommand("wm density reset"); Thread.sleep(1_000) }
    private fun scam() {
        page("safety"); until { says("Check it") }
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Mom, I dropped my phone and this is my new number. I need to pay a bill today, can you send \$850 in gift cards? Please don't call, my speaker is broken.")
        shoot("4-typed"); rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Check it")).onFirst().performScrollTo().performClick(); live(4_000); shoot("4-scam", "Block")
    }
    @Test fun s5CleanScan() { inst.runOnMainSync { com.handytools.app.tools.power.DocsOpenTab.tab = 1 }; page("docs", asset("tools-a/bill.jpg")); until { says("Save PDF") || says("Save as PDF") || says("Add page") }; live(8_000); shoot("5-scan") }
/** A lease that's ours, signed where it asks, shown as the finished page. (Find my phone isn't advertised: the owner's decision of 14 December.) */
    @Test fun s6SignedPdf() {
        val f = File(File(ctx.cacheDir, "several").also { it.mkdirs() }, "Room rental agreement.pdf"); val doc = android.graphics.pdf.PdfDocument(); val pg = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 760, 1).create())
        val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 25f; isFakeBoldText = true; color = Color.BLACK }; val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14.5f; color = Color.rgb(40, 40, 48) }; var y = 78f
        pg.canvas.drawColor(Color.WHITE); pg.canvas.drawText("Room rental agreement", 52f, y, big); y += 40
        for (l in listOf("Between Lakeside Rooms and Sam Taylor", "", "The room: 12 Harbour Street, second floor, front", "From 1 February 2027 for twelve months", "Rent: 640.00 a month, on the first of each month", "Deposit: 640.00, given back within 14 days of leaving", "", "Heating, water and internet are included.", "Either side can end this with one month's notice, in writing.", "The room is handed back clean and with both keys.", "", "Both sides have read this and agree to it.")) { pg.canvas.drawText(l, 52f, y, t); y += 27 }
        pg.canvas.drawText("Signature: ______________________________        Date: ______________", 52f, y + 70, t); doc.finishPage(pg); f.outputStream().use { doc.writeTo(it) }; doc.close()
        val ink = Bitmap.createBitmap(900, 300, Bitmap.Config.ARGB_8888); Canvas(ink).drawText("Sam Taylor", 40f, 200f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 170f; color = Color.rgb(24, 40, 130); typeface = android.graphics.Typeface.create("cursive", android.graphics.Typeface.NORMAL) })
        com.handytools.app.tools.pdf.SavedSignature.save(ctx, ink)
        try { page("pdfsign", f); tap("sign-auto"); until { says("Signed 1") }; tap("sign-go"); until { says("placed") && !there("sign-go") }; live(2_500); shoot("6-sign") } finally { File(ctx.filesDir, "signature.png").delete() }
    }
    /** What was asked for, as the numbered plan to agree to: the whole page fits. */
    @Test fun s7BuiltTool() {
        inst.runOnMainSync { com.handytools.app.tools.builder.BuilderHandoff.ask = "hide the faces in my photo, make it smaller than 2 MB and turn it into a pdf" }
        page("builder"); until { there("plan-page") }; live(2_000); shoot("7-built", "Build it")
    }
/** A made-up delivery pass that holds a place: the face, the name, the address and the account number are covered, the rest is tapped back so it can be read. */
    @Test fun s8HidePrivate() {
        val f = asset("store/pass.jpg"); androidx.exifinterface.media.ExifInterface(f).apply { setLatLong(43.6150, -116.2023); saveAttributes() }
        page("scrubber", f); until(90_000) { says("Hiding") && says("This photo contains your location") }; live(6_000)
        val at = listOf(175, 255, 880, 972, 1062, 1202, 1430)
        for (y in at) { rule.onNode(hasTestTag("scrub-photo")).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * (330 / 1500f), height * (y / 1640f))) }; rule.waitForIdle() }
        live(6_000); shoot("8-private", "Share")
    }
}

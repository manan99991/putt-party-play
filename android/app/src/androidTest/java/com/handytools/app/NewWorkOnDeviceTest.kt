package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.handytools.app.tools.KeepGoing
import com.handytools.app.tools.KeptPages
import com.handytools.app.tools.LookFirst
import com.handytools.app.tools.LookFirstHost
import com.handytools.app.tools.ReadyLine
import com.handytools.app.tools.lens.LensScreen
import com.handytools.app.tools.postit.PostIt
import com.handytools.app.tools.power.BestPart
import com.handytools.app.tools.power.CodeSheet
import com.handytools.app.tools.power.CodesEngine
import com.handytools.app.tools.power.ConverterToolScreen
import com.handytools.app.tools.power.FaceToFace
import com.handytools.app.tools.power.ScrubberToolScreen
import com.handytools.app.tools.sorted.Letter
import com.handytools.app.tools.sorted.LetterStore
import com.handytools.app.tools.sorted.Letters
import com.handytools.app.tools.sorted.SortedScreen
import com.handytools.app.tools.studio.Reels
import com.handytools.app.tools.studio.VideoEffects
import com.handytools.app.ui.HandyTheme
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import kotlin.math.abs

/** The second round of 21 Dec work, driven on an emulator with made-up files and judged by what comes out. */
@RunWith(AndroidJUnit4::class)
class NewWorkOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    /** The "it's in Recently deleted" note stays up until OK is tapped, as it should: don't leave it over the next test's page. */
    @org.junit.After fun putTheNoteAway() { com.handytools.app.tools.bin.DeletedNotice.message.value = null; KeptPages.ready = null }
    private fun log(s: String) = Log.i("NEWWORK", "NEWWORK| $s")

    private fun picture(hue: Float): File {
        val b = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 16) { p.color = Color.HSVToColor(floatArrayOf((hue + i * 9f) % 360f, 0.85f, 0.95f)); c.drawRect(0f, i * 80f, 720f, (i + 1) * 80f, p) }
        return save(b)
    }
    private fun save(b: Bitmap): File = File(ctx.cacheDir, "newwork-${System.nanoTime()}.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun address(f: File): Uri = com.handytools.app.tools.Share.address(ctx, f)
    private fun clip(hue: Float): File = runBlocking { Reels.photoClip(ctx, Uri.fromFile(picture(hue))) } ?: throw AssertionError("no test clip")
    private fun page(vararg lines: String): Bitmap = Bitmap.createBitmap(900, 1300, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); c.drawColor(Color.WHITE); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 54f }
        lines.forEachIndexed { i, l -> c.drawText(l, 60f, 200f + i * 130f, p) }
    }
    private fun frame(f: File, us: Long): Bitmap = MediaMetadataRetriever().run { setDataSource(f.path); val b = getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)!!; release(); b }
    private fun seconds(f: File): Double = MediaMetadataRetriever().run { setDataSource(f.path); val d = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() / 1000.0; release(); d }
    private fun apart(a: Bitmap, b: Bitmap): Double {
        val x = Bitmap.createScaledBitmap(a, 40, 70, true); val y = Bitmap.createScaledBitmap(b, 40, 70, true); var sum = 0.0
        for (j in 0 until 70) for (i in 0 until 40) { val p = x.getPixel(i, j); val q = y.getPixel(i, j); sum += abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q)) }
        return sum / (40 * 70 * 3)
    }

    /** Answers any file picker on the page with [files], as if the person had chosen them. */
    private fun picks(vararg files: File) = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                val all = files.map(::address)
                val many = contract.javaClass.simpleName.let { it.contains("Multiple") || it == "UpTo" }
                dispatchResult(requestCode, if (many) all else all.first())
            }
        }
    }

    @Test fun aPhotoAndAVideoConvertTogetherAndFinishAfterThePageIsClosed() {
        val owner = picks(picture(20f), clip(200f))
        var open by mutableStateOf(true)
        var went = ""
        rule.setContent {
            HandyTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                Box { if (open) ConverterToolScreen(); ReadyLine { went = it; open = true } }
            } }
        }
        rule.onNodeWithText("Choose several photos or videos").performScrollTo().performClick()
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Convert").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Convert").performScrollTo().performClick()
        rule.runOnUiThread { open = false }                       // the person leaves the page straight away
        rule.waitForIdle()
        assertTrue("the job goes on without its page", KeptPages.going("converter"))
        assertTrue("and Android is asked to let it", KeepGoing.busy())
        rule.waitUntil(180_000) { !KeptPages.going("converter") }
        // A short job says nothing on Home (its line is only for long ones); coming back finds the result waiting.
        if (rule.onAllNodesWithTag("ready-line").fetchSemanticsNodes().isNotEmpty()) { rule.onNodeWithTag("ready-line").performClick(); rule.waitForIdle(); assertEquals("the line opens that tool", "converter", went) }
        else rule.runOnUiThread { open = true }
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Save all 2").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("nothing is left holding the phone awake", !KeepGoing.busy())
        rule.onNodeWithText("Save all 2").performScrollTo()
        log("mixed photo + video converted with the page closed")
        rule.runOnUiThread { open = false }
    }

    @Test fun whatWasMadeIsShownBeforeItsSharedAndCloses() {
        val f = File(ctx.cacheDir, "look.pdf")
        PdfDocument().run { val pg = startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()); pg.canvas.drawBitmap(page("Made up page"), null, android.graphics.Rect(0, 0, 595, 842), null); finishPage(pg); f.outputStream().use { writeTo(it) }; close() }
        rule.setContent { HandyTheme { LookFirstHost() } }
        rule.runOnUiThread { LookFirst.show(listOf(f, picture(10f), File(ctx.cacheDir, "missing.pdf")), "*/*") }
        rule.waitUntil(20_000) { rule.onAllNodesWithTag("look-file").fetchSemanticsNodes().size == 2 }
        rule.onNodeWithText("2 files").assertExists()
        rule.onNodeWithTag("look-share").assertExists()
        rule.onNodeWithTag("look-close").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("look-first").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun aChosenCoverIsTheFirstPictureAndTheLengthStays() {
        val a = clip(0f); val b = clip(180f)
        val joined = runBlocking { com.handytools.app.tools.studio.VideoEffects.make(ctx, Uri.fromFile(b), VideoEffects.Recipe(look = "vivid")) }!!
        val out = runBlocking { PostIt.withCover(ctx, joined, 4) } ?: throw AssertionError("the cover wasn't put on")
        val want = frame(joined, (seconds(joined) * 1e6 * 4.5 / 6).toLong())
        val d = apart(frame(out, 0), want); val other = apart(frame(out, 0), frame(a, 0))
        log("cover: first picture is $d from the chosen one, $other from another video; ${seconds(joined)}s became ${seconds(out)}s")
        assertTrue("it opens on the chosen picture ($d)", d < 25 && d < other)
        assertEquals(seconds(joined), seconds(out), 0.35)
    }

    @Test fun neonLinesAndTheNewPlacesChangeThePicture() {
        val src = clip(40f); val before = frame(src, 1_500_000)
        // The lines sit on outlines only, so they're looked for where there are some: white squares on grey.
        val squares = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(Color.rgb(60, 60, 60)); val p = Paint().apply { color = Color.rgb(170, 170, 170) }
            for (y in 0 until 6) for (x in 0 until 3) c.drawRect(60f + x * 220, 60f + y * 200, 200f + x * 220, 200f + y * 200, p) }
        val plain = runBlocking { Reels.photoClip(ctx, Uri.fromFile(save(squares))) }!!
        val lined = runBlocking { VideoEffects.make(ctx, Uri.fromFile(plain), VideoEffects.Recipe(light = "edges"), preview = true) } ?: throw AssertionError("neon edges weren't made")
        val a = Bitmap.createScaledBitmap(frame(plain, 1_500_000), 360, 640, true); val b = Bitmap.createScaledBitmap(frame(lined, 1_500_000), 360, 640, true)
        var lit = 0; var glow = 0
        for (y in 0 until 640) for (x in 0 until 360) { val p = a.getPixel(x, y); val q = b.getPixel(x, y); val d = Color.blue(q) - Color.blue(p); if (d > 60) { lit++; if (abs(Color.red(q) - Color.green(q)) > 40) glow++ } }
        log("neon edges: $lit of ${360 * 640} dots lit, $glow of them coloured")
        assertTrue("the outlines light up ($lit)", lit > 360 * 640 / 50)
        assertTrue("in colour ($glow of $lit)", glow > lit / 3)
        assertEquals(seconds(plain), seconds(lined), 0.35)
        for (r in listOf(VideoEffects.Recipe(background = "ai_tokyo"), VideoEffects.Recipe(background = "ai_beach"))) {
            val out = runBlocking { VideoEffects.make(ctx, Uri.fromFile(src), r, preview = true) } ?: throw AssertionError("${r.light} ${r.background} wasn't made")
            val d = apart(before, frame(out, 1_500_000)); log("${r.light}/${r.background}: changed by $d")
            assertTrue("${r.light} ${r.background} should show ($d)", d > 8)
            assertEquals(seconds(src), seconds(out), 0.35)
        }
    }

    @Test fun aSheetOfCodesAndAWifiCardReadBack() {
        val f = File(ctx.cacheDir, "codes.pdf")
        val codes = CodeSheet.lines((1..14).joinToString("\n") { "Table $it, https://example.com/table/$it" })
        assertEquals(14, CodeSheet.pdf(codes, "classic", f))
        val first = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            assertEquals("twelve to a page", 2, r.pageCount)
            r.openPage(0).use { p -> Bitmap.createBitmap(p.width * 3, p.height * 3, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) } }
        }
        val read = runBlocking { BarcodeScanning.getClient().process(InputImage.fromBitmap(first, 0)).await() }.mapNotNull { it.rawValue }.toSet()
        log("page one reads back ${read.size} codes")
        assertTrue("the printed codes scan (${read.size} of 12)", read.size >= 10 && read.all { it.startsWith("https://example.com/table/") })
        val payload = CodesEngine.wifiPayload("Made Up Net", "pass;word", "WPA", false)
        val card = CodeSheet.wifiCard("Made Up Net", "pass;word", payload, "Scan to join our Wi-Fi", "Network", "Password")!!
        assertTrue("the Wi-Fi card scans", runBlocking { CodeSheet.reads(card, payload) })
        assertEquals("pass;word", CodesEngine.parseWifi(payload)!!.password)
    }

    @Test fun aLetterIsReadCheckedKeptAndGoesToRecentlyDeleted() {
        LetterStore.load(ctx).forEach { LetterStore.delete(ctx, it) }
        val l = Letter(kind = "Bill", title = "Water bill", amount = "$42.10", due = LocalDate.now().plusDays(9), remindDays = 3, hour = 12, alsoOnDay = false, done = false)
        assertEquals("a letter saves and loads the same", l, Letters.from(Letters.json(l)))
        rule.setContent { HandyTheme { SortedScreen() } }
        rule.onAllNodesWithTag("letter-row").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("City Water Company\nAccount number: 88-12345\nAmount due: $42.10\nPayment due by ${LocalDate.now().plusDays(20).format(java.time.format.DateTimeFormatter.ofPattern("MMMM d, yyyy", java.util.Locale.US))}\nCall 415 555 0132")
        rule.onNodeWithText("Make sense of it").performScrollTo().performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("letter-keep").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("letter-keep").performScrollTo().performClick()
        rule.waitForIdle()
        val kept = LetterStore.load(ctx).single()
        log("kept letter: $kept")
        assertTrue("the amount was read, got ${kept.amount}", kept.amount.orEmpty().contains("42.10"))
        assertEquals(LocalDate.now().plusDays(20), kept.due)
        assertEquals(1, rule.onAllNodesWithTag("letter-row").fetchSemanticsNodes().size)
        LetterStore.delete(ctx, kept)
        assertTrue(LetterStore.load(ctx).isEmpty())
    }

    @Test fun faceToFaceShowsBothHalvesAndCloses() {
        var shut = false; var asked = ""
        rule.setContent { HandyTheme { if (!shut) FaceToFace("en", "es", "Where is the station?", "¿Dónde está la estación?", null, null, { asked = it }) { shut = true } } }
        rule.onNodeWithText("Where is the station?").assertExists()
        rule.onNodeWithText("¿Dónde está la estación?").assertExists()
        rule.onNodeWithText("Close").performClick()
        rule.waitForIdle()
        assertTrue("Close closes it", shut)
    }

    @Test fun tappingAHiddenNameShowsItAgain() {
        val owner = picks(save(page("Call Sam Carter", "415 555 0132", "at the office")))
        rule.setContent { HandyTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { ScrubberToolScreen() } } }
        rule.onNodeWithText("Pick photos").performClick()
        rule.waitUntil(60_000) { rule.onAllNodesWithTag("scrub-photo").fetchSemanticsNodes().isNotEmpty() }
        fun look(): Bitmap = rule.onNodeWithTag("scrub-photo").performScrollTo().captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        Thread.sleep(6_000); rule.waitForIdle()
        val hidden = look()
        // The phone number is on the second line: 330 of 1300 down, 220 of 900 across.
        rule.onNodeWithTag("scrub-photo").performTouchInput { click(Offset(width * 220f / 900f, height * 312f / 1300f)) }
        Thread.sleep(3_000); rule.waitForIdle()
        val shown = look()
        rule.onNodeWithTag("scrub-photo").performTouchInput { click(Offset(width * 220f / 900f, height * 312f / 1300f)) }
        Thread.sleep(3_000); rule.waitForIdle()
        val again = look()
        log("tap to show: ${apart(hidden, shown)}, tap to hide again: ${apart(hidden, again)}")
        assertTrue("a tap shows what was covered", apart(hidden, shown) > 0.3)
        assertTrue("another tap covers it again", apart(hidden, again) < 0.1)
    }

    @Test fun theBestPartIsWhereSomethingHappens() {
        val c = clip(90f)
        val part = runBlocking { BestPart.find(ctx, Uri.fromFile(c), 1.0) } ?: throw AssertionError("no part found")
        assertTrue("inside the video: $part", part.first >= 0.0 && part.second <= seconds(c) + 0.1 && part.second > part.first)
        assertEquals(8, runBlocking { BestPart.strip(ctx, Uri.fromFile(c)) }.size)
    }

    @Test fun aScannedPdfIsReadOut() {
        val f = File(ctx.cacheDir, "scan.pdf")
        PdfDocument().run { val pg = startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()); pg.canvas.drawBitmap(page("The garden opens", "every Sunday morning"), null, android.graphics.Rect(0, 0, 595, 842), null); finishPage(pg); f.outputStream().use { writeTo(it) }; close() }
        val owner = picks(f)
        rule.setContent { HandyTheme { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { LensScreen() } } }
        rule.onNodeWithTag("lens-pdf").performScrollTo().performClick()
        rule.waitUntil(60_000) { rule.onAllNodesWithText("Sunday", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun aCameraThatWontStartNeverClosesTheApp() {
        rule.runOnUiThread { com.handytools.app.ui.cameraSafely(rule.activity) { throw java.util.concurrent.ExecutionException(IllegalStateException("no camera")) }.run() }
        rule.waitForIdle()
        assertFalse("the page is still open", rule.activity.isFinishing)
    }

    @Test fun theClockIsReadableOnTheDarkThemeWhateverThePhoneIsSetTo() {
        rule.setContent { HandyTheme { androidx.compose.material3.Text("page") } }
        rule.waitForIdle()
        val dark = com.handytools.app.ui.ThemeStore.load(ctx).tokens(false).isDark
        rule.runOnUiThread { assertEquals("light icons on a dark page", !dark, androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).isAppearanceLightStatusBars) }
    }

    @Test fun pagesOpenBelowTheClockWithAWayOut() {
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val bar = ctx.resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) ctx.resources.getDimensionPixelSize(it) else 1 }
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        for (route in listOf("builder", "recentlydeleted", "planner", "video", "sorted", "settings")) {
            ctx.startActivity(android.content.Intent(ctx, MainActivity::class.java).putExtra("route", route).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
            Thread.sleep(3_000)       // the page before it has gone
            val top = (1..20).firstNotNullOfOrNull { runCatching { device.findObject(androidx.test.uiautomator.By.descContains("Back").pkg(ctx.packageName))?.visibleBounds }.getOrNull() ?: run { Thread.sleep(500); null } }
            if (route == "settings") { log("settings back button: ${top != null}"); continue }     // a tab of Home, left by the bar below
            assertTrue("$route has a close button", top != null)
            log("$route: close button at $top, clock ends at $bar")
            assertTrue("$route: the close button is below the clock", top!!.top >= bar)
        }
        device.pressHome()
    }

    @Test fun planMyDaysShopButtonOpensMapsOrTheMapsPage() {
        val sent = ArrayList<android.content.Intent>(); var hasMaps = true
        val listening = object : android.content.ContextWrapper(rule.activity) {
            override fun startActivity(intent: android.content.Intent) {
                if (!hasMaps && intent.data?.scheme == "geo") throw android.content.ActivityNotFoundException()
                sent += intent
            }
        }
        com.handytools.app.tools.untangle.UntangleSession.run { plan = null; input = "groceries: milk, eggs, bread"; startIn = 0; energy = null; detail = com.handytools.app.tools.untangle.DayPlan.Detail.BALANCED }
        rule.setContent { HandyTheme { CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides listening) { com.handytools.app.tools.untangle.UntangleScreen() } } }
        rule.onNodeWithTag("untangle-make").performScrollTo().performClick(); rule.waitForIdle()
        if (rule.onAllNodesWithText("Stores near me", substring = true).fetchSemanticsNodes().isEmpty()) rule.onAllNodesWithText("Groceries", substring = true).onFirst().performScrollTo().performClick()
        rule.onNodeWithText("Stores near me", substring = true).performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("geo:0,0?q=grocery%20store", sent.single().data.toString())
        hasMaps = false; sent.clear()
        rule.onNodeWithText("Stores near me", substring = true).performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("https://www.google.com/maps/search/grocery%20store", sent.single().data.toString())
        com.handytools.app.tools.untangle.UntangleSession.plan = null
    }
}

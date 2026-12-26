package com.handytools.app

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The nightly bug hunt on Android (25 Dec, Manan: find whole classes of bugs before he does). Only with `-e bughunt 1`.
 *  - files: every corpus file (androidTest assets/bughunt, made by .github/tools/bughunt/make-corpus.py) through the reader
 *    and through Open with and Share, reading what the page then says;
 *  - crawl: every screen, measured before and after the keyboard, the microphone, the Share sheet, the background and turning
 *    the phone (the workflow runs it again in dark mode at the biggest text: `-e pass dark-bigtext`).
 * Findings print `BUGHUNT|FAIL|` lines and a screenshot to the app's external files/bughunt/.
 */
@RunWith(AndroidJUnit4::class)
class BugHuntOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext
    private val args: Bundle get() = InstrumentationRegistry.getArguments()
    private val device: UiDevice = UiDevice.getInstance(inst)
    private val pass get() = args.getString("pass") ?: "light"
    private val shots by lazy { File(ctx.getExternalFilesDir(null), "bughunt").also { it.mkdirs() } }
    private var found = 0

    private fun fail(cls: String, where: String, why: String, shot: Boolean = true) {
        found++
        val name = "$pass-${where.take(40).replace(Regex("[^A-Za-z0-9.-]"), "_")}-$cls-$found.png"
        if (shot) runCatching { device.takeScreenshot(File(shots, name)) }
        println("BUGHUNT|FAIL|$cls|$pass · $where|${why.replace('\n', ' ')}${if (shot) "|shot=$name" else ""}")
        android.util.Log.i("BUGHUNT", "FAIL|$cls|$pass · $where|$why")
    }

    companion object {
        private val dev = listOf("""(?:\b[0-9A-Fa-f]{2}\s){6,}""", """\b0x[0-9A-Fa-f]{4,}""", """Exception\b""", """\bnull\b""", """java\.|kotlin\.|android\.""",
            """\bat [a-z]+\.[a-z]""", """%[sd@]\b""", """\{\w+\}""", """TODO|FIXME|lorem ipsum""", """^[a-z]+_[a-z_]+$""", """^[a-z]+[A-Z]\w+$""").map(::Regex)
        /** Developer text on a page; the file's own name (portrait-1080x1920.mp4 reads like 0x1920) is left out first. */
        fun developerText(s: String, fileName: String? = null): String? { val t = if (fileName.isNullOrEmpty()) s else s.replace(fileName, ""); return dev.firstOrNull { it.containsMatchIn(t) }?.pattern }
        /** Mirrors DamagedFile.KINDS by its words (this branch may run against builds before it existed). */
        val kinds = setOf("This phone can't show this kind of photo. Open it in another app, or convert it to JPG there.",
            "This phone can't play this kind of video. Open it in another app, or convert it to MP4 there.",
            "This phone can't play this kind of recording. Open it in another app, or convert it to MP3 there.")
        val damaged = Regex("(?i)damaged|corrupt|can.t be (read|opened|played)|couldn.t (open|read)|matroska|part of it is missing")
    }

    private fun screenTexts(): List<Pair<String, Rect>> =
        device.findObjects(By.pkg(ctx.packageName)).flatMap { all(it) }.mapNotNull { o -> runCatching { (o.text ?: o.contentDescription)?.takeIf { it.isNotBlank() }?.let { it to o.visibleBounds } }.getOrNull() }
    private fun all(o: UiObject2): List<UiObject2> = listOf(o) + runCatching { o.children.flatMap { all(it) } }.getOrDefault(emptyList())

    private fun <T> timed(secs: Long, work: () -> T): T? {
        val ex = Executors.newSingleThreadExecutor()
        return try { ex.submit<T> { work() }.get(secs, TimeUnit.SECONDS) } catch (e: java.util.concurrent.TimeoutException) { null } catch (e: Exception) { throw e.cause ?: e } finally { ex.shutdownNow() }
    }

    // MARK: files
    @Test fun everyCorpusFileOpensHonestly() {
        assumeTrue("bug hunt only", args.getString("bughunt") == "1")
        val assets = inst.context.assets
        val manifest = assets.open("bughunt/manifest.tsv").bufferedReader().readLines()
        val dir = File(ctx.cacheDir, "bughunt").apply { deleteRecursively(); mkdirs() }
        val wantMime = mapOf("photo" to "image/", "video" to "video/", "audio" to "audio/", "pdf" to "application/pdf")
        for ((i, l) in manifest.withIndex()) {
            val f = l.split('\t'); if (f.size < 4) continue
            val (name, family, expect, real) = f
            val file = File(dir, name)
            if (name.startsWith("huge-")) { assets.open("bughunt/h264.mp4").use { x -> file.outputStream().use { x.copyTo(it) } }; java.io.RandomAccessFile(file, "rw").use { it.setLength(600L shl 20) } }
            else if (runCatching { assets.open("bughunt/$name").use { x -> file.outputStream().use { x.copyTo(it) } } }.isFailure) { fail("corpus", name, "not in the test build", false); continue }
            val u: Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
            // the reader, as the file page uses it
            val probe = timed(30) { Triple(runCatching { com.handytools.app.tools.power.FileArrivals.mimeOf(ctx, u) }.getOrElse { "ERR $it" },
                runCatching { com.handytools.app.tools.power.fault(ctx, u) }.getOrElse { "ERR $it" },
                runCatching { com.handytools.app.tools.power.FileViewer.probe(ctx, u) }.getOrNull()) }
            if (probe == null) { fail("hang", name, "reading the file didn't finish in 30 s ($expect)", false); continue }
            val (mime, fault, meta) = probe
            println("BUGHUNT|FILE|$name|$expect|mime=$mime|fault=${fault ?: "-"}|kind=${meta?.kind}|${meta?.typeLabel}")
            val shown = listOfNotNull(meta?.typeLabel, meta?.detail, fault)
            shown.forEach { t -> developerText(t, name)?.let { fail("format", name, "developer text: “${t.take(80)}” ($it)", false) } }
            // 26 Dec: "This phone can't play this kind" is the honest answer for a whole file of a kind the phone has no reader for: not a finding.
            val honestKind = fault != null && fault in kinds
            when (expect) {
                "open", "renamed" -> {
                    if (fault != null && !honestKind) fail("format", name, "called “$fault” but it's a readable $real", false)
                    // huge-* is this test's own stand-in (an MP4 padded to the name), so its kind isn't judged.
                    if (!name.startsWith("huge-")) wantMime[family]?.let { if (!mime.startsWith(it)) fail("format", name, "seen as $mime, not $family — its tools are missing", false) }
                    if (meta?.kind == com.handytools.app.tools.power.FileViewer.Kind.BINARY) fail("format", name, "shown as raw data (BINARY) — a readable $real", false)
                }
                "empty" -> if (fault == null || !fault.contains("empty", true)) fail("bad-file", name, "an empty file wasn't called empty (${fault ?: "no fault"})", false)
            }
            // the screens: Open with (as Files sends it) for every file, Share for every other one
            val how = if (i % 2 == 0) listOf("view") else listOf("view", "send")
            for (h in how) {
                val go = if (h == "view") Intent(Intent.ACTION_VIEW).setDataAndType(u, guessMime(name))
                         else Intent(Intent.ACTION_SEND).setType(guessMime(name)).putExtra(Intent.EXTRA_STREAM, u)
                go.setPackage(ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val t0 = System.currentTimeMillis()
                ctx.startActivity(go); device.waitForIdle(8_000); Thread.sleep(2_500)
                if (device.currentPackageName != ctx.packageName) { fail("crash", "$name ($h)", "Tenzy wasn't on screen after Open with/Share — crashed or closed"); continue }
                val texts = screenTexts().map { it.first }
                texts.forEach { t -> developerText(t, name)?.let { p -> fail("format", "$name ($h)", "on screen: “${t.take(80)}” ($p)") } }
                if (expect == "open" || expect == "renamed") texts.firstOrNull { damaged.containsMatchIn(it) }?.let { fail("format", "$name ($h)", "says “${it.take(90)}” for a readable $real") }
                if (System.currentTimeMillis() - t0 > 15_000) fail("slow", "$name ($h)", "the page took over 15 s")
                device.pressHome()
            }
        }
        dir.deleteRecursively()
        assertEquals("$found file findings — see BUGHUNT|FAIL lines", 0, found)
    }
    private fun guessMime(n: String) = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(n.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    // MARK: crawl
    private fun open(route: String) {
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.waitForIdle(8_000); Thread.sleep(2_000)
    }
    private fun back() { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); device.waitForIdle(5_000); Thread.sleep(1_500) }
    private fun look(): Map<String, Pair<Int, Int>> {
        val seen = HashMap<String, Int>(); val out = HashMap<String, Pair<Int, Int>>()
        for (o in device.findObjects(By.pkg(ctx.packageName)).flatMap { all(it) }) runCatching {
            val b = o.visibleBounds; if (b.width() < 2 || b.height() < 2) return@runCatching
            val k = "${o.className}|${o.resourceName}|${(o.text ?: o.contentDescription ?: "").take(40)}"; val n = seen.merge(k, 1, Int::plus)!!
            out["$k#$n"] = b.width() to b.height()
        }
        return out
    }
    private fun compare(route: String, before: Map<String, Pair<Int, Int>>, event: String) {
        val now = look()
        val changed = before.mapNotNull { (k, s) -> now[k]?.takeIf { kotlin.math.abs(it.first - s.first) > 4 || kotlin.math.abs(it.second - s.second) > 4 }?.let { "${k.split('|').drop(1).joinToString(" ").take(40)} ${s.first}×${s.second}→${it.first}×${it.second}" } }
        if (changed.size >= 2) fail("size-change", route, "after $event ${changed.size} things changed size: ${changed.take(4).joinToString("; ")}")
    }

    private fun crawl(part: Int, of: Int) {
        assumeTrue("bug hunt only", args.getString("bughunt") == "1")
        com.handytools.app.ui.Onboarding.markSeen(ctx)
        val routes = (listOf("home") + com.handytools.app.ui.SEARCHABLE.map { it.route }).distinct()
        val mine = routes.filterIndexed { i, _ -> i % of == part }
        for (r in mine) {
            println("BUGHUNT|CRAWL|$pass|$r"); open(r)
            if (device.currentPackageName != ctx.packageName) { fail("crash", r, "crashed on open"); continue }
            val base = look(); val w = device.displayWidth
            for ((t, b) in screenTexts()) {
                developerText(t)?.let { fail("developer-text", r, "“${t.take(80)}” ($it)") }
                if (b.left < 0 || b.right > w) fail("clipped-text", r, "“${t.take(60)}” runs off the side")
            }
            if (r != "home" && device.findObject(By.desc(java.util.regex.Pattern.compile("(?i)close|back|navigate up"))) == null && device.findObject(By.text(java.util.regex.Pattern.compile("(?i)close|done|back"))) == null)
                fail("no-close", r, "no Close/Back button on this screen")
            device.findObjects(By.scrollable(true)).forEach { s -> runCatching {
                val sb = s.visibleBounds
                if (sb.height() < device.displayHeight / 2 && s.children.any { it.visibleBounds.left >= sb.right - 2 || s.className.contains("HorizontalScroll") }) fail("sideways-scroller", r, "a row that scrolls sideways at y ${sb.top}")
            } }
            device.findObject(By.clazz("android.widget.EditText"))?.let { box ->
                box.click(); Thread.sleep(800); box.text = "receipts"; Thread.sleep(1_500); device.pressBack(); Thread.sleep(500)
                device.findObject(By.clazz("android.widget.EditText"))?.let { it.click(); it.clear() }; device.pressBack(); Thread.sleep(800)
                // typing shows the "Tools that do this" panel, which legitimately changes the layout; only the keyboard-gone check matters
                if (device.currentPackageName != ctx.packageName) open(r)
            }
            device.findObject(By.desc(java.util.regex.Pattern.compile("(?i).*(microphone|dictat|voice input|speak now|say it).*")))?.let { mic ->
                mic.click(); Thread.sleep(3_000)
                if (device.currentPackageName != ctx.packageName) { device.pressBack(); Thread.sleep(800) }
                device.findObject(By.desc(java.util.regex.Pattern.compile("(?i).*(stop|done|micro).*")))?.click(); Thread.sleep(2_000)
                if (device.currentPackageName == ctx.packageName) compare(r, base, "using the microphone") else fail("crash", r, "left the app after the microphone")
            }
            (device.findObject(By.text("Share")) ?: device.findObject(By.desc("Share")))?.let { s ->
                s.click(); Thread.sleep(2_500); device.pressBack(); Thread.sleep(1_200)
                if (device.currentPackageName == ctx.packageName) compare(r, base, "opening and closing the Share sheet")
            }
            val settled = look()
            device.pressHome(); Thread.sleep(1_500); back()
            if (device.currentPackageName != ctx.packageName) fail("crash", r, "didn't come back from the background") else compare(r, settled, "going to the background and back")
            device.setOrientationLeft(); Thread.sleep(2_000)
            if (device.currentPackageName != ctx.packageName) fail("crash", r, "crashed when the phone was turned")
            device.setOrientationNatural(); Thread.sleep(2_000); device.unfreezeRotation()
            compare(r, settled, "turning the phone and back")
        }
        assertEquals("$found screen findings — see BUGHUNT|FAIL lines", 0, found)
    }
    @Test fun crawl1() = crawl(0, 4)
    @Test fun crawl2() = crawl(1, 4)
    @Test fun crawl3() = crawl(2, 4)
    @Test fun crawl4() = crawl(3, 4)
}

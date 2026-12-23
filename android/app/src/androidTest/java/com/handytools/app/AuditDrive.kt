package com.handytools.app

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.regex.Pattern

/**
 * Drives the real app by hand-written scripts (android/qa/audit/scripts), the way a person would: taps what's on the screen, answers the
 * phone's pickers with made-up files, keeps a picture and the words of each page, and keeps every file the app hands to another app.
 */
@RunWith(AndroidJUnit4::class)
class AuditDrive {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = inst.targetContext
    private val ui = UiDevice.getInstance(inst)
    private val args = InstrumentationRegistry.getArguments()
    private val name = args.getString("script", "none")
    private val part = args.getString("part", "1").toInt()
    private val out = File(ctx.filesDir, "audit/$name").also { it.mkdirs() }
    private val logFile = File(out, "log.txt")
    @Volatile private var picks: List<Uri> = emptyList()
    @Volatile private var camera: String? = null
    @Volatile private var real = false
    private var outs = 0

    private fun log(s: String) { Log.i("AUDIT", "AUDIT|$s"); synchronized(logFile) { logFile.appendText(s + "\n") } }
    private fun sh(c: String): ByteArray = ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() }

    // ---- what the app asks other apps for
    private fun typeOf(n: String) = when (n.substringAfterLast('.')) { "jpg" -> "image/jpeg"; "png" -> "image/png"; "mp4" -> "video/mp4"; "pdf" -> "application/pdf"; "txt" -> "text/plain"; "heic" -> "image/heic"; "m4a" -> "audio/mp4"; "mp3" -> "audio/mpeg"; "csv" -> "text/csv"; else -> "application/octet-stream" }
    private fun fixture(n: String): File {
        val f = File(File(ctx.filesDir, "auditin").also { it.mkdirs() }, n)
        if (!f.exists()) f.writeBytes(sh("cat /data/local/tmp/audit/fixtures/$n"))
        return f
    }
    private fun uriOf(n: String, dir: String? = null): Uri {
        val f = fixture(n); val t = typeOf(n)
        val base = when { t.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI; t.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI; else -> return FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f) }
        if (dir == null) ctx.contentResolver.query(base, arrayOf("_id"), "_display_name=?", arrayOf(n), null)?.use { if (it.moveToFirst()) return ContentUris.withAppendedId(base, it.getLong(0)) }
        val v = ContentValues().apply { put("_display_name", n); put("mime_type", t); put("relative_path", dir ?: if (t.startsWith("image/")) "DCIM/Camera" else "Movies") }
        val u = ctx.contentResolver.insert(base, v)!!; ctx.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        return u
    }
    private fun answer(i: Intent): Instrumentation.ActivityResult? {
        val a = i.action.orEmpty()
        if (i.component?.packageName == ctx.packageName || i.`package` == ctx.packageName || a.contains("REQUEST_PERMISSIONS") || real) return null
        val none = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        return when {
            a.contains("PICK_IMAGES") || a == Intent.ACTION_OPEN_DOCUMENT || a == Intent.ACTION_GET_CONTENT || a == Intent.ACTION_PICK -> {
                val many = i.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) || i.extras?.keySet()?.any { it.contains("PICK_IMAGES_MAX") } == true
                val types = i.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.joinToString()
                log("  PICKER ${a.substringAfterLast('.')} type=${i.type} $types several=$many offered=${picks.size}" + if (!many && picks.size > 1) "  <<< ONLY ONE CAN BE CHOSEN" else "")
                if (picks.isEmpty()) return none
                val r = Intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                if (many && picks.size > 1) { val c = ClipData.newUri(ctx.contentResolver, "x", picks[0]); picks.drop(1).forEach { c.addItem(ClipData.Item(it)) }; r.clipData = c } else r.data = picks[0]
                Instrumentation.ActivityResult(Activity.RESULT_OK, r)
            }
            a == Intent.ACTION_CREATE_DOCUMENT -> {
                val f = File(out, "p$part-saved-${i.getStringExtra(Intent.EXTRA_TITLE)}"); f.createNewFile(); log("  SAVE AS ${f.name} type=${i.type}")
                Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)))
            }
            a == MediaStore.ACTION_IMAGE_CAPTURE -> {
                log("  CAMERA -> $camera"); val c = camera ?: return none
                @Suppress("DEPRECATION") (i.getParcelableExtra(MediaStore.EXTRA_OUTPUT) as? Uri)?.let { to -> ctx.contentResolver.openOutputStream(to)!!.use { o -> fixture(c).inputStream().use { it.copyTo(o) } } }
                Instrumentation.ActivityResult(Activity.RESULT_OK, null)
            }
            else -> {
                @Suppress("DEPRECATION") val s = (if (a == Intent.ACTION_CHOOSER) i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) else i) ?: i
                @Suppress("DEPRECATION") val files = when (s.action) { Intent.ACTION_SEND_MULTIPLE -> s.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty(); else -> listOfNotNull(s.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri) }
                log("  OUT ${s.action} type=${s.type} data=${s.data} pkg=${s.`package` ?: s.component} files=${files.size} text=${s.getStringExtra(Intent.EXTRA_TEXT)?.take(600)}" + s.extras?.keySet()?.filter { it != Intent.EXTRA_STREAM && it != Intent.EXTRA_TEXT }?.joinToString(prefix = " extras=") { k -> k.substringAfterLast('.') + "=" + s.extras?.get(k).toString().take(80) }.orEmpty())
                files.take(12).forEach { u -> keep(u) }
                none
            }
        }
    }
    private fun keep(u: Uri, label: String = "out") {
        runCatching {
            var n = u.lastPathSegment.orEmpty().substringAfterLast('/')
            ctx.contentResolver.query(u, arrayOf("_display_name"), null, null, null)?.use { if (it.moveToFirst()) n = it.getString(0) ?: n }
            val f = File(out, "p$part-$label${++outs}-${n.replace(Regex("[^A-Za-z0-9._ -]"), "_")}"); ctx.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
            log("    FILE ${f.name} ${f.length()} bytes, type said ${ctx.contentResolver.getType(u)}"); if (f.length() > 25_000_000) f.delete()
        }.onFailure { log("    FILE COULDN'T BE READ $u $it") }
    }

    // ---- hands
    private fun pat(t: String, whole: Boolean) = Pattern.compile(if (whole) Pattern.quote(t) else ".*" + Pattern.quote(t) + ".*", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
    private fun seen(t: String, whole: Boolean): List<UiObject2> = runCatching { (ui.findObjects(By.text(pat(t, whole))) + ui.findObjects(By.desc(pat(t, whole)))).filter { o -> val b = o.visibleBounds; b.width() > 4 && b.height() > 4 } }.getOrDefault(emptyList())
    private fun any(t: String) = t.split("||").any { seen(it.trim(), true).isNotEmpty() || seen(it.trim(), false).isNotEmpty() }
    private fun mark() = runCatching { ui.findObjects(By.textContains("")).joinToString { (it.text ?: "") + it.visibleBounds.top } }.getOrDefault("")
    private fun swipe(up: Boolean) { val x = ui.displayWidth / 2; if (up) ui.swipe(x, 1750, x, 900, 24) else ui.swipe(x, 900, x, 1750, 24); Thread.sleep(500) }
    private fun find(t: String, n: Int = 0): UiObject2? {
        fun look() = (seen(t, true).ifEmpty { seen(t, false) }).sortedWith(compareBy({ it.visibleBounds.top }, { it.visibleBounds.left })).distinctBy { it.visibleBounds.toShortString() }.getOrNull(n)
        look()?.let { return it }
        for (dir in listOf(true, false)) { var last = mark(); for (k in 0 until 14) { swipe(dir); look()?.let { return it }; val now = mark(); if (now == last) break; last = now } }
        return null
    }
    private fun tap(t: String, n: Int = 0, long: Boolean = false): Boolean {
        for (alt in t.split("||")) {
            var o = find(alt.trim(), n) ?: continue
            if (runCatching { o.visibleBounds.centerY() > 2200 }.getOrDefault(false)) { ui.swipe(540, 1600, 540, 1300, 20); Thread.sleep(400); o = find(alt.trim(), n) ?: o }
            val b = o.visibleBounds; if (long) ui.swipe(b.centerX(), b.centerY(), b.centerX(), b.centerY(), 160) else ui.click(b.centerX(), b.centerY())
            return true
        }
        return false
    }
    private fun words(): String {
        val sb = StringBuilder(); val seenC = HashMap<String, Int>()
        fun walk(o: UiObject2, d: Int) {
            runCatching {
                val b = o.visibleBounds; val t = o.text?.replace("\n", " / "); val c = o.contentDescription
                val flags = (if (o.isClickable) "*" else "") + (if (!o.isEnabled) "(off)" else "") + (if (o.isSelected || o.isChecked) "(on)" else "")
                if (t != null || c != null) sb.append("  ".repeat(minOf(d, 6)) + flags + (if (o.className?.endsWith("EditText") == true) "[field] " else "") + (t ?: "") + (if (c != null) " {$c}" else "") + " @${b.left},${b.top},${b.right},${b.bottom}\n")
                if (o.className?.contains("HorizontalScroll") == true) sb.append("!! SIDEWAYS SCROLL @${b.toShortString()}\n")
                if (o.isClickable && b.top > 140 && b.bottom < 2260 && (b.width() < 100 || b.height() < 100)) sb.append("!! SMALL TARGET ${b.width()}x${b.height()} ${t ?: c ?: o.children.firstOrNull()?.let { it.text ?: it.contentDescription }}\n")
                if (o.isClickable) (t ?: c)?.let { seenC[it] = (seenC[it] ?: 0) + 1 }
                o.children.forEach { walk(it, d + 1) }
            }
        }
        val root = ui.findObjects(By.pkg(ctx.packageName).depth(0)); if (root.isEmpty()) sb.append("!! NOT IN TENZY: ${ui.currentPackageName}\n")
        root.forEach { walk(it, 0) }
        seenC.filter { it.value > 1 }.forEach { sb.append("!! TWICE ${it.key} x${it.value}\n") }
        return sb.toString()
    }
    private fun shot(n: String) {
        Thread.sleep(700); val f = File(out, "p$part-$n.jpg")
        inst.uiAutomation.takeScreenshot()?.let { b -> val s = b.copy(android.graphics.Bitmap.Config.ARGB_8888, false); f.outputStream().use { s.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) } }
        File(out, "p$part-$n.txt").writeText(words()); log("  shot $n")
    }
    private fun open(i: Intent) { i.setPackage(ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION); ctx.startActivity(i); Thread.sleep(2500) }

    @Test fun run() {
        Configurator.getInstance().setWaitForIdleTimeout(400).setWaitForSelectorTimeout(0).setActionAcknowledgmentTimeout(200)
        val mon = object : Instrumentation.ActivityMonitor() { override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? = runCatching { answer(intent) }.onFailure { log("  monitor $it") }.getOrNull() }
        inst.addMonitor(mon)
        val lines = String(sh("cat /data/local/tmp/audit/scripts/$name.txt")).split(Regex("(?m)^===.*$"))[part - 1].lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        log("===== $name part $part")
        for (l in lines) {
            val cmd = l.substringBefore(' '); val rest = l.substringAfter(' ', ""); val a = rest.split(Regex("""(?<!\|)\|(?!\|)""")).map { it.trim() }; val t0 = System.currentTimeMillis()
            log("> $l")
            runCatching {
                when (cmd) {
                    "tool" -> open(Intent(Intent.ACTION_MAIN).setClassName(ctx, "com.handytools.app.MainActivity").putExtra("route", rest))
                    "start" -> open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(ctx, "com.handytools.app.MainActivity"))
                    "sharein" -> { val u = a.drop(1).map { uriOf(it) }; open((if (u.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(u))).setType(a[0])) }
                    "sharetext" -> open(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, rest))
                    "openwith" -> uriOf(rest).let { open(Intent(Intent.ACTION_VIEW).setDataAndType(it, typeOf(rest))) }
                    "gallery" -> a.drop(1).forEach { uriOf(it, a[0]) }
                    "pick" -> picks = if (rest.isEmpty()) emptyList() else a.map { uriOf(it) }
                    "camera" -> camera = rest
                    "real" -> real = rest == "on"
                    "tap" -> if (!tap(rest)) log("  MISS nothing says '$rest'")
                    "try" -> if (tap(rest)) log("  tapped") else log("  (not there)")
                    "hold" -> if (!tap(rest, 0, true)) log("  MISS nothing says '$rest'")
                    "tapn" -> if (!tap(a[0], a[1].toInt())) log("  MISS nothing says '$rest'")
                    "at" -> { ui.click(a[0].toInt(), a[1].toInt()) }
                    "drag" -> ui.swipe(a[0].toInt(), a[1].toInt(), a[2].toInt(), a[3].toInt(), a.getOrNull(4)?.toInt() ?: 40)
                    "type" -> { val n = a[0].toInt(); var f = ui.findObjects(By.clazz("android.widget.EditText")); var k = 0; while (f.size <= n && k++ < 8) { swipe(true); f = ui.findObjects(By.clazz("android.widget.EditText")) }
                        if (f.size <= n) log("  MISS field $n (there are ${f.size})") else { f[n].click(); Thread.sleep(700); ui.findObjects(By.clazz("android.widget.EditText")).getOrNull(n)?.setText(rest.substringAfter('|').trim().replace("\\n", "\n")) } }
                    "wait", "gone" -> { val end = t0 + (a.getOrNull(1)?.toLong() ?: 20) * 1000; val want = cmd == "wait"; while (any(a[0]) != want && System.currentTimeMillis() < end) Thread.sleep(400); val ok = any(a[0]) == want
                        log("  ${if (ok) "ok" else "MISS $cmd '${a[0]}'"} after ${(System.currentTimeMillis() - t0) / 1000.0}s") }
                    "tall" -> { // why a clip can't be made tall: the same steps as VideoSteps.vertical(blurredEdges), with the reason written down
                        val src = uriOf(a[0]); val done = java.util.concurrent.CountDownLatch(1); val out = File(ctx.cacheDir, "tall.mp4"); val blur = a.getOrNull(1) != "noblur"
                        val f = kotlinx.coroutines.runBlocking { com.handytools.app.tools.builder.VideoSteps.vertical(ctx, src, blurredEdges = blur) }
                        log("  VideoSteps.vertical gave ${f?.length()} bytes")
                        InstrumentationRegistry.getInstrumentation().runOnMainSync {
                            val fx = mutableListOf<androidx.media3.common.Effect>(androidx.media3.effect.Presentation.createForAspectRatio(9f / 16f, androidx.media3.effect.Presentation.LAYOUT_STRETCH_TO_FIT))
                            if (blur) fx += androidx.media3.effect.GaussianBlurWithFrameOverlaid(24f, 1f, (9f / 16f) / (16f / 9f))
                            androidx.media3.transformer.Transformer.Builder(ctx).setVideoMimeType("video/avc").addListener(object : androidx.media3.transformer.Transformer.Listener {
                                override fun onCompleted(c: androidx.media3.transformer.Composition, r: androidx.media3.transformer.ExportResult) { log("  own try: done ${r.width}x${r.height}"); done.countDown() }
                                override fun onError(c: androidx.media3.transformer.Composition, r: androidx.media3.transformer.ExportResult, e: androidx.media3.transformer.ExportException) { log("  own try: ${e.errorCodeName}\n" + Log.getStackTraceString(e).take(2500)); done.countDown() }
                            }).build().start(androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(src)).setEffects(androidx.media3.transformer.Effects(emptyList(), fx)).build(), out.absolutePath)
                        }
                        done.await(5, java.util.concurrent.TimeUnit.MINUTES) }
                    "sleep" -> Thread.sleep((rest.toDouble() * 1000).toLong())
                    "shot" -> shot(rest)
                    "scroll" -> repeat(a.getOrNull(1)?.toInt() ?: 1) { swipe(a[0] == "down") }
                    "whole" -> { shot("$rest-1"); var last = mark(); for (k in 2..6) { ui.swipe(540, 1900, 540, 500, 60); Thread.sleep(500); val now = mark(); if (now == last) break; last = now; shot("$rest-$k") }; repeat(8) { swipe(false) } }
                    "back" -> { ui.pressBack(); Thread.sleep(700) }
                    "home" -> { ui.pressHome(); Thread.sleep(1500) }
                    "sh" -> log("  " + String(sh(rest)).trim().take(3000))
                    "font" -> { sh("settings put system font_scale $rest"); Thread.sleep(2500) }
                    "notifs" -> log(String(sh("dumpsys notification --noredact")).lines().filter { it.contains("android.title=") || it.contains("android.text=") || it.contains("android.bigText=") || it.contains("pkg=com.tenzy") }.joinToString("\n") { it.trim().take(300) }.take(4000))
                    "shade" -> { ui.openNotification(); Thread.sleep(1500) }
                    "ls" -> log("  " + File(ctx.filesDir.parentFile, rest).walkTopDown().filter { it.isFile && !it.path.contains("/audit") }.take(80).joinToString("\n  ") { it.relativeTo(ctx.filesDir.parentFile!!).path + " " + it.length() })
                    "cat" -> log("  " + File(ctx.filesDir.parentFile, rest).readText().take(4000))
                    "newest" -> { val base = when (a[0]) { "images" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI; "videos" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI; "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI; else -> MediaStore.Files.getContentUri("external") }
                        ctx.contentResolver.query(base, arrayOf("_id", "_display_name", "relative_path", "_size"), null, null, "_id DESC")?.use { c -> log("  ${c.count} in ${a[0]}"); var k = 0; while (c.moveToNext() && k++ < (a.getOrNull(1)?.toInt() ?: 1)) { log("  ${c.getString(1)} in ${c.getString(2)} ${c.getLong(3)} bytes"); keep(ContentUris.withAppendedId(base, c.getLong(0)), "kept") } } }
                    else -> log("  ?? $cmd")
                }
            }.onFailure { log("  FAILED $it") }
        }
        log("===== end $name part $part"); inst.removeMonitor(mon)
    }
}

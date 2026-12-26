package com.handytools.app

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.Assert.assertTrue
import java.io.File
import java.util.regex.Pattern

/**
 * A person's hands on the real app: opens a tool's page, answers the phone's own pickers with [offer], keeps every file the
 * app shares or saves in [got], and taps what is written on the screen. Used by the tool tests; made-up files only.
 */
class Hands : AutoCloseable {
    private val inst = InstrumentationRegistry.getInstrumentation()
    val ctx get() = inst.targetContext
    val ui: UiDevice = UiDevice.getInstance(inst)
    @Volatile var offer: List<File> = emptyList()
    /** Lets Android's own page for Tenzy really open. */ @Volatile var realSettings = false
    val got = java.util.Collections.synchronizedList(ArrayList<File>())
    val words = java.util.Collections.synchronizedList(ArrayList<String>())
    val room = File(inst.targetContext.filesDir, "hands").also { it.deleteRecursively(); it.mkdirs() }
    private fun uri(f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)

    private val watch = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(i: Intent): Instrumentation.ActivityResult? {
            val a = i.action.orEmpty()
            if (i.component?.packageName == ctx.packageName || a.contains("REQUEST_PERMISSIONS") || a.contains("INTENT_SENDER") || a.contains("CONFIRM_DEVICE_CREDENTIAL") || (realSettings && a == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)) return null
            val none = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            if (a.contains("PICK_IMAGES") || a == Intent.ACTION_OPEN_DOCUMENT || a == Intent.ACTION_GET_CONTENT || a == Intent.ACTION_PICK) {
                val u = offer.map(::uri); if (u.isEmpty()) return none
                val r = Intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (u.size > 1) r.clipData = ClipData.newUri(ctx.contentResolver, "x", u[0]).also { c -> u.drop(1).forEach { c.addItem(ClipData.Item(it)) } } else r.data = u[0]
                return Instrumentation.ActivityResult(Activity.RESULT_OK, r)
            }
            if (a == Intent.ACTION_CREATE_DOCUMENT) {
                val f = File(room, i.getStringExtra(Intent.EXTRA_TITLE) ?: "saved").also { it.createNewFile() }; got += f
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri(f)))
            }
            @Suppress("DEPRECATION") val s = (if (a == Intent.ACTION_CHOOSER) i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) else i) ?: i
            s.getStringExtra(Intent.EXTRA_TEXT)?.let { words += it }
            @Suppress("DEPRECATION") val files = if (s.action == Intent.ACTION_SEND_MULTIPLE) s.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty() else listOfNotNull(s.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            for (u in files) {
                var n = u.lastPathSegment.orEmpty().substringAfterLast('/')
                ctx.contentResolver.query(u, arrayOf("_display_name"), null, null, null)?.use { if (it.moveToFirst()) n = it.getString(0) ?: n }
                val f = File(room, "${got.size}-$n"); ctx.contentResolver.openInputStream(u)!!.use { x -> f.outputStream().use { x.copyTo(it) } }; got += f
            }
            return none
        }
    }
    init { com.handytools.app.ui.Onboarding.markSeen(ctx); inst.addMonitor(watch) }
    override fun close() { inst.removeMonitor(watch); ui.pressHome() }

    fun open(route: String) {
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); Thread.sleep(2500)
    }
    private fun pat(t: String, whole: Boolean) = Pattern.compile(if (whole) Pattern.quote(t) else ".*" + Pattern.quote(t) + ".*", Pattern.CASE_INSENSITIVE or Pattern.DOTALL)
    private fun seen(t: String, whole: Boolean): List<UiObject2> = runCatching { (ui.findObjects(By.text(pat(t, whole))) + ui.findObjects(By.desc(pat(t, whole)))).filter { it.visibleBounds.height() > 4 } }.getOrDefault(emptyList())
    fun says(t: String) = seen(t, false).isNotEmpty()
    fun until(secs: Int, t: String): Boolean { val end = System.currentTimeMillis() + secs * 1000L; while (System.currentTimeMillis() < end) { if (t.split("||").any(::says)) return true; Thread.sleep(400) }; return false }
    /** Moves the page by its edge, where no picture takes the finger. */
    fun swipe(up: Boolean) { if (up) ui.swipe(14, 1700, 14, 900, 20) else ui.swipe(14, 900, 14, 1700, 20); Thread.sleep(500) }
    fun find(t: String): UiObject2? {
        fun look() = seen(t, true).ifEmpty { seen(t, false) }.minByOrNull { it.visibleBounds.top }
        look()?.let { return it }
        for (up in listOf(true, false)) for (k in 0 until 12) { swipe(up); look()?.let { return it } }
        return null
    }
    fun tap(t: String) {
        var o: UiObject2? = null; for (a in t.split("||")) { o = find(a); if (o != null) break }
        if (o == null) { Shots.save("missing-" + t.filter { it.isLetterOrDigit() }.take(20)) }
        assertTrue("on the page: $t", o != null)
        val b = o!!.visibleBounds; ui.click(b.centerX(), b.centerY()); Thread.sleep(700)
    }
    /** Types into the [n]th box on the screen, and puts the keyboard away. */
    fun type(n: Int, s: String) {
        var f = ui.findObjects(By.clazz("android.widget.EditText")); var k = 0; while (f.size <= n && k++ < 8) { swipe(true); f = ui.findObjects(By.clazz("android.widget.EditText")) }
        assertTrue("a box to type in ($n of ${f.size})", f.size > n); f[n].text = s; Thread.sleep(500)
    }
    fun shot(n: String) { Thread.sleep(600); Shots.save(n) }
}

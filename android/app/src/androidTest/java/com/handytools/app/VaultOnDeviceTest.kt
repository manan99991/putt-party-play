package com.handytools.app

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.vault.VaultStore
import com.handytools.app.tools.vault.VaultViewer
import com.handytools.app.ui.HandyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 26 Dec: the Vault matrix on a real Android screen. One of every kind of file (made by FFmpeg on the build machine and pushed
 * to /data/local/tmp/vault, plus a PDF and text made here) is locked into the Vault, the Vault's key is dropped from memory as
 * after a relaunch, and each item is opened in Tenzy's own viewer: video/audio player, picture, PDF pages, text — or the reason
 * with Export and Tell the developer. A screenshot of each goes to files/vaultshots; every viewer must close with Close.
 */
@RunWith(AndroidJUnit4::class)
class VaultOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun log(s: String) = Log.i("VAULT", "VAULT|$s")

    private fun pdf(): ByteArray {
        val d = PdfDocument(); val p = d.startPage(PdfDocument.PageInfo.Builder(612, 792, 1).create())
        val paint = Paint().apply { textSize = 28f }
        p.canvas.drawText("INVOICE 1042", 60f, 90f, paint); paint.textSize = 16f
        p.canvas.drawText("Logo design ........ 450.00", 60f, 150f, paint); p.canvas.drawText("Total .............. 646.00", 60f, 180f, paint)
        d.finishPage(p); val o = ByteArrayOutputStream(); d.writeTo(o); d.close(); return o.toByteArray()
    }

    @Test fun everyFormatOpensAfterARelaunch() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File("/data/local/tmp/vault")
        val shots = File(ctx.filesDir, "vaultshots").apply { deleteRecursively(); mkdirs() }
        // name in /data/local/tmp/vault (or a made-here file), kind, stored ending, the viewer it must reach
        data class Case(val title: String, val kind: VaultStore.Kind, val data: ByteArray?, val ext: String, val want: String)
        fun f(n: String) = File(dir, n).takeIf { it.exists() }?.readBytes()
        val cases = listOf(
            Case("MP4 video", VaultStore.Kind.VIDEO, f("v.mp4"), "mp4", "vault-viewer-player"),
            Case("MOV video", VaultStore.Kind.VIDEO, f("v.mov"), "mov", "vault-viewer-player"),
            Case("M4V video", VaultStore.Kind.VIDEO, f("v.mp4"), "m4v", "vault-viewer-player"),
            Case("HEVC video", VaultStore.Kind.VIDEO, f("hevc.mp4"), "mp4", "vault-viewer-player"),
            Case("Video named wrong", VaultStore.Kind.VIDEO, f("v.mp4"), "bin", "vault-viewer-player"),
            Case("Video no ending", VaultStore.Kind.VIDEO, f("v.mp4"), "", "vault-viewer-player"),
            Case("M4A audio", VaultStore.Kind.DOCUMENT, f("a.m4a"), "m4a", "vault-viewer-player"),
            Case("WAV audio", VaultStore.Kind.DOCUMENT, f("a.wav"), "wav", "vault-viewer-player"),
            Case("JPG photo", VaultStore.Kind.PHOTO, f("p.jpg"), "jpg", "vault-viewer-picture"),
            Case("PNG photo", VaultStore.Kind.PHOTO, f("p.png"), "png", "vault-viewer-picture"),
            Case("Big photo", VaultStore.Kind.PHOTO, f("big.jpg"), "jpg", "vault-viewer-picture"),
            Case("PDF", VaultStore.Kind.DOCUMENT, pdf(), "pdf", "vault-viewer-doc"),
            Case("Text file", VaultStore.Kind.DOCUMENT, "Locker 42 — the spare key is under the blue pot.\nWi-Fi at the cabin: pinecone-77".toByteArray(), "", "vault-viewer-doc"),
            Case("Broken file", VaultStore.Kind.DOCUMENT, ByteArray(4096) { (it * 31 + 7).toByte() }.also { it[3] = 0 }, "xyz", "vault-viewer-failed"),
        )
        val added = cases.filter { it.data != null }.map { c -> c to VaultStore.add(ctx, c.kind, "Seed " + c.title, data = c.data, ext = c.ext) }
        cases.filter { it.data == null }.forEach { log("${it.title}: not made on this machine") }
        // As after a relaunch: the key in memory is dropped and the list is read back from disk.
        VaultStore::class.java.getDeclaredField("dataKey").apply { isAccessible = true }.set(VaultStore, null)
        val stored = VaultStore.all(ctx)

        var showing by mutableStateOf<VaultStore.Item?>(null)
        rule.setContent { HandyTheme { showing?.let { VaultViewer(it) { showing = null } } } }
        var bad = 0
        for ((n, pair) in added.withIndex()) {
            val (c, item) = pair
            val again = stored.firstOrNull { it.id == item.id }
            if (again == null) { log("FAIL ${c.title}: gone after a relaunch"); bad++; continue }
            rule.runOnIdle { showing = again }
            val ok = runCatching { rule.waitUntil(25_000) { rule.onAllNodesWithTag(c.want).fetchSemanticsNodes().isNotEmpty() } }.isSuccess
            if (!ok) {
                val other = listOf("vault-viewer-player", "vault-viewer-picture", "vault-viewer-doc", "vault-viewer-failed", "vault-viewer-opening")
                    .firstOrNull { rule.onAllNodesWithTag(it).fetchSemanticsNodes().isNotEmpty() }
                log("FAIL ${c.title}: wanted ${c.want}, got ${other ?: "nothing"}"); bad++
            }
            Thread.sleep(if (c.want == "vault-viewer-player") 3000 else 1200); rule.waitForIdle()   // the player starts and plays; pages draw
            // A failure page for a playable kind would show here: the player reports errors by swapping to it.
            if (c.want == "vault-viewer-player" && rule.onAllNodesWithTag("vault-viewer-failed").fetchSemanticsNodes().isNotEmpty()) { log("FAIL ${c.title}: the player couldn't play it"); bad++ }
            if (c.want == "vault-viewer-player") {
                val at = runCatching { rule.onNodeWithTag("vault-viewer-time").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first().toDouble() }.getOrDefault(0.0)
                log("${c.title}: playing at $at s"); if (at < 0.8) { log("FAIL ${c.title}: didn't play ($at s)"); bad++ }
                val label = runCatching { rule.onNodeWithTag("vault-viewer-time").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text } }.getOrDefault("")
                log("${c.title}: shows \"$label\""); if (label.endsWith("/ 0:00") || label.isEmpty()) { log("FAIL ${c.title}: the controls show no length (\"$label\")"); bad++ }
                if (rule.onAllNodesWithTag("vault-viewer-close").fetchSemanticsNodes().isEmpty()) { log("FAIL ${c.title}: no Close over the player"); bad++ }
            }
            InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { b ->
                File(shots, String.format("%02d-%s.png", n, c.title.replace(' ', '-'))).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            rule.onNodeWithTag("vault-viewer-close").performClick()
            val closed = runCatching { rule.waitUntil(8_000) { rule.onAllNodesWithTag("vault-viewer").fetchSemanticsNodes().isEmpty() } }.isSuccess
            if (!closed) { log("FAIL ${c.title}: Close didn't close"); bad++; rule.runOnIdle { showing = null } }
            log("${c.title}: ${if (ok) "opened" else "NOT opened"} in ${c.want}")
        }
        added.forEach { VaultStore.delete(ctx, it.second) }
        assertTrue("$bad Vault findings (see VAULT| lines)", bad == 0)
    }
}

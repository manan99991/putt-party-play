package com.handytools.app.tools.vault

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.BuildConfig
import com.handytools.app.I18n
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.SUPPORT_EMAIL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One Vault item on screen, inside Tenzy (26 Dec): a photo, a video or a recording with play controls, a PDF page by page, or
 * text — or, when it truly can't be shown, exactly why, with Export and Tell the developer. Always a Close button. The readable
 * copy is a temp file of its own, deleted when this closes (and when the Vault locks).
 */
@Composable
fun VaultViewer(item: VaultStore.Item, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var opened by remember(item.id) { mutableStateOf<VaultStore.Opened?>(null) }
    var failed by remember(item.id) { mutableStateOf<String?>(null) }
    var picture by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var pages by remember(item.id) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var pageCount by remember(item.id) { mutableStateOf(0) }
    var text by remember(item.id) { mutableStateOf<String?>(null) }
    var secs by remember(item.id) { mutableStateOf(0) }

    LaunchedEffect(item.id) {
        val o = withContext(Dispatchers.IO) { VaultStore.openFile(ctx, item) }
        opened = o
        when (o) {
            is VaultStore.Opened.Failed -> failed = o.code
            is VaultStore.Opened.Ready -> when (o.show) {
                VaultOpenLogic.Show.PICTURE -> picture = withContext(Dispatchers.IO) { decode(o.file) } ?: run { failed = "unsupported"; null }
                VaultOpenLogic.Show.PDF -> withContext(Dispatchers.IO) {
                    runCatching { ParcelFileDescriptor.open(o.file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { r ->
                        pageCount = r.pageCount
                        (0 until minOf(r.pageCount, 30)).map { i -> r.openPage(i).use { p ->
                            val w = 1200; val bmp = Bitmap.createBitmap(w, (w.toFloat() * p.height / p.width).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(AColor.WHITE); p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); bmp } }
                    } } }.getOrNull()
                }?.let { pages = it } ?: run { failed = "damaged" }
                VaultOpenLogic.Show.TEXT -> text = withContext(Dispatchers.IO) { runCatching { o.file.readBytes().let { b -> String(b, 0, minOf(b.size, 1_000_000)) } }.getOrNull() } ?: run { failed = "damaged"; null }
                VaultOpenLogic.Show.PLAYER -> {}   // the player says so itself when it can't play (onError below)
                VaultOpenLogic.Show.NONE -> failed = "unsupported"
            }
        }
    }
    LaunchedEffect(item.id) { while (opened == null) { delay(1000); secs++ } }
    DisposableEffect(item.id) { onDispose { (opened as? VaultStore.Opened.Ready)?.file?.parentFile?.deleteRecursively() } }

    fun export() {
        val f = (opened as? VaultStore.Opened.Ready)?.file ?: VaultStore.tempFile(ctx, item) ?: return
        com.handytools.app.tools.Share.file(ctx, f, android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream")
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().testTag("vault-viewer")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("vault-viewer-close")) { Icon(Icons.Outlined.Close, I18n.t("Close"), tint = Color.White) }
                Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (opened is VaultStore.Opened.Ready && failed == null) IconButton(onClick = { export() }, modifier = Modifier.testTag("vault-viewer-share")) { Icon(Icons.Outlined.Share, I18n.t("Export"), tint = Color.White) }
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val o = opened
                when {
                    failed != null -> Failure(failed!!, (opened as? VaultStore.Opened.Ready)?.ext ?: (opened as? VaultStore.Opened.Failed)?.ext ?: item.ext,
                        canExport = failed == "unsupported", onExport = { export() }, onTell = {
                            val body = VaultOpenLogic.report(item.kind.name.lowercase(), item.ext, item.bytes, failed!!, BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT)
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL?subject=" + Uri.encode("Tenzy Android ${BuildConfig.VERSION_NAME}: a Vault item didn't open") + "&body=" + Uri.encode(body))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }, onClose = onClose)
                    o == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.testTag("vault-viewer-opening")) {
                        CircularProgressIndicator(color = Color.White)
                        Text(I18n.t("Opening") + " · $secs s", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                    o is VaultStore.Opened.Ready -> when (o.show) {
                        VaultOpenLogic.Show.PICTURE -> picture?.let { Image(remember(it) { it.asImageBitmap() }, item.title, Modifier.fillMaxSize().testTag("vault-viewer-picture"), contentScale = ContentScale.Fit) }
                        VaultOpenLogic.Show.PLAYER -> AndroidView(
                            factory = { c -> VideoView(c).apply {
                                val mc = MediaController(c); mc.setAnchorView(this); setMediaController(mc)
                                setVideoPath(o.file.absolutePath)
                                setOnPreparedListener { start(); mc.show(0) }
                                setOnErrorListener { _, _, _ -> failed = "unsupported"; true }
                            } },
                            onRelease = { it.stopPlayback() },
                            modifier = Modifier.fillMaxSize().testTag("vault-viewer-player"))
                        VaultOpenLogic.Show.PDF -> LazyColumn(Modifier.fillMaxSize().testTag("vault-viewer-doc"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(pages) { p -> Image(remember(p) { p.asImageBitmap() }, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                            if (pageCount > pages.size) item { Text(I18n.f("Showing the first %d pages. Export it to see the rest.", pages.size), color = Color.White, modifier = Modifier.padding(16.dp)) }
                        }
                        VaultOpenLogic.Show.TEXT -> SelectionContainer(Modifier.fillMaxSize().testTag("vault-viewer-doc")) {
                            Text(text ?: "", color = Color.White, fontSize = 15.sp, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp))
                        }
                        VaultOpenLogic.Show.NONE -> {}
                    }
                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun Failure(code: String, ext: String, canExport: Boolean, onExport: () -> Unit, onTell: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp).testTag("vault-viewer-failed"), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.WarningAmber, null, tint = Color(0xFFF5B83D), modifier = Modifier.padding(bottom = 12.dp))
        Text(I18n.t("This one didn't open"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(why(code, ext), color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 12.dp).testTag("vault-viewer-why"))
        if (canExport) Box(Modifier.fillMaxWidth().testTag("vault-viewer-export")) { HPrimaryButton(I18n.t("Export to another app")) { onExport() } }
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("vault-viewer-tell")) { HTextButton(I18n.t("Tell the developer")) { onTell() } }
        Box(Modifier.padding(top = 4.dp).testTag("vault-viewer-close-bottom")) { HTextButton(I18n.t("Close")) { onClose() } }
    }
}

/** What a person reads for each failure code. */
fun why(code: String, ext: String): String = when (code) {
    "missing" -> I18n.t("The locked file for this item isn't on this phone any more. It may have been left out of a backup or a phone move.")
    "damaged" -> I18n.t("This file couldn't be unlocked. It may be damaged.")
    "noroom" -> I18n.t("There isn't enough free space to open it. Free some space and try again.")
    else -> I18n.f("This phone can't show this kind of file (%@) inside Tenzy. Export it to an app that opens it.", if (ext.isBlank()) I18n.t("no ending") else ".$ext")
}

/** A photo at a size the screen can hold (a full-size 48 MP photo decoded whole ran out of memory and showed nothing). */
private fun decode(f: File): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.absolutePath, o)
    if (o.outWidth <= 0) return null
    var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 2048) s *= 2
    return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
}

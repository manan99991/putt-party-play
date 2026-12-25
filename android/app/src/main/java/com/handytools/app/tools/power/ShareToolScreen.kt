package com.handytools.app.tools.power

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.handytools.app.tools.Share
import com.handytools.app.tools.sendany.LocalFileServer
import com.handytools.app.tools.shield.ScamAnalyzer
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HCompactButton
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.HandyHaptics
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.Pill
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.PreviewBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

// ------------------------------------------------------------------------------------------------
// Share & Connect — Send a file / Make QR / Scan / Wi-Fi. State is hoisted so tabs keep their work.
// ------------------------------------------------------------------------------------------------

internal class ShareSendState {
    var uri by mutableStateOf<Uri?>(null)
    var name by mutableStateOf("")
    var size by mutableLongStateOf(-1L)
    var mime by mutableStateOf("application/octet-stream")
    var thumb by mutableStateOf<Bitmap?>(null)
    var url by mutableStateOf<String?>(null)
    var qr by mutableStateOf<Bitmap?>(null)
    var phase by mutableIntStateOf(0)       // 0 idle · 1 waiting · 2 connected · 3 sending · 4 delivered
    var sent by mutableLongStateOf(0L)
    var busy by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)
    val server = arrayOfNulls<LocalFileServer>(1)
}

internal class ShareWifiState {
    var info by mutableStateOf<WifiNetInfo?>(null)
    var speed by mutableStateOf<String?>(null)
    var testing by mutableStateOf(false)
}

@Composable
fun ShareToolScreen() {
    var tab by remember { mutableIntStateOf(0) }
    val send = remember { ShareSendState() }
    val openTool = com.handytools.app.LocalOpenTool.current
    val wifi = remember { ShareWifiState() }
    DisposableEffect(Unit) { onDispose { send.server[0]?.stop(); send.server[0] = null } }
    PowerToolPage("share", listOf(com.handytools.app.I18n.t("Send a file"), "Wi-Fi"), tab, { tab = it }) {
        when (tab) {
            0 -> ShareSendPanel(send)
            // Making and reading codes is QR & Wi-Fi's job; it was here a second time.
            else -> ShareWifiPanel(wifi) { ssid -> CodesStart.ssid = ssid; openTool?.invoke("codes") }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Send a file
// ------------------------------------------------------------------------------------------------

@Composable
private fun ShareSendPanel(st: ShareSendState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    fun stop() {
        st.server[0]?.stop(); st.server[0] = null
        st.url = null; st.qr = null; st.phase = 0; st.sent = 0L
    }

    fun start(uri: Uri) {
        stop()
        st.busy = true; st.status = null; st.uri = uri; st.thumb = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                var name = "file"; var sizeB = -1L
                try {
                    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val si = c.getColumnIndex(OpenableColumns.SIZE)
                        if (c.moveToFirst()) {
                            if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni) ?: name
                            if (si >= 0 && !c.isNull(si)) sizeB = c.getLong(si)
                        }
                    }
                } catch (_: Exception) {}
                val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
                st.name = name; st.size = sizeB; st.mime = mime
                if (mime.startsWith("image/")) st.thumb = DocEngine.loadBitmap(ctx, uri, 600)
                val ip = LocalFileServer.localIpv4() ?: return@withContext false
                val server = LocalFileServer(ctx.contentResolver, uri, name, mime, sizeB)
                server.onConnected = { if (st.phase < 2) st.phase = 2 }
                server.onProgress = { sent, _ -> st.sent = sent; if (st.phase < 4) st.phase = 3 }
                server.onDelivered = { st.phase = 4; HandyHaptics.success(ctx) }
                val port = server.start()
                st.server[0] = server
                val link = "http://$ip:$port/"
                st.url = link; st.qr = ShareEngine.qr(link, 640); st.phase = 1
                true
            }
            st.busy = false
            if (!ok) st.status = "Connect to Wi-Fi first — both devices need to be on the same network. Or send it another way below."
        }
    }

    val filePicker = com.handytools.app.tools.rememberLineFiles(busy = { st.busy }) { uri -> if (uri != null) start(uri) }
    val photoPicker = com.handytools.app.tools.rememberLinePhotos(setOf(com.handytools.app.tools.builder.Kind.IMAGE, com.handytools.app.tools.builder.Kind.VIDEO), busy = { st.busy }) { uri -> if (uri != null) start(uri) }

    // Preview-first: the file being sent.
    val uri = st.uri
    if (uri == null) {
        PreviewBox(minHeight = 150.dp) {
            Text(com.handytools.app.I18n.t("Pick any file. The other device scans the code or opens the address — same Wi-Fi, no cable, no cloud."),
                color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
        }
    } else {
        HCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val t = st.thumb
                if (t != null) Image(t.asImageBitmap(), null, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                else Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Handy.palette.accentSoft), contentAlignment = Alignment.Center) {
                    Text(if (st.mime.startsWith("video/")) "🎬" else if (st.mime.startsWith("image/")) "🖼" else "📄", fontSize = 26.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(st.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (st.size > 0) LocalFileServer.prettySize(st.size) else st.mime, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HPrimaryButton(if (st.busy) "Starting…" else "📎 Choose file", Modifier.weight(1f), enabled = !st.busy) { filePicker.launch(arrayOf("*/*")) }
        HSecondaryButton("🖼 Photo", Modifier.weight(1f), enabled = !st.busy) {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }
    }

    val link = st.url
    if (link != null) {
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            st.qr?.let { Box(Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(10.dp)) { Image(it.asImageBitmap(), com.handytools.app.I18n.t("Scan to download"), Modifier.size(190.dp)) } }
            Spacer(Modifier.height(10.dp))
            Text(com.handytools.app.I18n.t("Scan on the other device, or open"), color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            SelectionContainer { Text(link, fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            Spacer(Modifier.height(10.dp))
            val frac = if (st.size > 0) (st.sent.toFloat() / st.size).coerceIn(0f, 1f) else if (st.phase == 4) 1f else 0f
            com.handytools.app.ui.ThinBar(progress = { frac }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = if (st.phase == 4) HandyColors.Success else HandyColors.Accent)
            Spacer(Modifier.height(6.dp))
            Text(
                when (st.phase) {
                    1 -> com.handytools.app.I18n.t("Waiting for the other device…")
                    2 -> com.handytools.app.I18n.t("Other device connected — tap Download there")
                    3 -> if (st.size > 0) com.handytools.app.I18n.f("Sending… %@%% · %@ of %@", (frac * 100).toInt(), LocalFileServer.prettySize(st.sent), LocalFileServer.prettySize(st.size)) else "Sending… ${LocalFileServer.prettySize(st.sent)}"
                    4 -> "✓ Delivered"
                    else -> ""
                },
                style = MaterialTheme.typography.bodyMedium, color = if (st.phase == 4) HandyColors.Success else MaterialTheme.colorScheme.onBackground
            )
        }
        Spacer(Modifier.height(12.dp))
        HSecondaryButton("Send another way") { shareSheet(ctx, uri, st.mime) }
        Spacer(Modifier.height(8.dp))
        HSecondaryButton("Stop sharing") { stop() }
    } else if (uri != null && !st.busy) {
        Spacer(Modifier.height(10.dp))
        HSecondaryButton("Send another way") { shareSheet(ctx, uri, st.mime) }
    }
    st.status?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodyMedium, color = HandyColors.Amber, modifier = Modifier.padding(top = 10.dp)) }
    if (st.phase in 1..4) {
        NoteText(com.handytools.app.I18n.t("Both phones must be on the SAME Wi-Fi. On an iPhone, Safari may warn the link “isn't private/secure” — that's normal for a direct phone-to-phone link, not an error: tap “Show IP Address” if offered, then “Continue”, then “Download file”. Nothing is uploaded."))
    }
    NoteText(com.handytools.app.I18n.t("The file goes straight from your phone, until you tap Stop or leave. Public Wi-Fi often blocks this: then use “Send another way”."))
}

/** Hand the file to the OS share sheet (AirDrop, Nearby Share, messaging, email…) — the reliable
 *  cross-platform fallback when the direct Wi-Fi link is blocked or the other phone is an iPhone. */
private fun shareSheet(ctx: Context, uri: Uri?, mime: String) {
    if (uri == null) return
    try {
        val i = Intent(Intent.ACTION_SEND).setType(mime.ifBlank { "*/*" })
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Send").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) { Toast.makeText(ctx, com.handytools.app.I18n.t("Nothing on this phone can take that file."), Toast.LENGTH_SHORT).show() }
}

// ------------------------------------------------------------------------------------------------
// Wi-Fi
// ------------------------------------------------------------------------------------------------

@Composable
private fun ShareWifiPanel(st: ShareWifiState, onShareQr: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var locGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) }
    fun refresh() { st.info = ShareEngine.netInfo(ctx) }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> locGranted = ok; refresh() }
    LaunchedEffect(Unit) { refresh() }

    Pill("Works on your phone")
    val info = st.info
    if (info == null) {
        PreviewBox(minHeight = 120.dp) { Text(com.handytools.app.I18n.t("Reading your connection…"), color = Handy.palette.textSecondary) }
    } else if (!info.connected) {
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(com.handytools.app.I18n.t("Not connected"), style = MaterialTheme.typography.titleMedium)
                Text(com.handytools.app.I18n.t("Join a Wi-Fi network and this page fills in by itself."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HCompactButton("Open Wi-Fi settings") {
                        try { ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                    }
                    HCompactButton("Refresh") { refresh() }
                }
            }
        }
    } else {
        val rows = ArrayList<Pair<String, String>>()
        rows += "Network" to (info.ssid ?: if (info.wifi) com.handytools.app.I18n.t("Connected · name hidden") else com.handytools.app.I18n.t("Mobile data"))
        info.rssi?.let { rows += "Signal" to "$it dBm · ${ShareEngine.signalLabel(it)}" }
        info.linkSpeed?.let { rows += com.handytools.app.I18n.t("Link speed") to "$it Mbps" }
        rows += "Your IP" to (info.ip ?: "—")
        rows += "Router" to (info.gateway ?: "—")
        rows += "DNS" to (info.dns ?: "—")
        rows += "Speed" to (st.speed ?: "—")
        HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                rows.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(k, color = Handy.palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(12.dp))
                        Text(v, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (info.wifi && info.ssid == null) {
            Spacer(Modifier.height(10.dp))
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(com.handytools.app.I18n.t("Network name hidden"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (locGranted) com.handytools.app.I18n.t("Android also needs Location switched on to show the Wi-Fi name. Everything else above is live.")
                        else com.handytools.app.I18n.t("Android only shows the Wi-Fi name to apps with location access. Tenzy never stores or sends your location."),
                        style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                    )
                    if (locGranted) HCompactButton("Open location settings") {
                        try { ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                    } else HCompactButton("Allow location") { locPerm.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
                }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    HPrimaryButton(if (st.testing) "Testing…" else if (st.speed == null) "⚡ Speed test" else "⚡ Speed test again", enabled = !st.testing) {
        st.testing = true; st.speed = "Testing…"
        scope.launch {
            val r = withContext(Dispatchers.IO) { ShareEngine.speedTest() }
            st.testing = false
            st.speed = r ?: "Couldn't reach the test server — check your connection."
            refresh()
        }
    }
    Spacer(Modifier.height(10.dp))
    HSecondaryButton("Share this Wi-Fi as QR") { onShareQr(info?.ssid ?: "") }
    Spacer(Modifier.height(10.dp))
    HSecondaryButton("Refresh") { refresh() }
    NoteText(com.handytools.app.I18n.t("Read from the phone's own connection info. The speed test downloads a short sample (about 8 MB) and nothing else goes anywhere."))
}

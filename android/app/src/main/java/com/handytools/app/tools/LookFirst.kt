package com.handytools.app.tools

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n
import com.handytools.app.tools.power.FilePreview
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import kotlinx.coroutines.launch
import java.io.File

/** What was made, seen in full before it's saved or shared. Any tool hands its files to [show]; the page sits over the app. */
object LookFirst {
    internal var files by mutableStateOf<List<File>>(emptyList())
    internal var mime = "*/*"
    /** The page the person is on, told by the app as it changes, and the one these files were made on. */
    internal var here by mutableStateOf<String?>(null)
    internal var from by mutableStateOf<String?>(null)
    fun show(made: List<File>, type: String) { mime = type; from = here; files = made.filter { it.exists() } }
    /** A page was opened from outside (a notification, a widget). It goes on top; the files stay and are shown again on the page they
     *  were made on. When that very page was asked for, they are put in Results instead, so nothing is in its way and nothing is lost. */
    fun outside(ctx: Context, samePage: Boolean) {
        val left = files; if (left.isEmpty()) return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { runCatching { com.handytools.app.tools.builder.RunHistory.add(ctx.applicationContext, left[0].nameWithoutExtension, left, null) } }
        if (samePage) files = emptyList()
    }
    fun show(made: File, type: String) = show(listOf(made), type)
}

@Composable
fun LookFirstHost() {
    val files = LookFirst.files
    if (files.isEmpty() || LookFirst.from != LookFirst.here) return
    val ctx = LocalContext.current
    val mime = LookFirst.mime
    var note by remember(files) { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { to ->
        if (to != null) note = if (runCatching { (ctx.contentResolver.openOutputStream(to) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { o -> files[0].inputStream().use { it.copyTo(o) } } }.isSuccess) { Handed.over(); "Saved." } else "Couldn't save it there. Use Share instead."
    }
    fun gallery(ctx: Context): Boolean {
        val kind = when { mime.startsWith("image/") -> MediaEngine.Kind.IMAGE; mime.startsWith("video/") -> MediaEngine.Kind.VIDEO; else -> MediaEngine.Kind.AUDIO }
        return files.all { MediaEngine.saveToGallery(ctx, it.name, mime, kind, file = it) != null }
    }
    val media = mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/")
    com.handytools.app.ui.SolidDialog({ LookFirst.files = emptyList() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).testTag("look-first")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (files.size == 1) I18n.t("Have a look first") else I18n.fmt("%d files", files.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                HTextButton(I18n.t("Close"), Modifier.testTag("look-close")) { LookFirst.files = emptyList() }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                files.take(30).forEach { f -> Box(Modifier.testTag("look-file")) { FilePreview(Share.address(ctx, f)) } }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                note?.let { Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (media || files.size == 1) HPrimaryButton("Save", Modifier.weight(1f).testTag("look-save")) {
                        if (media) note = if (gallery(ctx)) "Saved to your phone." else "Couldn't save it there. Use Share instead." else save.launch(files[0].name)
                    }
                    HSecondaryButton("Share", Modifier.weight(1f).testTag("look-share")) { Share.files(ctx, files, mime) }
                }
            }
        }
    }
}

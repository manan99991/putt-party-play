package com.handytools.app.tools.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.Share
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyTokens
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/**
 * Beat Reel (the iPhone's, on Android): pick or film a few clips and photos, pick the music's style and the length,
 * and Tenzy cuts a tall reel to the beat. Watch it, then share it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BeatReelScreen() {
    val ctx = LocalContext.current
    // Kept by the app, so a job carries on when this page is closed.
    val page = com.handytools.app.tools.rememberKeptPage("beatreel")
    val scope = page.scope
    val pieces = page.keep("pieces") { mutableStateListOf<ClipPiece>() }
    var style by page.keep("style") { mutableStateOf("party") }
    var title by page.keep("title") { mutableStateOf("") }
    var length by page.keep("length") { mutableStateOf<Double?>(null) }
    var working by page.keep("working") { mutableStateOf<Job?>(null) }
    var progress by page.keep("progress") { mutableStateOf(0.0) }
    var result by page.keep("result") { mutableStateOf<File?>(null) }
    page.hold { com.handytools.app.tools.KeptPage.Made(listOfNotNull(result)) }
    var error by page.keep("error") { mutableStateOf<String?>(null) }

    fun make() {
        error = null; progress = 0.0
        val uris = pieces.map { it.uri }
        working = page.long {
            val out = ReelEngine.make(ctx, uris, style, length, title = title) { p -> progress = p }
            working = null
            if (out == null) error = com.handytools.app.tools.PhoneRoom.why(ctx, ReelEngine.lastProblem ?: "The reel couldn't be made. Tap Make again — your clips and settings are kept.") else result = out
        }
    }

    PowerToolPage("beatreel") {
        val done = result
        if (done != null) {
            ResultPlayer(done, "reel-result")
            Spacer(Modifier.height(HandyTokens.Space12))
            VideoDone(done, "reel", "reel") { page.saved() }
            HTextButton(I18n.t("Change the music or length"), Modifier.fillMaxWidth()) { result = null }
            return@PowerToolPage
        }
        ClipPicker(pieces, "reel", enabled = working == null)
        if (pieces.isNotEmpty()) {
            Spacer(Modifier.height(HandyTokens.Space16))
            Text(I18n.t("The style"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(HandyTokens.Space8))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ReelStyle.all.forEach { s ->
                    Box(Modifier.testTag("reel-style-${s.id}").semantics { selected = style == s.id }) {
                        HChip("${s.emoji} ${I18n.t(s.name)}", selected = style == s.id) { style = s.id }
                    }
                }
            }
            ReelStyle.style(style).let { Text(I18n.t(it.blurb), style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(HandyTokens.Space12))
            Text(I18n.t("Title (optional)"), style = MaterialTheme.typography.titleSmall)
            androidx.compose.material3.OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().testTag("reel-title"), singleLine = true,
                placeholder = { Text(I18n.t("Summer 2026")) })
            Spacer(Modifier.height(HandyTokens.Space12))
            Text(I18n.t("Length"), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Auto" to null, "15 s" to 15.0, "30 s" to 30.0, "60 s" to 60.0).forEach { (label, s) ->
                    HChip(I18n.t(label), selected = length == s) { length = s }
                }
            }
            Spacer(Modifier.height(HandyTokens.Space16))
            if (working == null) HPrimaryButton(I18n.t("Make my reel"), Modifier.testTag("reel-make"), enabled = working == null) { make() }
            if (working != null) {
                MakingVideo("Cutting to the beat…", progress) { working?.cancel(); working = null }
            }
        }
        error?.let { Spacer(Modifier.height(HandyTokens.Space8)); Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}

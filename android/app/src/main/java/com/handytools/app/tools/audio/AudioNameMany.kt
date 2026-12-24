package com.handytools.app.tools.audio

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HTextButton

/**
 * Name My Audio for several at once (the iPhone's AudioNameMany): every file is listened to in turn and named; names and artists can
 * be changed in the list, then all are saved together. They used to wait in line, one page each.
 */
@Composable
fun AudioNameMany(files: List<Pair<Uri, String>>, again: () -> Unit) {
    class Line(val uri: Uri, val was: String) { var title by mutableStateOf(""); var artist by mutableStateOf(""); var tags by mutableStateOf<AudioTagWriter.Tags?>(null); var failed by mutableStateOf(false) }
    val ctx = LocalContext.current
    val rows = remember(files) { files.map { Line(it.first, it.second) } }
    val hear = remember { AudioJobs.state("audiotags.hear") }
    val job = remember { AudioJobs.state("audiotags.all") }
    DisposableEffect(Unit) { onDispose { hear.cancel(); hear.clear(); job.clear() } }
    LaunchedEffect(files) {
        hear.clear(); job.clear()
        AudioJobs.start(ctx, "audiotags.hear", t("Listening…"), "Name My Audio", route = "audiotags") { report, stopped ->
            rows.forEachIndexed { i, r ->
                if (stopped()) throw kotlinx.coroutines.CancellationException()
                AudioJobs.state("audiotags.hear").label = t("Listening…") + " ${i + 1} / ${rows.size}"
                try { val g = AudioNamer.guess(ctx, r.uri, r.was, {}, { report((i + it) / rows.size) }); r.title = g.tags.title; r.artist = g.tags.artist; r.tags = g.tags }
                catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { r.failed = true }
            }
            AudioJobs.Result(emptyList(), "", "Names are ready to check.")
        }
    }
    fun save() {
        val todo = rows.filter { it.tags != null }.map { it to it.tags!!.copy(title = it.title.trim().ifBlank { it.was }, artist = it.artist.trim()) }
        AudioJobs.start(ctx, "audiotags.all", t("Saving"), "Name My Audio", route = "audiotags") { report, _ ->
            val made = ArrayList<java.io.File>(); val not = ArrayList<String>()
            todo.forEachIndexed { i, (r, tags) ->
                AudioJobs.state("audiotags.all").label = t("Saving") + " ${i + 1} / ${todo.size}"
                try { made += AudioNamer.write(ctx, r.uri, tags, AudioCore.info(ctx, r.uri)?.isVideo == true) { report((i + it) / todo.size) } }
                catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { not += r.was }
            }
            if (made.isEmpty()) throw AudioCore.Failure(AudioCore.CANT_WRITE)
            AudioJobs.Result(made, mimeFor(made[0]), "Saved into the files. Play them, then keep or share them.", if (not.isEmpty()) emptyList() else listOf(t("Couldn't save") + ": " + not.joinToString(", ")), used = todo.map { AudioCore.Piece(it.first.uri) })
        }
    }
    if (hear.running) ProgressCard(hear)
    job.result?.let { ResultCard(it, "Pick other files") { again() }; return }
    rows.forEachIndexed { i, r ->
        HCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val pic = remember(r.tags) { r.tags?.cover?.let { c -> runCatching { BitmapFactory.decodeByteArray(c, 0, c.size, BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap() }.getOrNull() } }
                pic?.let { Image(it, null, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (r.tags != null) {
                        OutlinedTextField(r.title, { r.title = it }, Modifier.fillMaxWidth().testTag("namer-name-$i"), label = { Text(t("Name")) }, singleLine = true, enabled = !job.running)
                        OutlinedTextField(r.artist, { r.artist = it }, Modifier.fillMaxWidth(), label = { Text(t("Artist")) }, singleLine = true, enabled = !job.running)
                    } else Caption(t(if (r.failed) "Couldn't read this one" else "Waiting"))
                    Caption(r.was)
                }
            }
        }
    }
    job.error?.let { ErrorLine(it) }
    val ready = rows.count { it.tags != null }
    if (job.running) ProgressCard(job) else if (ready > 0 && !hear.running) HPrimaryButton(I18n.f("Save all %d with these names", ready), Modifier.testTag("namer-save-all")) { save() }
    HTextButton(t("Pick other files")) { hear.cancel(); again() }
}

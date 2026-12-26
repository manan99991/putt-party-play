package com.handytools.app.tools.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.TextUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n.t
import com.handytools.app.tools.ai.OnDeviceAI
import com.handytools.app.tools.power.FileTranscriber
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * "Name my audio" on Android (the iPhone's AudioNamer, without Shazam — nothing leaves the phone): what's said in the
 * first minute and a half names it (the phone's own model writes a short title when it has one, otherwise the opening
 * words), else the day it was made; every recording gets a cover drawn from its own sound. You can change any of it.
 */
object AudioNamer {
    enum class Source { WORDS, EXISTING, DATE }
    data class Guess(val tags: AudioTagWriter.Tags, val source: Source, val heard: String = "", val bars: FloatArray = FloatArray(0),
                     val file: Pair<Uri, String>? = null)

    fun dayLine(d: Date): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(d)
    fun albumName(d: Date): String = t("Recordings") + " · " + SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(d)

    private fun existing(ctx: Context, uri: Uri): Triple<AudioTagWriter.Tags, Date?, Boolean> {
        val m = MediaMetadataRetriever()
        return try {
            m.setDataSource(ctx, uri)
            val tags = AudioTagWriter.Tags(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: "",
                m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "", m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "",
                m.embeddedPicture)
            val date = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.let { s ->
                AudioMath.madeOn(s)
            }
            Triple(tags, date, m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes")
        } catch (_: Exception) { Triple(AudioTagWriter.Tags(), null, false) } finally { runCatching { m.release() } }
    }

    /** The words in the first 90 seconds, read on the phone. "" when the phone can't (Android 12 or older) or nothing was said. */
    suspend fun firstWords(ctx: Context, uri: Uri): String {
        if (!FileTranscriber.isSupported(ctx)) return ""
        val clip = File(ctx.cacheDir, "namer-${System.nanoTime()}.wav")
        return try {
            withContext(Dispatchers.Default) {
                AudioCore.render(ctx, listOf(AudioCore.Piece(uri, 0.0, 90.0)), clip, AudioMath.Format.WAV, channels = 1, rate = 16_000)
            }
            FileTranscriber.transcribe(ctx, clip, 90_000)?.trim() ?: ""
        } catch (_: Exception) { "" } finally { clip.delete() }
    }

    suspend fun titleFromWords(words: String): String {
        val ai = OnDeviceAI.ask("You name audio recordings. Reply with only a title of 2 to 6 words saying what the recording is about, like 'Plumber quote for kitchen sink' or 'Team standup about launch'. No quotes, no date.",
            words.take(1500), 20_000)
        val clean = ai?.trim('"', '\'', '“', '”', '.', '\n', ' ')?.lines()?.firstOrNull()?.trim() ?: ""
        if (clean.split(' ').size in 2..8) return clean
        return AudioMath.openingWords(words)
    }

    suspend fun guess(ctx: Context, uri: Uri, fileName: String, step: (String) -> Unit, progress: (Float) -> Unit): Guess {
        val (old, made, _) = withContext(Dispatchers.IO) { existing(ctx, uri) }
        val day = made ?: Date()
        val analysis = withContext(Dispatchers.Default) { AudioCore.analyze(ctx, uri) { progress(it * 0.3f) } } ?: throw AudioCore.Failure(AudioCore.NO_AUDIO)
        val bars = analysis.bars(48)
        // A song or a file that already has a real name keeps it (only the cover is filled in).
        if (old.title.isNotBlank() && !AudioMath.looksMachineMade(old.title) && old.artist.isNotBlank()) {
            val tags = old.copy(album = old.album.ifBlank { albumName(day) }, cover = old.cover ?: cover(old.title, old.artist, bars))
            progress(1f)
            return Guess(tags, Source.EXISTING, bars = bars)
        }
        step(t("Listening to what's said…"))
        val words = firstWords(ctx, uri)
        progress(0.85f)
        if (words.split(' ').count { it.isNotBlank() } >= 5) {
            val title = titleFromWords(words)
            progress(1f)
            return Guess(AudioTagWriter.Tags(title, old.artist.ifBlank { t("Voice recording") }, old.album.ifBlank { albumName(day) },
                cover(title, dayLine(day), bars)), Source.WORDS, words, bars)
        }
        val raw = old.title.ifBlank { fileName }
        val title = if (AudioMath.looksMachineMade(raw)) t("Recording") + " · " + dayLine(day) else raw
        progress(1f)
        return Guess(AudioTagWriter.Tags(title, old.artist.ifBlank { t("Recording") }, old.album.ifBlank { albumName(day) },
            old.cover ?: cover(title, dayLine(day), bars)), Source.DATE, bars = bars)
    }

    private val palettes = listOf(0xFF8B5CF6 to 0xFF4C1D95, 0xFFEA580C to 0xFF9A3412, 0xFF0EA5E9 to 0xFF1E3A8A,
        0xFF10B981 to 0xFF064E3B, 0xFFE11D48 to 0xFF7F1D1D, 0xFFF59E0B to 0xFFB45309)

    /** A 1000 px square cover: a two-tone gradient picked from the title, the recording's own waveform, and the title in large type. */
    fun cover(title: String, subtitle: String, bars: FloatArray, shift: Int = 0): ByteArray {
        val side = 1000
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val (a, b) = palettes[(abs(title.hashCode()) + shift) % palettes.size]
        c.drawRect(0f, 0f, side.toFloat(), side.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, side.toFloat(), side.toFloat(), a.toInt(), b.toInt(), Shader.TileMode.CLAMP) })
        val shown = if (bars.isEmpty()) FloatArray(48) { (0.3 + 0.5 * abs(sin(it * 0.7))).toFloat() } else bars
        val step = (side - 160f) / shown.size
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD9FFFFFF.toInt() }
        for (i in shown.indices) {
            val h = max(10f, shown[i] * 300f)
            val x = 80 + i * step + step * 0.2f
            c.drawRoundRect(RectF(x, 430 - h / 2, x + step * 0.6f, 430 + h / 2), step * 0.3f, step * 0.3f, p)
        }
        val tp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 78f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        c.drawText(TextUtils.ellipsize(title, tp, side - 160f, TextUtils.TruncateAt.END).toString(), 80f, 760f, tp)
        val sp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = 40f }
        c.drawText(TextUtils.ellipsize(subtitle, sp, side - 160f, TextUtils.TruncateAt.END).toString(), 80f, 840f, sp)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 88, out); bmp.recycle()
        return out.toByteArray()
    }

    /** A photo picked for the cover, as a square JPEG no bigger than 1000 px. */
    fun coverFromPhoto(ctx: Context, uri: Uri): ByteArray? = runCatching {
        // Robust decode so a valid PNG/JPG/WebP/HEIC cover never dead-ends; SafeBitmap bounds the size
        // (longest edge ~2000) and orients it, then we crop a centred square.
        val src = com.handytools.app.SafeBitmap.decode(ctx, uri, 2000) ?: return null
        val s = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - s) / 2, (src.height - s) / 2, s, s)
        val scaled = Bitmap.createScaledBitmap(sq, minOf(1000, s), minOf(1000, s), true)
        val out = ByteArrayOutputStream(); scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        out.toByteArray()
    }.getOrNull()

    /** Writes [tags] into a copy of [uri]: MP3 keeps its sound untouched, M4A is re-wrapped, anything else becomes M4A first. */
    fun write(ctx: Context, uri: Uri, tags: AudioTagWriter.Tags, isVideo: Boolean, progress: (Float) -> Unit): File {
        val ext = (uri.path ?: "").substringAfterLast('.', "").lowercase()
        val name = AudioMath.safeName(if (tags.artist.isBlank() || tags.artist == t("Voice recording") || tags.artist == t("Recording")) tags.title else tags.artist + " - " + tags.title)
        val size = AudioCore.sizeOf(ctx, uri)
        if (size > 300_000_000) throw AudioCore.Failure("That file is too big to name here. Shrink it first with Compress Audio.")
        if (ext == "mp3" && !isVideo) {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw AudioCore.Failure(AudioCore.CANT_READ)
            val out = AudioCore.outFile(ctx, name, "mp3"); out.writeBytes(AudioTagWriter.retagMp3(bytes, tags)); progress(1f); return out
        }
        if (ext in setOf("m4a", "m4b", "mp4", "aac") && !isVideo) {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw AudioCore.Failure(AudioCore.CANT_READ)
            AudioTagWriter.retagMp4(bytes, tags)?.let { val out = AudioCore.outFile(ctx, name, "m4a"); out.writeBytes(it); progress(1f); return out }
        }
        // WAV, OGG, FLAC, a video… carry no standard tags: made into M4A first (same quality as Audio Convert), then named.
        val tmp = File(ctx.cacheDir, "namer-${System.nanoTime()}.m4a")
        try {
            AudioCore.render(ctx, listOf(AudioCore.Piece(uri)), tmp, AudioMath.Format.M4A, bitRate = 192_000) { progress(it * 0.95f) }
            val tagged = AudioTagWriter.retagMp4(tmp.readBytes(), tags) ?: throw AudioCore.Failure(AudioCore.CANT_WRITE)
            val out = AudioCore.outFile(ctx, name, "m4a"); out.writeBytes(tagged); progress(1f); return out
        } finally { tmp.delete() }
    }
}

@Composable
fun AudioTagsScreen() {
    val ctx = LocalContext.current
    val guessJob = remember { AudioJobs.state("audiotags.guess") }
    val job = remember { AudioJobs.state("audiotags") }
    var file by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var many by remember { mutableStateOf<List<Pair<Uri, String>>>(emptyList()) }
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var cover by remember { mutableStateOf<ByteArray?>(null) }
    var coverShift by remember { mutableStateOf(0) }
    var filled by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { job.clear(); guessJob.clear() } }
    // One only: a song has one cover.
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) scope.launch { withContext(Dispatchers.IO) { AudioNamer.coverFromPhoto(ctx, u) }?.let { cover = it; job.clear() } }
    }

    fun listen(f: Pair<Uri, String>) {
        filled = false; job.clear()
        AudioJobs.start(ctx, "audiotags.guess", t("Reading the sound…"), "Name My Audio", route = "audiotags") { report, _ ->
            val g = AudioNamer.guess(ctx, f.first, f.second, { AudioJobs.state("audiotags.guess").label = it }, report)
            AudioJobs.Result(emptyList(), "", "", extra = g.copy(file = f))
        }
    }
    LaunchedEffect(Unit) { AudioInbox.take("audiotags")?.let { file = it; listen(it) } }
    // The guess arrives (even if the person left and came back): fill the boxes once.
    val g = guessJob.result?.extra as? AudioNamer.Guess
    LaunchedEffect(g) {
        if (g != null && file == null) file = g.file
        if (g != null && !filled) { title = g.tags.title; artist = g.tags.artist; album = g.tags.album; cover = g.tags.cover; filled = true }
    }
    val coverBmp by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, cover) { val c = cover; value = c?.let { withContext(Dispatchers.Default) { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() } } }

    fun save() {
        val f = file ?: return
        val tags = AudioTagWriter.Tags(title.trim().ifBlank { f.second }, artist.trim(), album.trim(), cover)
        AudioJobs.start(ctx, "audiotags", t("Saving the name into the file…"), "Name My Audio") { report, _ ->
            val isVideo = AudioCore.info(ctx, f.first)?.isVideo == true
            val out = AudioNamer.write(ctx, f.first, tags, isVideo, report)
            AudioJobs.Result(listOf(out), mimeFor(out), "Saved into the file. Play it, then keep or share it.", listOfNotNull(tags.title, tags.artist.ifBlank { null }), used = listOf(AudioCore.Piece(f.first)))
        }
    }

    PowerToolPage("audiotags", compactHeader = file != null || many.isNotEmpty() || job.result != null) {
        com.handytools.app.tools.AskForWork(if (file == null || job.result != null || job.running || title.isBlank() && artist.isBlank() && album.isBlank()) null else listOf(title, artist, album))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val res = job.result
            val cur = file
            when {
                many.isNotEmpty() -> AudioNameMany(many) { many = emptyList() }
                res != null -> ResultCard(res, "Pick another file") { job.clear(); guessJob.clear(); file = null }
                cur == null -> {
                    SoundPickCard("Pick a song, voice note or recording. Tenzy listens to it, then fills in the name, artist and cover for you.",
                        note = "Named from what's said in it, on your phone. Nothing is uploaded.", multiple = true) { if (it.size > 1) many = it else { file = it.first(); listen(it.first()) } }
                    ExampleCard("Voice 004.m4a", "No name, no cover", "Plumber quote for kitchen sink")
                }
                else -> {
                    FileRow(cur.second, "") { file = null; guessJob.cancel(); guessJob.clear(); job.clear() }
                    if (guessJob.running) ProgressCard(guessJob)
                    guessJob.error?.let { ErrorLine(it) }
                    if (g != null && filled) {
                        HCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    coverBmp?.let { Image(it, t("Cover art"), Modifier.size(120.dp).clip(RoundedCornerShape(14.dp))) }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Caption(when (g.source) {
                                            AudioNamer.Source.WORDS -> t("Named from what's said in it.")
                                            AudioNamer.Source.EXISTING -> t("It already had a name — kept, with a cover added.")
                                            AudioNamer.Source.DATE -> t("Nothing was said, so it's named from the day it was made.")
                                        })
                                        HSecondaryButton("New cover") { coverShift++; val n = coverShift; val tt = title; val by = artist.ifBlank { AudioNamer.dayLine(Date()) }
                                            // 26 Dec (bug hunt: 4 s freeze): the cover is painted off the screen's thread.
                                            scope.launch { val c = withContext(Dispatchers.Default) { AudioNamer.cover(tt, by, g.bars, n) }; if (coverShift == n) { cover = c; job.clear() } } }
                                        HSecondaryButton("Cover from Photos") { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                                    }
                                }
                                OutlinedTextField(title, { title = it; job.clear() }, Modifier.fillMaxWidth(), label = { Text(t("Name")) }, singleLine = true)
                                OutlinedTextField(artist, { artist = it; job.clear() }, Modifier.fillMaxWidth(), label = { Text(t("Artist")) }, singleLine = true)
                                OutlinedTextField(album, { album = it; job.clear() }, Modifier.fillMaxWidth(), label = { Text(t("Album")) }, singleLine = true)
                                if (g.heard.isNotBlank()) Text("“" + g.heard.take(140) + (if (g.heard.length > 140) "…" else "") + "”",
                                    style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, maxLines = 3)
                            }
                        }
                        job.error?.let { ErrorLine(it) }
                        if (job.running) ProgressCard(job) else HPrimaryButton("Use this name and cover", enabled = title.isNotBlank()) { save() }
                    }
                }
            }
        }
    }
}

package com.handytools.app.tools.reclaim

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.handytools.app.tools.shrink.ShrinkEngine
import com.handytools.app.tools.shrink.VideoStrength
import java.io.File

/** Which files are worth making smaller, and when a smaller copy is worth keeping (the iPhone's FileRules). Only numbers: unit-tested. */
object FileRules {
    enum class Kind { VIDEO, PDF, AUDIO, OLD }
    /** Big enough to bother: videos 25 MB, PDFs 2 MB, recordings and audio 5 MB. Anything else of 1 MB or more not opened for 90 days is "old". */
    val least = mapOf(Kind.VIDEO to 25_000_000L, Kind.PDF to 2_000_000L, Kind.AUDIO to 5_000_000L, Kind.OLD to 1_000_000L)
    const val OLD_DAYS = 90.0
    val videoTypes = setOf("mov", "mp4", "m4v", "3gp", "avi", "mkv")
    val audioTypes = setOf("m4a", "mp3", "wav", "aif", "aiff", "caf", "aac", "flac")

    fun kind(ext: String, bytes: Long, lastOpened: Long?, now: Long = System.currentTimeMillis()): Kind? {
        val e = ext.lowercase()
        if (e in videoTypes) return if (bytes >= least.getValue(Kind.VIDEO)) Kind.VIDEO else null
        if (e == "pdf") return if (bytes >= least.getValue(Kind.PDF)) Kind.PDF else null
        if (e in audioTypes) return if (bytes >= least.getValue(Kind.AUDIO)) Kind.AUDIO else null
        if (bytes < least.getValue(Kind.OLD) || lastOpened == null || lastOpened <= 0 || now - lastOpened < OLD_DAYS * 86_400_000) return null
        return Kind.OLD
    }
    /** A copy is offered only when it saves real space: a fifth of the file and 300 KB. */
    fun worthIt(before: Long, after: Long) = after in 1 until before && (before - after) >= maxOf(300_000.0, before * 0.2)
    /** Speech: one channel, a low sample rate, or a voice-memo name. */
    fun isSpeech(channels: Int, sampleRate: Int, name: String) = channels == 1 || sampleRate <= 24_000 || listOf("memo", "recording", "voice", "meeting", "lecture", "call").any { name.lowercase().contains(it) }
}

/**
 * Free up space beyond Photos (the iPhone's FileSpace): big videos, PDFs and recordings, and old files, in Tenzy's own files and in folders
 * the person adds with the system's folder picker (asked once, kept). Every copy is made and checked before it's offered; the original goes
 * to Tenzy's Recently deleted for 30 days (Android's folders have no trash of their own). An app can only look in folders it was given.
 */
object FileSpace {
    data class Item(val uri: Uri, val name: String, val kind: FileRules.Kind, val bytes: Long, val lastOpened: Long?, /** the folder it's in, to put the copy next to it */ val parent: Uri?, /** the added folder it was found under (null: Tenzy's own) */ val tree: Uri? = null)
    data class Made(val item: Item, val copy: File, val after: Long, val note: String, val keep: Boolean = true) { val saving get() = maxOf(0L, item.bytes - after) }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("filespace", 0)
    fun folders(ctx: Context): List<Uri> = prefs(ctx).getStringSet("folders", emptySet()).orEmpty().sorted().map(Uri::parse)
    fun add(ctx: Context, tree: Uri): Boolean = runCatching {
        ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        prefs(ctx).edit().putStringSet("folders", (folders(ctx).map { it.toString() } + tree.toString()).toSet()).apply()
    }.isSuccess
    fun remove(ctx: Context, tree: Uri) {
        runCatching { ctx.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        prefs(ctx).edit().putStringSet("folders", folders(ctx).map { it.toString() }.filter { it != tree.toString() }.toSet()).apply()
    }
    fun folderName(ctx: Context, tree: Uri): String = runCatching {
        ctx.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: tree.lastPathSegment.orEmpty().substringAfterLast(':')

    /** Tenzy's own files: its kept results and recordings (Recently deleted is skipped). */
    fun own(ctx: Context): File = ctx.getExternalFilesDir(null) ?: ctx.filesDir

    /** Biggest first: Tenzy's own files, then every added folder. Hidden files and Tenzy's own bin are skipped. */
    fun scan(ctx: Context, extra: List<File> = emptyList(), now: Long = System.currentTimeMillis()): List<Item> {
        val out = ArrayList<Item>()
        for (root in listOf(own(ctx)) + extra) root.walkTopDown().onEnter { !it.name.startsWith(".") && it.name != "RecentlyDeleted" }.filter { it.isFile && !it.name.startsWith(".") }.forEach { f ->
            FileRules.kind(f.extension, f.length(), f.lastModified(), now)?.let { k -> out += Item(Uri.fromFile(f), f.name, k, f.length(), f.lastModified(), Uri.fromFile(f.parentFile)) }
        }
        for (tree in folders(ctx)) {
            val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            fun walk(docId: String, depth: Int) {
                if (depth > 8) return
                val here = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
                runCatching { ctx.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId), cols, null, null, null) }.getOrNull()?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue; val n = c.getString(1) ?: continue
                        if (n.startsWith(".")) continue
                        if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) walk(id, depth + 1)
                        else FileRules.kind(n.substringAfterLast('.', ""), c.getLong(3), c.getLong(4), now)?.let { k -> out += Item(DocumentsContract.buildDocumentUriUsingTree(tree, id), n, k, c.getLong(3), c.getLong(4), here, tree) }
                    }
                }
            }
            runCatching { walk(DocumentsContract.getTreeDocumentId(tree), 0) }
        }
        return out.sortedByDescending { it.bytes }
    }

    /** Why the last item got no copy, said on the page. */
    @Volatile var why = ""

    private fun local(ctx: Context, it: Item, ext: String): File? = runCatching {
        File(File(ctx.cacheDir, "filespace").apply { mkdirs() }, "in-${System.nanoTime()}.$ext").also { f -> (ctx.contentResolver.openInputStream(it.uri) ?: throw java.io.FileNotFoundException("this file can\\'t be opened")).use { i -> f.outputStream().use { o -> i.copyTo(o) } } }
    }.getOrNull()

    private fun seconds(ctx: Context, u: Uri): Double = com.handytools.app.tools.power.MediaEngine.videoDurationMs(ctx, u) / 1000.0

    /** A checked smaller copy, or null (and [why]). Old files are never shrunk, only shown. */
    suspend fun shrink(ctx: Context, it: Item, progress: (Float) -> Unit = {}): Made? {
        why = ""
        val dir = File(ctx.cacheDir, "filespace").apply { mkdirs() }
        when (it.kind) {
            FileRules.Kind.OLD -> { why = "Old files are only shown."; return null }
            FileRules.Kind.VIDEO -> {
                var left: String? = null
                val m = ShrinkEngine.video(ctx, ShrinkEngine.Item(it.uri, it.bytes, it.name, it.lastOpened ?: 0L, 0L, 0, 0, null, "video/mp4"), left = { w -> left = w }, strength = VideoStrength.SAME, progress = progress)
                    ?: run { why = left ?: "That video couldn't be made smaller."; return null }
                if (kotlin.math.abs(seconds(ctx, Uri.fromFile(m.file)) - seconds(ctx, it.uri)) >= 0.3) { m.file.delete(); why = "The copy came out a different length."; return null }
                return done(it, m.file, if (ShrinkEngine.looksTheSame(m.worstDb)) "Same picture" else "A touch softer")
            }
            FileRules.Kind.PDF -> {
                val src = local(ctx, it, "pdf") ?: run { why = "That PDF couldn't be made smaller without losing pages."; return null }
                val out = File(dir, "out-${System.nanoTime()}.pdf")
                val pages = pageCount(ctx, src)
                val how = runCatching { com.handytools.app.tools.fitit.PdfShrink.fit(ctx, src, (it.bytes * 0.6).toLong(), out) }.getOrNull()
                src.delete()
                if (how == null || pages <= 0 || pageCount(ctx, out) != pages) { out.delete(); why = "That PDF couldn't be made smaller without losing pages."; return null }
                return done(it, out, com.handytools.app.I18n.fmt("%d pages, all there", pages))
            }
            FileRules.Kind.AUDIO -> {
                val out = File(dir, "out-${System.nanoTime()}.m4a")
                // Speech gets one channel at 64 kbit/s, as on the iPhone; music keeps stereo at 160.
                val (ch, rate) = audioShape(ctx, it.uri)
                val speech = FileRules.isSpeech(ch, rate, it.name)
                val ok = com.handytools.app.tools.power.VideoJob.run(ctx, listOf(it.uri), out, { p -> progress(p) }) { l ->
                    val mix = androidx.media3.common.audio.ChannelMixingAudioProcessor().apply {
                        if (speech && ch == 2) putChannelMixingMatrix(androidx.media3.common.audio.ChannelMixingMatrix.create(2, 1)) }
                    val item = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(it.uri)).setRemoveVideo(true)
                        .apply { if (speech && ch == 2) setEffects(androidx.media3.transformer.Effects(listOf(mix), emptyList())) }.build()
                    com.handytools.app.tools.power.VideoJob.builder(ctx).setAudioMimeType(androidx.media3.common.MimeTypes.AUDIO_AAC).setEncoderFactory(Rated(ctx, if (speech) SPEECH_BPS else MUSIC_BPS)).addListener(l).build()
                        .also { t -> t.start(item, out.absolutePath) }
                } == null
                if (!ok || out.length() == 0L) { out.delete(); why = "That recording couldn't be made smaller."; return null }
                if (kotlin.math.abs(seconds(ctx, Uri.fromFile(out)) - seconds(ctx, it.uri)) >= 0.5) { out.delete(); why = "The copy came out a different length."; return null }
                return done(it, out, if (speech) "Voice · same length" else "Same length")
            }
        }
    }

    private fun done(it: Item, copy: File, note: String): Made? {
        val after = copy.length()
        if (!FileRules.worthIt(it.bytes, after)) { copy.delete(); why = "It saved too little."; return null }
        return Made(it, copy, after, note)
    }

    private fun pageCount(ctx: Context, f: File): Int = runCatching {
        android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { android.graphics.pdf.PdfRenderer(it).use { r -> r.pageCount } }
    }.getOrDefault(-1)

    data class Kept(val freed: Long, val kept: Int, val failed: Int)

    /**
     * Each kept copy goes next to its original under the same name with "(smaller)", and the original to Tenzy's Recently deleted for 30 days.
     * A copy that can't be put there leaves its original alone: nothing is ever lost either way.
     */
    fun keep(ctx: Context, made: List<Made>): Kept {
        var freed = 0L; var kept = 0; var failed = 0
        for (m in made.filter { it.keep }) {
            val base = m.item.name.substringBeforeLast('.'); val ext = m.copy.extension
            val near: Uri? = runCatching {
                val p = m.item.parent!!
                if (p.scheme == "file") Uri.fromFile(File(p.path.orEmpty(), "$base (smaller).$ext").also { m.copy.copyTo(it, overwrite = false) })
                else DocumentsContract.createDocument(ctx.contentResolver, p, mime(ext), "$base (smaller).$ext")?.also { u -> (ctx.contentResolver.openOutputStream(u) ?: throw java.io.FileNotFoundException("this file can\\'t be opened")).use { o -> m.copy.inputStream().use { it.copyTo(o) } } }
            }.getOrNull()
            if (near == null) { failed++; continue }
            // The original into Tenzy's Recently deleted (a real copy of its bytes first), then out of its folder.
            val gone = bin(ctx, m.item)
            if (gone) { freed += m.saving; kept++ } else failed++
        }
        made.forEach { it.copy.delete() }
        return Kept(freed, kept, failed)
    }

    /** One original into Tenzy's Recently deleted for 30 days: its bytes copied there and checked, then it leaves its folder. */
    fun bin(ctx: Context, it: Item): Boolean {
        val held = runCatching {
            val f = File(File(ctx.filesDir, "Restored").apply { mkdirs() }, it.name)
            (ctx.contentResolver.openInputStream(it.uri) ?: throw java.io.FileNotFoundException("this file can\\'t be opened")).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            if (f.length() != it.bytes) { f.delete(); null } else f
        }.getOrNull() ?: return false
        // Where it came from goes with it, so Put back returns it to that folder under its own name.
        val home = org.json.JSONObject().put("name", it.name).put("parent", it.parent?.toString()).put("tree", it.tree?.toString())
        com.handytools.app.tools.bin.AppBin.keep(ctx, "folderfile", it.name, null, files = listOf(held), whole = home)
        return runCatching { if (it.uri.scheme == "file") File(it.uri.path.orEmpty()).delete() else DocumentsContract.deleteDocument(ctx.contentResolver, it.uri) }.getOrDefault(false)
    }

    const val SPEECH_BPS = 64_000
    const val MUSIC_BPS = 160_000

    /** The recording's channels and sample rate, as its file says. */
    fun audioShape(ctx: Context, u: Uri): Pair<Int, Int> = runCatching {
        val x = android.media.MediaExtractor(); try { x.setDataSource(ctx, u, null)
            val f = (0 until x.trackCount).map { x.getTrackFormat(it) }.first { it.getString(android.media.MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
            f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT) to f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE) } finally { x.release() }
    }.getOrDefault(2 to 44_100)

    /** The phone's own encoders, the sound asked for at [bps]. */
    private class Rated(ctx: Context, val bps: Int) : androidx.media3.transformer.Codec.EncoderFactory by androidx.media3.transformer.DefaultEncoderFactory.Builder(ctx).setEnableFallback(true).build() {
        private val base = androidx.media3.transformer.DefaultEncoderFactory.Builder(ctx).setEnableFallback(true).build()
        override fun createForAudioEncoding(format: androidx.media3.common.Format): androidx.media3.transformer.Codec =
            base.createForAudioEncoding(format.buildUpon().setAverageBitrate(bps).setPeakBitrate(bps).build())
    }

    enum class Back { DONE, NO_ACCESS, FAILED }

    /** Put back from Recently deleted into the folder it came from ([into]: a folder the person just picked again). Never into Tenzy's files instead. */
    fun putBack(ctx: Context, item: org.json.JSONObject, kept: File, into: Uri? = null): Back {
        val name = item.optString("name").ifEmpty { kept.name.substringAfter('-') }
        val parent = item.optString("parent").takeIf { it.isNotEmpty() && it != "null" }?.let(Uri::parse)
        val tree = item.optString("tree").takeIf { it.isNotEmpty() && it != "null" }?.let(Uri::parse)
        if (into == null && parent?.scheme == "file") return runCatching { val d = File(File(parent.path.orEmpty()), name); if (d.exists()) Back.FAILED else { kept.copyTo(d); Back.DONE } }.getOrDefault(Back.FAILED)
        val granted = ctx.contentResolver.persistedUriPermissions.filter { it.isWritePermission }.map { it.uri }
        val (t, dir) = when {
            into != null -> into to DocumentsContract.buildDocumentUriUsingTree(into, DocumentsContract.getTreeDocumentId(into))
            tree != null && tree in granted && parent != null -> tree to parent
            else -> return Back.NO_ACCESS
        }
        val ok = runCatching {
            val u = DocumentsContract.createDocument(ctx.contentResolver, dir, mime(name.substringAfterLast('.')), name)!!
            (ctx.contentResolver.openOutputStream(u) ?: throw java.io.FileNotFoundException("this file can\\'t be opened")).use { o -> kept.inputStream().use { it.copyTo(o) } }
        }.isSuccess
        return if (ok) Back.DONE else if (t !in granted && into == null) Back.NO_ACCESS else Back.FAILED
    }

    private fun mime(ext: String) = when (ext.lowercase()) { "pdf" -> "application/pdf"; "m4a" -> "audio/mp4"; else -> "video/mp4" }
}

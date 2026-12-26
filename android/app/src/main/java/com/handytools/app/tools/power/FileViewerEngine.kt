package com.handytools.app.tools.power

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import me.zhanghai.android.libarchive.Archive as LibArchive
import me.zhanghai.android.libarchive.ArchiveEntry as LibEntry
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The engine behind the universal File Viewer: identify ANY file by its real content (magic bytes,
 * not just the extension) and read it on-device — no upload, no account. Everything here is pure
 * logic (no Compose) and meant to run off the main thread.
 *
 * Deliberately stdlib-only (java.util.zip, android.database.sqlite, PackageManager, MessageDigest,
 * MediaMetadataRetriever) so it adds no dependency and can open things other apps hand off to us.
 */
object FileViewer {

    enum class Kind { IMAGE, PDF, TEXT, JSON, XML, CSV, ARCHIVE, SQLITE, APK, AUDIO, VIDEO, EBOOK, DOC, FONT, BINARY }

    data class Meta(
        val name: String,
        val size: Long,
        val mime: String,
        val kind: Kind,
        val typeLabel: String,   // human: "PNG image", "ZIP archive", "SQLite database"…
        val detail: String?,     // extra: dimensions, page/entry/row count…
    )

    data class ZEntry(val name: String, val size: Long, val isDir: Boolean)
    data class ApkInfo(
        val label: String, val pkg: String, val versionName: String, val versionCode: Long,
        val minSdk: Int, val targetSdk: Int, val permissions: List<String>, val signature: String,
    )

    // ---- display helpers (reuse the Documents engine where it already does the work) ----
    fun displayName(ctx: Context, uri: Uri): String = DocEngine.displayName(ctx, uri)

    fun sizeOf(ctx: Context, uri: Uri): Long {
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) return c.getLong(0)
            }
        } catch (_: Exception) {}
        return try { ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L } catch (_: Exception) { -1L }
    }

    fun humanSize(bytes: Long): String = if (bytes < 0) "unknown size" else com.handytools.app.tools.Bytes.said(bytes)

    private fun header(ctx: Context, uri: Uri, n: Int = 64): ByteArray =
        try {
            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                val buf = ByteArray(n); val read = ins.read(buf)
                if (read <= 0) ByteArray(0) else buf.copyOf(read)
            } ?: ByteArray(0)
        } catch (_: Exception) { ByteArray(0) }

    private fun startsWith(b: ByteArray, vararg sig: Int): Boolean {
        if (b.size < sig.size) return false
        for (i in sig.indices) if ((b[i].toInt() and 0xFF) != sig[i]) return false
        return true
    }

    /** Identify the file by content first, extension second. Safe to call off the main thread. */
    fun probe(ctx: Context, uri: Uri): Meta {
        val name = displayName(ctx, uri)
        val size = sizeOf(ctx, uri)
        val ext = name.substringAfterLast('.', "").lowercase()
        val h = header(ctx, uri, 64)
        val declared = (ctx.contentResolver.getType(uri) ?: "").lowercase()

        // 26 Dec (formats-100): Photoshop, fonts, icons, JPEG XL, MIDI, RAR, ISO discs and Kindle books by their first bytes.
        when (FormatReaders.extOf(header(ctx, uri, 128)) ?: ext.takeIf { it in setOf("psd", "psb", "ttf", "otf", "woff", "woff2", "ttc", "jxl") }) {
            "psd", "psb" -> return Meta(name, size, "image/vnd.adobe.photoshop", Kind.IMAGE, "Photoshop picture", null)
            "ttf", "otf", "ttc" -> return Meta(name, size, "font/" + (if (ext == "otf") "otf" else "ttf"), Kind.FONT, com.handytools.app.I18n.t("Font"), null)
            "woff", "woff2" -> return Meta(name, size, "font/woff", Kind.FONT, com.handytools.app.I18n.t("Web font"), null)
            "ico" -> return img(ctx, uri, name, size, "image/x-icon", "Icon")
            "jxl" -> return Meta(name, size, "image/jxl", Kind.BINARY, "JPEG XL picture", null)
            "mid" -> return Meta(name, size, "audio/midi", Kind.AUDIO, "MIDI music", null)
            "mobi" -> if (ext !in EBOOK_EXT) return Meta(name, size, "application/x-mobipocket-ebook", Kind.EBOOK, "Mobipocket book", null)
        }
        if (ext == "iso" || FormatReaders.isIso(header(ctx, uri, 32774))) return archive(ctx, uri, name, size, "application/x-iso9660-image", "ISO disc image")
        // --- content signatures (magic numbers) ---
        when {
            startsWith(h, 0x25, 0x50, 0x44, 0x46) -> // %PDF
                return Meta(name, size, "application/pdf", Kind.PDF, "PDF document", pdfDetail(ctx, uri))
            startsWith(h, 0x89, 0x50, 0x4E, 0x47) -> return img(ctx, uri, name, size, "image/png", "PNG image")
            startsWith(h, 0xFF, 0xD8, 0xFF) -> return img(ctx, uri, name, size, "image/jpeg", "JPEG image")
            startsWith(h, 0x47, 0x49, 0x46, 0x38) -> return img(ctx, uri, name, size, "image/gif", "GIF image")
            startsWith(h, 0x42, 0x4D) && ext == "bmp" -> return img(ctx, uri, name, size, "image/bmp", com.handytools.app.I18n.t("Bitmap image"))
            h.size >= 12 && startsWith(h, 0x52, 0x49, 0x46, 0x46) && h[8].toInt() == 0x57 && h[9].toInt() == 0x45 ->
                return img(ctx, uri, name, size, "image/webp", "WebP image")
            String(h.copyOf(minOf(16, h.size))).startsWith("SQLite format 3") ->
                return Meta(name, size, "application/x-sqlite3", Kind.SQLITE, "SQLite database", null)
            startsWith(h, 0x50, 0x4B, 0x03, 0x04) || startsWith(h, 0x50, 0x4B, 0x05, 0x06) -> // PK.. (zip family)
                return zipFamily(ctx, uri, name, size, ext)
            // Non-zip archives: recognised and given real metadata/hex + "Open with" an extractor, but
            // not browsed inline yet (that lands with the archive-library pass).
            startsWith(h, 0x1F, 0x8B) -> return archive(ctx, uri, name, size, "application/gzip", if (ext in setOf("tgz", "taz") || name.lowercase().endsWith(".tar.gz")) "Gzipped TAR" else com.handytools.app.I18n.t("Gzip archive"))
            // 26 Dec: 7-Zip is unpacked by Tenzy itself (SevenZip.kt); a locked one says so.
            startsWith(h, 0x37, 0x7A, 0xBC, 0xAF) -> return if (sevenLocked(ctx, uri)) Meta(name, size, "application/x-7z-compressed", Kind.BINARY, com.handytools.app.I18n.t("7-Zip archive"), com.handytools.app.I18n.t("Locked with a password"))
                else archive(ctx, uri, name, size, "application/x-7z-compressed", com.handytools.app.I18n.t("7-Zip archive"))
            startsWith(h, 0x52, 0x61, 0x72, 0x21) -> return if (rarLocked(ctx, uri)) Meta(name, size, "application/vnd.rar", Kind.BINARY, "RAR archive", com.handytools.app.I18n.t("Locked with a password"))
                else archive(ctx, uri, name, size, "application/vnd.rar", "RAR archive")
            startsWith(h, 0x42, 0x5A, 0x68) -> return archive(ctx, uri, name, size, "application/x-bzip2", com.handytools.app.I18n.t("Bzip2 archive"))
            startsWith(h, 0xFD, 0x37, 0x7A, 0x58) -> return archive(ctx, uri, name, size, "application/x-xz", "XZ archive")
            startsWith(h, 0x28, 0xB5, 0x2F, 0xFD) -> return Meta(name, size, "application/zstd", Kind.BINARY, com.handytools.app.I18n.t("Zstandard archive"), "open with an extractor to unpack")
            startsWith(h, 0x4D, 0x5A) -> return Meta(name, size, "application/x-msdownload", Kind.BINARY, com.handytools.app.I18n.t("Windows executable (PE)"), "can't run on Android — showing its bytes") // MZ
            startsWith(h, 0x7F, 0x45, 0x4C, 0x46) -> return Meta(name, size, "application/x-elf", Kind.BINARY, "ELF executable", null) // .ELF
            // 14 Dec: old video by its first bytes (DVD/MPEG program stream, MPEG video, Windows Media, Flash, RealMedia), so a
            // .vob sent as application/octet-stream or with no name is still a video page (LegacyVideo converts it).
            // 26 Dec: Word 97-2003 and Excel 97-2003 by their first bytes, read on the page (OldOffice), never raw data.
            OldOffice.isCompound(h) -> {
                val k = runCatching { ctx.contentResolver.openInputStream(uri)?.use { i -> if (size in 1L..80_000_000L) OldOffice.kind(i.readBytes()) else null } }.getOrNull() ?: ext.takeIf { it in setOf("doc", "xls", "ppt", "dot", "xlt", "msg", "oft") }
                return when (k) {
                    "doc", "dot" -> Meta(name, size, "application/msword", Kind.DOC, com.handytools.app.I18n.t("Word document"), null)
                    "xls", "xlt" -> Meta(name, size, "application/vnd.ms-excel", Kind.DOC, com.handytools.app.I18n.t("Excel spreadsheet"), null)
                    "ppt" -> Meta(name, size, "application/vnd.ms-powerpoint", Kind.BINARY, "PowerPoint deck", null)
                    "msg" -> Meta(name, size, "application/vnd.ms-outlook", Kind.BINARY, "Outlook message", null)
                    else -> Meta(name, size, "application/x-ole-storage", Kind.BINARY, "${ext.uppercase().ifEmpty { "Office" }} file", null)
                }
            }
            // 26 Dec: a WMA is sound, though it shares its first bytes with WMV video.
            FileSniff.corrected(declared, header(ctx, uri, FileSniff.HEAD)) == "audio/x-ms-wma" -> return Meta(name, size, "audio/x-ms-wma", Kind.AUDIO, "WMA audio", null)
            ext !in AUDIO_EXT && (startsWith(h, 0, 0, 1, 0xBA) || startsWith(h, 0, 0, 1, 0xB3) || startsWith(h, 0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11)
                || startsWith(h, 0x46, 0x4C, 0x56, 0x01) || startsWith(h, 0x2E, 0x52, 0x4D, 0x46)) ->
                return Meta(name, size, declared.takeIf { it.startsWith("video/") } ?: "video/*", Kind.VIDEO, LegacyVideo.kindName(ext), null)
        }

        // 25 Dec: sound and video by their first bytes too (an MP4 called .webm or .bin, an MP3 called .dat), before the name is trusted.
        FileSniff.corrected(declared, header(ctx, uri, FileSniff.HEAD)).let { m ->
            // 26 Dec: an MP4 (or WebM) holding only sound is a recording, so the sound tools are offered for it.
            if (m.startsWith("video/") && (FileSniff.mime(h) != null || FileSniff.isMp4(h)) && soundOnly(ctx, uri)) { val a = soundKind(m); return Meta(name, size, a, Kind.AUDIO, audioLabel(a), null) }
            if (m.startsWith("video/") && (FileSniff.mime(h) != null || FileSniff.isMp4(h))) return Meta(name, size, m, Kind.VIDEO, videoLabel(m), null)
            if (m.startsWith("audio/") && FileSniff.mime(h) != null) return Meta(name, size, m, Kind.AUDIO, audioLabel(m), null)
            if (m.startsWith("image/") && FileSniff.mime(h) != null) return img(ctx, uri, name, size, m, if (ext in RAW_EXT) "${ext.uppercase()} camera RAW" else m.substringAfter('/').uppercase() + " image")
        }
        if (ext == "tar" || isTar(header(ctx, uri, 512))) return archive(ctx, uri, name, size, "application/x-tar", "TAR archive")

        // --- by declared MIME / extension ---
        if (ext in RAW_EXT) return Meta(name, size, "image/x-raw", Kind.IMAGE, "${ext.uppercase()} camera RAW", "showing the embedded preview")
        if (ext in EBOOK_EXT) return Meta(name, size, "application/epub+zip", Kind.EBOOK, EBOOK_LABEL[ext] ?: "eBook", null)
        if (declared.startsWith("image/") || ext in IMAGE_EXT) return img(ctx, uri, name, size, declared.ifEmpty { "image/*" }, (ext.uppercase().ifEmpty { "Image" }) + " image")
        if (declared.startsWith("audio/") || ext in AUDIO_EXT) return Meta(name, size, declared.ifEmpty { "audio/*" }, Kind.AUDIO, (ext.uppercase().ifEmpty { "Audio" }) + " audio", null)
        if (declared.startsWith("video/") || ext in VIDEO_EXT || ext in LegacyVideo.EXTS) return Meta(name, size, declared.ifEmpty { "video/*" }, Kind.VIDEO, (ext.uppercase().ifEmpty { "Video" }) + " video", null)
        if (ext == "apk") return Meta(name, size, "application/vnd.android.package-archive", Kind.APK, com.handytools.app.I18n.t("Android app (APK)"), null)
        if (ext in SQLITE_EXT) return Meta(name, size, "application/x-sqlite3", Kind.SQLITE, "SQLite database", null)
        if (ext == "json") return Meta(name, size, "application/json", Kind.JSON, "JSON data", null)
        if (ext == "xml" || declared.endsWith("xml")) return Meta(name, size, "application/xml", Kind.XML, "XML document", null)
        if (ext in CSV_EXT) return Meta(name, size, "text/csv", Kind.CSV, "${ext.uppercase()} table", null)
        // Archives we recognise by extension but don't browse inline yet: real label + metadata/hex.
        ARCHIVE_LABEL[ext]?.let { return Meta(name, size, "application/octet-stream", Kind.BINARY, it, "open with an extractor to unpack") }
        if (ext in TEXT_EXT || declared.startsWith("text/")) return Meta(name, size, declared.ifEmpty { "text/plain" }, Kind.TEXT, textLabel(ext), null)

        // --- fall back: is it actually text? sniff the head for printable bytes ---
        if (looksLikeText(h)) {
            val headAll = header(ctx, uri, 4096)
            if (looksLikeText(headAll)) {
                val t = String(headAll).trimStart()
                return when {
                    t.startsWith("{") || t.startsWith("[") -> Meta(name, size, "application/json", Kind.JSON, "JSON data", null)
                    t.startsWith("<") -> Meta(name, size, "application/xml", Kind.XML, "XML/markup", null)
                    else -> Meta(name, size, "text/plain", Kind.TEXT, "Text", null)
                }
            }
        }
        return Meta(name, size, declared.ifEmpty { "application/octet-stream" }, Kind.BINARY,
            if (ext.isEmpty()) com.handytools.app.I18n.t("Unknown binary") else "${ext.uppercase()} file", null)
    }

    /** A video file with sound in it and no picture (an MP4 saved from a voice app). Reads the file's track list. */
    fun soundOnly(ctx: Context, uri: Uri): Boolean {
        val x = android.media.MediaExtractor()
        return try { x.setDataSource(ctx, uri, null)
            val kinds = (0 until x.trackCount).map { x.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME).orEmpty() }
            kinds.none { it.startsWith("video/") } && kinds.any { it.startsWith("audio/") }
        } catch (_: Throwable) { false } finally { x.release() }
    }
    /** The sound kind of the same container. */
    fun soundKind(video: String): String = when (video) { "video/webm" -> "audio/webm"; "video/x-matroska" -> "audio/x-matroska"; else -> "audio/mp4" }

    private fun img(ctx: Context, uri: Uri, name: String, size: Long, mime: String, label: String): Meta {
        val dim = try {
            // Byte-based bounds read: decodeStream returns no size on content streams that can't
            // mark/reset, so the dimension label would silently go blank on valid images.
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (bytes != null) android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            if (o.outWidth > 0) "${o.outWidth} × ${o.outHeight}px" else bytes?.let { TiffLite.size(it) }?.let { (w, hh) -> "$w × ${hh}px" }
        } catch (_: Exception) { null }
        return Meta(name, size, mime, Kind.IMAGE, label, dim)
    }

    private fun pdfDetail(ctx: Context, uri: Uri): String? = try {
        val n = DocEngine.pdfPageCount(ctx, uri)
        if (n > 0) "$n page${if (n == 1) "" else "s"}" else null
    } catch (_: Exception) { null }

    /** A TAR or gzipped archive: browsed like a ZIP, each file inside with its own page. */
    private fun archive(ctx: Context, uri: Uri, name: String, size: Long, mime: String, label: String): Meta {
        val count = try { zipEntries(ctx, uri).count { !it.isDir } } catch (_: Exception) { 0 }
        return Meta(name, size, mime, Kind.ARCHIVE, label, if (count > 0) "$count item${if (count == 1) "" else "s"}" else null)
    }

    private fun zipFamily(ctx: Context, uri: Uri, name: String, size: Long, ext: String): Meta {
        val label = when (ext) {
            "apk" -> com.handytools.app.I18n.t("Android app (APK)")
            "jar" -> com.handytools.app.I18n.t("Java archive (JAR)")
            "epub" -> "EPUB book"
            "docx" -> com.handytools.app.I18n.t("Word document")
            "xlsx" -> com.handytools.app.I18n.t("Excel spreadsheet")
            "pptx" -> "PowerPoint deck"
            "odt", "ods", "odp" -> "OpenDocument file"
            else -> "ZIP archive"
        }
        if (ext == "apk") return Meta(name, size, "application/vnd.android.package-archive", Kind.APK, label, null)
        // An EPUB is a ZIP, but it's a BOOK — route it to the reader, not the archive lister. Detect by
        // extension or by the EPUB "mimetype" entry whose CONTENT is application/epub+zip (an ODF file
        // also carries a "mimetype" entry, so presence alone isn't enough — we check what's in it).
        if (ext == "epub" || isEpub(ctx, uri))
            return Meta(name, size, "application/epub+zip", Kind.EBOOK, "EPUB book", null)
        // Office / OpenDocument files are ZIPs too, but people open them to READ them — pull the text out
        // and show it inline instead of listing the XML parts inside the container.
        // 26 Dec (formats-100): Pages, Numbers and Keynote read as documents (their words, from Apple's IWA files).
        if (ext in setOf("pages", "numbers", "key"))
            return Meta(name, size, "application/x-iwork-$ext", Kind.DOC, mapOf("pages" to "Pages document", "numbers" to "Numbers spreadsheet", "key" to "Keynote deck").getValue(ext), null)
        if (ext in OFFICE_EXT)
            return Meta(name, size, OFFICE_MIME[ext] ?: "application/octet-stream", Kind.DOC, label, officeDetail(ctx, uri, ext))
        val count = try { zipEntries(ctx, uri).size } catch (_: Exception) { 0 }
        return Meta(name, size, "application/zip", Kind.ARCHIVE, label, if (count > 0) "$count item${if (count == 1) "" else "s"}" else null)
    }

    // ---- loaders ----
    fun loadBitmap(ctx: Context, uri: Uri, maxEdge: Int = 2400): Bitmap? = DocEngine.loadBitmap(ctx, uri, maxEdge)

    /** Decode up to maxBytes as UTF-8 text; pretty-print JSON/XML when the kind says so. */
    fun textHead(ctx: Context, uri: Uri, kind: Kind, maxBytes: Int = 1_000_000): Pair<String, Boolean> {
        val raw = readBytes(ctx, uri, maxBytes)
        val truncated = raw.size >= maxBytes
        var text = String(raw, Charsets.UTF_8)
        text = when (kind) {
            Kind.JSON -> try { prettyJson(text) } catch (_: Exception) { text }
            Kind.XML -> try { prettyXml(text) } catch (_: Exception) { text }
            else -> text
        }
        return text to truncated
    }

    fun csvRows(ctx: Context, uri: Uri, maxBytes: Int = 30_000_000): List<List<String>> {
        return table(String(readBytes(ctx, uri, maxBytes), Charsets.UTF_8))
    }
    /** The cells of a csv, tsv or the like. */
    fun table(text: String): List<List<String>> {
        // Auto-detect the delimiter from the first line (handles csv / tsv / psv / ssv).
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: ""
        val sep = listOf('\t', '|', ';', ',').maxByOrNull { c -> firstLine.count { it == c } } ?: ','
        return parseCsv(text, if (firstLine.count { it == sep } == 0) ',' else sep)
    }

    fun hexDump(ctx: Context, uri: Uri, maxBytes: Int = 64 * 1024): String {
        val b = readBytes(ctx, uri, maxBytes)
        val sb = StringBuilder()
        var i = 0
        while (i < b.size) {
            sb.append(String.format("%08X  ", i))
            val row = minOf(16, b.size - i)
            for (j in 0 until 16) {
                if (j < row) sb.append(String.format("%02X ", b[i + j].toInt() and 0xFF)) else sb.append("   ")
                if (j == 7) sb.append(" ")
            }
            sb.append(" |")
            for (j in 0 until row) { val c = b[i + j].toInt() and 0xFF; sb.append(if (c in 0x20..0x7E) c.toChar() else '.') }
            sb.append("|\n")
            i += 16
        }
        if (b.size >= maxBytes) sb.append("…(truncated)\n")
        return sb.toString()
    }

    fun strings(ctx: Context, uri: Uri, min: Int = 4, maxBytes: Int = 4_000_000): List<String> {
        val b = readBytes(ctx, uri, maxBytes)
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (byte in b) {
            val c = byte.toInt() and 0xFF
            if (c in 0x20..0x7E) cur.append(c.toChar())
            else { if (cur.length >= min) out.add(cur.toString()); cur.setLength(0) }
            if (out.size >= 5000) { out.add("— " + com.handytools.app.I18n.t("Showing the first part of a large file.") + " —"); cur.setLength(0); break }
        }
        if (cur.length >= min) out.add(cur.toString())
        return out
    }

    fun hashes(ctx: Context, uri: Uri): Map<String, String> {
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        try {
            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val r = ins.read(buf); if (r <= 0) break
                    md5.update(buf, 0, r); sha1.update(buf, 0, r); sha256.update(buf, 0, r)
                }
            }
        } catch (_: Exception) { return emptyMap() }
        fun hex(d: ByteArray) = d.joinToString("") { String.format("%02x", it) }
        return linkedMapOf("MD5" to hex(md5.digest()), "SHA-1" to hex(sha1.digest()), "SHA-256" to hex(sha256.digest()))
    }

    /**
     * Walks the files in an archive: ZIP, TAR, gzipped TAR (.tgz / .tar.gz) or a single gzipped file (14 Dec: "a ZIP or
     * other archive" — each file inside gets its own page). [visit] gets each entry with a stream of its bytes (read it
     * or not); returning false stops the walk.
     */
    fun walkArchive(ctx: Context, uri: Uri, visit: (name: String, size: Long, isDir: Boolean, data: java.io.InputStream) -> Boolean) {
        val raw = ctx.contentResolver.openInputStream(uri) ?: return
        java.io.BufferedInputStream(raw, 64 * 1024).use { bin ->
            val head = peek(bin, 512)
            when {
                startsWith(head, 0x1F, 0x8B) -> {
                    val gz = java.io.BufferedInputStream(java.util.zip.GZIPInputStream(bin), 64 * 1024)
                    if (isTar(peek(gz, 512))) walkTar(gz, visit)
                    else visit(displayName(ctx, uri).removeSuffix(".gz").removeSuffix(".GZ").removeSuffix(".gzip").ifEmpty { "file" }, -1, false, gz)
                }
                isTar(head) -> walkTar(bin, visit)
                // 26 Dec (formats-100): BZ2 and XZ (a TAR inside, or one packed file), RAR 1.5-4 and ISO discs.
                startsWith(head, 0x42, 0x5A, 0x68) || startsWith(head, 0xFD, 0x37, 0x7A, 0x58, 0x5A) -> {
                    val inner = java.io.BufferedInputStream(if (head[0].toInt() == 0x42) org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(bin, true)
                        else org.tukaani.xz.XZInputStream(bin), 64 * 1024)
                    if (isTar(peek(inner, 512))) walkTar(inner, visit)
                    else visit(displayName(ctx, uri).replace(Regex("(?i)\\.(bz2|bzip2|xz)$"), "").ifEmpty { "file" }, -1, false, inner)
                }
                startsWith(head, 0x52, 0x61, 0x72, 0x21) -> walkRar(ctx, uri, visit)
                displayName(ctx, uri).lowercase().endsWith(".iso") || FormatReaders.isIso(header(ctx, uri, 32774)) -> walkIso(ctx, uri, visit)
                SevenZip.is7z(head) -> { if (sizeOf(ctx, uri) > 400_000_000L) throw SevenZip.Unsupported("too big to unpack on the phone"); SevenZip.walk(bin.readBytes(), visit) }
                else -> ZipInputStream(bin).use { zis ->
                    var e = zis.nextEntry
                    while (e != null) {
                        if (!visit(e.name, e.size, e.isDirectory, zis)) break
                        zis.closeEntry(); e = zis.nextEntry
                    }
                }
            }
        }
    }

    /** RAR 4 and RAR 5 through libarchive, read straight from the file (nothing copied). A locked one says so. */
    private fun walkRar(ctx: Context, uri: Uri, visit: (String, Long, Boolean, java.io.InputStream) -> Boolean) {
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: return
        pfd.use {
            val a = LibArchive.readNew()
            try {
                LibArchive.readSupportFilterAll(a); LibArchive.readSupportFormatAll(a)
                LibArchive.readOpenFd(a, pfd.fd, 64 * 1024L)
                while (true) {
                    val e = LibArchive.readNextHeader(a)
                    if (e == 0L) break
                    if (LibEntry.isEncrypted(e)) throw SevenZip.Locked()
                    val name = (LibEntry.pathnameUtf8(e) ?: LibEntry.pathname(e)?.let { String(it, Charsets.UTF_8) } ?: "file").replace('\\', '/')
                    val dir = (LibEntry.filetype(e) and LibEntry.AE_IFMT) == LibEntry.AE_IFDIR
                    val body = object : java.io.InputStream() {
                        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF }
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            if (len == 0) return 0
                            val buf = java.nio.ByteBuffer.wrap(b, off, len); LibArchive.readData(a, buf)
                            val n = buf.position() - off; return if (n <= 0) -1 else n
                        }
                    }
                    if (!visit(name, LibEntry.size(e), dir, body)) break
                }
            } catch (e: SevenZip.Locked) { throw e
            } catch (e: me.zhanghai.android.libarchive.ArchiveException) {
                if ((e.message ?: "").contains("passphrase", true) || (e.message ?: "").contains("encrypt", true)) throw SevenZip.Locked()
                throw SevenZip.Unsupported("this archive couldn't be unpacked: it may be damaged or only partly downloaded")
            } finally { runCatching { LibArchive.free(a) } }
        }
    }

    /** An ISO 9660 disc: each file on it read straight from its place on the disc. */
    private fun walkIso(ctx: Context, uri: Uri, visit: (String, Long, Boolean, java.io.InputStream) -> Boolean) {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            java.io.FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                val files = FormatReaders.isoFiles({ off, len ->
                    if (off < 0 || len <= 0 || off + len > ch.size()) null else {
                        val buf = java.nio.ByteBuffer.allocate(len); ch.position(off); while (buf.hasRemaining() && ch.read(buf) > 0) {}; buf.array() }
                }) ?: return
                for (f in files) {
                    val s = java.nio.channels.Channels.newInputStream(ch.position(f.offset))
                    if (!visit(f.path, f.size, false, Bounded(s, f.size))) break
                }
            }
        }
    }

    private fun rarLocked(ctx: Context, uri: Uri): Boolean = runCatching { walkArchive(ctx, uri) { _, _, _, _ -> false }; false }.getOrElse { it is SevenZip.Locked }
    private fun sevenLocked(ctx: Context, uri: Uri): Boolean = runCatching { walkArchive(ctx, uri) { _, _, _, _ -> false }; false }.getOrElse { it is SevenZip.Locked }

    private fun peek(b: java.io.BufferedInputStream, n: Int): ByteArray {
        b.mark(n + 16)
        val out = ByteArray(n); var got = 0
        while (got < n) { val r = b.read(out, got, n - got); if (r <= 0) break; got += r }
        b.reset()
        return out.copyOf(got)
    }

    /** "ustar" at byte 257 (POSIX and GNU tar). */
    internal fun isTar(h: ByteArray): Boolean = h.size >= 262 && String(h, 257, 5, Charsets.US_ASCII) == "ustar"

    private class Bounded(val src: java.io.InputStream, var left: Long) : java.io.InputStream() {
        override fun read(): Int { if (left <= 0) return -1; val r = src.read(); if (r >= 0) left--; return r }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val r = src.read(b, off, minOf(len.toLong(), left).toInt()); if (r > 0) left -= r; return r
        }
        override fun close() {}
        fun drain() { val buf = ByteArray(16 * 1024); while (left > 0) { if (read(buf, 0, buf.size) <= 0) break } }
    }

    private fun walkTar(ins: java.io.InputStream, visit: (String, Long, Boolean, java.io.InputStream) -> Boolean) {
        val h = ByteArray(512)
        var longName: String? = null
        while (true) {
            var got = 0
            while (got < 512) { val r = ins.read(h, got, 512 - got); if (r <= 0) return; got += r }
            if (h.all { it.toInt() == 0 }) return
            fun str(off: Int, len: Int): String { var e = off; while (e < off + len && h[e].toInt() != 0) e++; return String(h, off, e - off, Charsets.UTF_8) }
            val size = str(124, 12).trim().toLongOrNull(8) ?: 0L
            val type = h[156].toInt().toChar()
            val prefix = if (isTar(h)) str(345, 155) else ""
            val name = longName ?: (if (prefix.isNotEmpty()) "$prefix/" else "") + str(0, 100)
            longName = null
            val body = Bounded(ins, size)
            val keepGoing = when (type) {
                'L' -> { longName = String(body.readBytes(), Charsets.UTF_8).trimEnd('\u0000'); true }
                'x', 'g' -> true                         // pax headers: nothing a person would open
                else -> visit(name, size, type == '5' || name.endsWith("/"), body)
            }
            body.drain()
            val pad = (512 - size % 512) % 512
            var skip = pad
            while (skip > 0) { val r = ins.skip(skip); if (r <= 0) { if (ins.read() < 0) return; skip-- } else skip -= r }
            if (!keepGoing) return
        }
    }

    fun zipEntries(ctx: Context, uri: Uri): List<ZEntry> {
        val out = ArrayList<ZEntry>()
        walkArchive(ctx, uri) { name, size, dir, _ -> out.add(ZEntry(name, size, dir)); out.size < 200_000 }
        return out.sortedWith(compareBy({ !it.isDir }, { it.name }))
    }

    /** Pull one entry's bytes out of an archive (for previewing a file inside it). */
    fun zipEntryBytes(ctx: Context, uri: Uri, entryName: String, maxBytes: Int = 1_000_000): ByteArray? {
        var found: ByteArray? = null
        walkArchive(ctx, uri) { name, _, _, data ->
            if (name != entryName) return@walkArchive true
            val bos = java.io.ByteArrayOutputStream()
            val buf = ByteArray(32 * 1024); var total = 0
            while (total < maxBytes) {
                val r = data.read(buf); if (r <= 0) break
                bos.write(buf, 0, r); total += r
            }
            found = bos.toByteArray()
            false
        }
        return found
    }

    /** Pull the picked entries out in one pass into a fresh cache folder (same-named files in different folders kept
     *  apart as "name 2.ext"). Entries that try to climb out of the folder are skipped. */
    fun extractEntries(ctx: Context, uri: Uri, names: Set<String>): List<File> {
        val dir = File(ctx.cacheDir, "picked-${System.currentTimeMillis()}").apply { mkdirs() }
        val used = HashSet<String>(); val out = ArrayList<File>()
        runCatching {
            walkArchive(ctx, uri) { entry, _, isDir, data ->
                if (!isDir && entry in names) {
                    var name = entry.substringAfterLast('/').ifEmpty { "file" }
                    val base = name.substringBeforeLast('.', name); val ext = name.substringAfterLast('.', "")
                    var n = 2
                    while (name.lowercase() in used) { name = if (ext.isEmpty()) "$base $n" else "$base $n.$ext"; n++ }
                    used.add(name.lowercase())
                    val f = File(dir, name)
                    if (f.canonicalPath.startsWith(dir.canonicalPath)) { f.outputStream().use { data.copyTo(it) }; out.add(f) }
                }
                out.size < names.size
            }
        }
        return out
    }

    /** Extract the whole archive into a cache folder; returns the folder (for "extract & share"). */
    fun extractZip(ctx: Context, uri: Uri): File? {
        val dir = File(ctx.cacheDir, "extract-${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                ZipInputStream(ins).use { zis ->
                    var e = zis.nextEntry
                    while (e != null) {
                        val target = File(dir, e.name)
                        // Zip-slip guard: never let an entry escape the extract dir.
                        if (!target.canonicalPath.startsWith(dir.canonicalPath + File.separator)) { zis.closeEntry(); e = zis.nextEntry; continue }
                        if (e.isDirectory) target.mkdirs()
                        else { target.parentFile?.mkdirs(); target.outputStream().use { zis.copyTo(it) } }
                        zis.closeEntry(); e = zis.nextEntry
                    }
                }
            }
            return dir
        } catch (_: Exception) { return null }
    }

    fun copyToCache(ctx: Context, uri: Uri, ext: String): File? {
        return try {
            val f = File(ctx.cacheDir, "open-${System.currentTimeMillis()}.$ext")
            ctx.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
            f
        } catch (_: Exception) { null }
    }

    // ---- SQLite ----
    fun sqliteTables(dbFile: File): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null).use { c ->
                while (c.moveToNext()) {
                    val t = c.getString(0)
                    val n = try { db.rawQuery("SELECT COUNT(*) FROM \"$t\"", null).use { if (it.moveToFirst()) it.getInt(0) else 0 } } catch (_: Exception) { -1 }
                    out.add(t to n)
                }
            }
        } catch (_: Exception) {} finally { try { db?.close() } catch (_: Exception) {} }
        return out
    }

    fun sqliteRows(dbFile: File, table: String, limit: Int = 100): Pair<List<String>, List<List<String>>> {
        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
            db.rawQuery("SELECT * FROM \"$table\" LIMIT $limit", null).use { c ->
                val cols = c.columnNames.toList()
                val rows = ArrayList<List<String>>()
                while (c.moveToNext()) {
                    val r = ArrayList<String>(cols.size)
                    for (i in cols.indices) {
                        r.add(when (c.getType(i)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> "∅"
                            android.database.Cursor.FIELD_TYPE_BLOB -> "⟨blob ${c.getBlob(i)?.size ?: 0}B⟩"
                            else -> c.getString(i) ?: ""
                        })
                    }
                    rows.add(r)
                }
                return cols to rows
            }
        } catch (_: Exception) { return emptyList<String>() to emptyList() } finally { try { db?.close() } catch (_: Exception) {} }
    }

    // ---- APK ----
    @Suppress("DEPRECATION")
    fun apkInfo(ctx: Context, apkFile: File): ApkInfo? {
        val pm = ctx.packageManager
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
        val pi: PackageInfo = pm.getPackageArchiveInfo(apkFile.path, flags) ?: return null
        pi.applicationInfo?.let { it.sourceDir = apkFile.path; it.publicSourceDir = apkFile.path }
        val label = try { pi.applicationInfo?.loadLabel(pm)?.toString() ?: pi.packageName } catch (_: Exception) { pi.packageName }
        val perms = pi.requestedPermissions?.toList() ?: emptyList()
        val min = pi.applicationInfo?.minSdkVersion ?: 0
        val target = pi.applicationInfo?.targetSdkVersion ?: 0
        val vcode = if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        val sig = try {
            val digest = MessageDigest.getInstance("SHA-256")
            pi.signatures?.firstOrNull()?.let { digest.digest(it.toByteArray()).joinToString("") { b -> String.format("%02x", b) } } ?: "—"
        } catch (_: Exception) { "—" }
        return ApkInfo(label, pi.packageName ?: "—", pi.versionName ?: "—", vcode, min, target, perms.sorted(), sig)
    }

    // ---- media ----
    fun mediaMeta(ctx: Context, uri: Uri): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            fun add(label: String, key: Int, suffix: String = "") {
                val v = r.extractMetadata(key); if (!v.isNullOrBlank()) out.add(label to (v + suffix))
            }
            val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            if (durMs != null) out.add("Duration" to formatMs(durMs))
            add("Title", MediaMetadataRetriever.METADATA_KEY_TITLE)
            add("Artist", MediaMetadataRetriever.METADATA_KEY_ARTIST)
            add("Album", MediaMetadataRetriever.METADATA_KEY_ALBUM)
            add("Bitrate", MediaMetadataRetriever.METADATA_KEY_BITRATE)
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val hgt = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            if (!w.isNullOrBlank() && !hgt.isNullOrBlank()) out.add("Resolution" to "$w × $hgt")
        } catch (_: Exception) {} finally { try { r.release() } catch (_: Exception) {} }
        return out
    }

    fun videoFrame(ctx: Context, uri: Uri): Bitmap? {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(ctx, uri); r.getFrameAtTime(0) } catch (_: Exception) { null } finally { try { r.release() } catch (_: Exception) {} }
    }

    // ---- low-level + formatting ----
    private fun readBytes(ctx: Context, uri: Uri, maxBytes: Int): ByteArray {
        return try {
            ctx.contentResolver.openInputStream(uri)?.use { ins ->
                val bos = java.io.ByteArrayOutputStream()
                val buf = ByteArray(32 * 1024); var total = 0
                while (total < maxBytes) {
                    val r = ins.read(buf); if (r <= 0) break
                    bos.write(buf, 0, r); total += r
                }
                bos.toByteArray()
            } ?: ByteArray(0)
        } catch (_: Exception) { ByteArray(0) }
    }

    private fun looksLikeText(b: ByteArray): Boolean {
        if (b.isEmpty()) return false
        var printable = 0
        val n = minOf(b.size, 512)
        for (i in 0 until n) {
            val c = b[i].toInt() and 0xFF
            if (c == 0) return false // a NUL byte → treat as binary
            if (c in 0x20..0x7E || c == 0x09 || c == 0x0A || c == 0x0D) printable++
        }
        return printable.toDouble() / n > 0.85
    }

    private fun textLabel(ext: String): String = when (ext) {
        "md" -> "Markdown"; "log" -> com.handytools.app.I18n.t("Log file"); "kt" -> com.handytools.app.I18n.t("Kotlin source"); "java" -> com.handytools.app.I18n.t("Java source")
        "py" -> com.handytools.app.I18n.t("Python source"); "js", "ts" -> "JavaScript/TS source"; "html", "htm" -> "HTML"
        "css" -> "CSS"; "sh" -> com.handytools.app.I18n.t("Shell script"); "yml", "yaml" -> "YAML"; "ini", "cfg", "conf" -> "Config"
        "" -> "Text"; else -> "${ext.uppercase()} text"
    }

    private fun formatMs(ms: Long): String {
        val s = ms / 1000; return String.format("%d:%02d", s / 60, s % 60)
    }

    fun parseCsv(text: String, sep: Char = ','): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false; var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> when {
                    c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                    c == '"' -> inQuotes = false
                    else -> field.append(c)
                }
                c == '"' -> inQuotes = true
                c == sep -> { row.add(field.toString()); field.setLength(0) }
                c == '\n' -> { row.add(field.toString()); field.setLength(0); rows.add(ArrayList(row)); row.clear() }
                c == '\r' -> {}
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(ArrayList(row)) }
        return rows
    }

    private fun prettyJson(src: String): String {
        val sb = StringBuilder(); var indent = 0; var inStr = false; var i = 0
        fun nl() { sb.append('\n'); repeat(indent) { sb.append("  ") } }
        while (i < src.length) {
            val c = src[i]
            if (inStr) { sb.append(c); if (c == '\\' && i + 1 < src.length) { sb.append(src[i + 1]); i++ } else if (c == '"') inStr = false }
            else when (c) {
                '"' -> { inStr = true; sb.append(c) }
                '{', '[' -> { sb.append(c); indent++; nl() }
                '}', ']' -> { indent--; nl(); sb.append(c) }
                ',' -> { sb.append(c); nl() }
                ':' -> sb.append(": ")
                ' ', '\t', '\n', '\r' -> {}
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    private fun prettyXml(src: String): String {
        val sb = StringBuilder(); var indent = 0; var i = 0
        val t = src.replace(">", ">\n").replace("<", "\n<")
        for (line in t.split("\n")) {
            val l = line.trim(); if (l.isEmpty()) continue
            if (l.startsWith("</")) indent = maxOf(0, indent - 1)
            repeat(indent) { sb.append("  ") }; sb.append(l).append('\n')
            if (l.startsWith("<") && !l.startsWith("</") && !l.endsWith("/>") && !l.startsWith("<?") && !l.startsWith("<!") && l.contains(">") && !l.substringAfter(">").isNotBlank()) indent++
        }
        return sb.toString()
    }

    /** Try the OS image decoders first; if those can't (RAW, some exotic formats), fall back to the
     *  JPEG preview that cameras embed inside RAW files — that's how you view a RAW on a phone. */
    fun decodeImageSmart(ctx: Context, uri: Uri): Bitmap? {
        loadBitmap(ctx, uri, 2400)?.let { return it }
        psdBitmap(ctx, uri)?.let { return it }
        return rawEmbeddedPreview(ctx, uri)
    }

    /** A Photoshop file's flattened picture (FormatReaders.psd), scaled to at most 2400 px. */
    fun psdBitmap(ctx: Context, uri: Uri): Bitmap? = runCatching {
        val h = header(ctx, uri, 4)
        if (h.size < 4 || String(h, Charsets.ISO_8859_1) != "8BPS") return null
        val p = FormatReaders.psd(readBytes(ctx, uri, 200 * 1024 * 1024)) ?: return null
        val b = Bitmap.createBitmap(p.argb, p.width, p.height, Bitmap.Config.ARGB_8888)
        val k = 2400f / maxOf(p.width, p.height)
        if (k < 1f) Bitmap.createScaledBitmap(b, (p.width * k).toInt().coerceAtLeast(1), (p.height * k).toInt().coerceAtLeast(1), true) else b
    }.getOrNull()

    /** The files on an ISO disc, read a piece at a time (never the whole disc). */
    fun isoFiles(ctx: Context, uri: Uri): List<FormatReaders.DiscFile>? = runCatching {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            java.io.FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                FormatReaders.isoFiles({ off, len ->
                    if (off < 0 || len <= 0 || off + len > ch.size()) null else {
                        val buf = java.nio.ByteBuffer.allocate(len); ch.position(off)
                        while (buf.hasRemaining() && ch.read(buf) > 0) {}
                        buf.array()
                    }
                })
            }
        }
    }.getOrNull()

    /** Scan the file for the largest embedded JPEG (SOI … EOI) and decode it — works for most RAW. */
    fun rawEmbeddedPreview(ctx: Context, uri: Uri): Bitmap? {
        val b = readBytes(ctx, uri, 24 * 1024 * 1024)
        var best: Bitmap? = null; var bestPx = 0
        var i = 0
        while (i < b.size - 3) {
            if ((b[i].toInt() and 0xFF) == 0xFF && (b[i + 1].toInt() and 0xFF) == 0xD8 && (b[i + 2].toInt() and 0xFF) == 0xFF) {
                var j = i + 2
                while (j < b.size - 1) {
                    if ((b[j].toInt() and 0xFF) == 0xFF && (b[j + 1].toInt() and 0xFF) == 0xD9) { j += 2; break }
                    j++
                }
                val bmp = runCatching { android.graphics.BitmapFactory.decodeByteArray(b, i, j - i) }.getOrNull()
                if (bmp != null && bmp.width * bmp.height > bestPx) { best = bmp; bestPx = bmp.width * bmp.height }
                i = j
            } else i++
        }
        return best
    }

    private val PART get() = "\n\n— " + com.handytools.app.I18n.t("Showing the first part of a large file.") + " —"

    /** EPUB (and other zip e-books): pull the readable text out of the XHTML, in spine/name order. */
    fun ebookText(ctx: Context, uri: Uri): String {
        return try {
            val entries = zipEntries(ctx, uri).filter { !it.isDir && it.name.substringAfterLast('.', "").lowercase() in setOf("xhtml", "html", "htm") }
            if (entries.isEmpty()) return "(no readable text found — this e-book format isn't supported yet; try “Open with” a reader app)"
            val sb = StringBuilder()
            for (e in entries) {
                val bytes = zipEntryBytes(ctx, uri, e.name, 2_000_000) ?: continue
                sb.append(stripHtml(String(bytes, Charsets.UTF_8))).append("\n\n")
                if (sb.length > 2_000_000) { sb.append(PART); break }
            }
            sb.toString().trim().ifEmpty { "(this e-book had no extractable text)" }
        } catch (_: Exception) { "(couldn't read this e-book)" }
    }

    private fun stripHtml(html: String): String {
        val noScript = html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
        val text = noScript.replace(Regex("(?is)<(/p|/div|/h[1-6]|br|/li)[^>]*>"), "\n").replace(Regex("(?s)<[^>]+>"), " ")
        return text.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'").replace("&quot;", "\"")
            .replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n")
    }

    /** True only for a real EPUB: its "mimetype" entry must contain application/epub+zip (ODF files also
     *  have a "mimetype" entry, so we never classify them as books by presence alone). */
    private fun isEpub(ctx: Context, uri: Uri): Boolean = runCatching {
        val b = zipEntryBytes(ctx, uri, "mimetype", 128) ?: return false
        String(b, Charsets.UTF_8).trim().startsWith("application/epub+zip")
    }.getOrDefault(false)

    private fun officeDetail(ctx: Context, uri: Uri, ext: String): String? = runCatching {
        if (ext == "pptx") {
            val n = zipEntries(ctx, uri).count {
                it.name.startsWith("ppt/slides/slide", true) && it.name.endsWith(".xml", true)
            }
            if (n > 0) "$n slide${if (n == 1) "" else "s"}" else null
        } else null
    }.getOrNull()

    /** The first sheet of an Excel file as rows of cells: words, numbers and dates as a person reads them. Null when it isn't one. */
    fun sheetRows(ctx: Context, uri: Uri, most: Int = 1_100_000): List<List<String>>? = runCatching {
        oldOffice(ctx, uri)?.let { return OldOffice.xlsRows(it, most) }
        fun part(n: String) = zipEntryBytes(ctx, uri, n, 60_000_000)?.toString(Charsets.UTF_8)
        val names = zipEntries(ctx, uri).map { it.name }
        val sheet = names.filter { it.startsWith("xl/worksheets/sheet", true) && it.endsWith(".xml", true) }.minByOrNull { Regex("(\\d+)\\.xml").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 99 } ?: return null
        SheetXml.rows(part(sheet) ?: return null, part("xl/sharedStrings.xml"), part("xl/styles.xml"), most)
    }.getOrNull()

    /** Word / PowerPoint / Excel / OpenDocument: pull the readable text out of the right XML parts and
     *  return it in reading order. Keeps the File Viewer's promise — read the content, don't just list it. */
    fun officeText(ctx: Context, uri: Uri): String {
        oldOffice(ctx, uri)?.let { b -> return OldOffice.docText(b)?.takeIf { it.isNotBlank() } ?: "(this document had no extractable text)" }
        return try {
            val ext = displayName(ctx, uri).substringAfterLast('.', "").lowercase()
            val names = zipEntries(ctx, uri).filter { !it.isDir }.map { it.name }
            if (ext in setOf("pages", "numbers", "key")) {
                val sb = StringBuilder()
                names.filter { it.endsWith(".iwa", true) && !it.contains("Metadata", true) }.sortedBy { if (it.contains("Document", true)) 0 else 1 }.forEach { n ->
                    zipEntryBytes(ctx, uri, n, 40_000_000)?.let { FormatReaders.iwa(it) }?.let { sb.append(FormatReaders.iworkText(it)).append("\n\n") }
                    if (sb.length > 2_000_000) return sb.toString()
                }
                return sb.toString().trim().ifEmpty { "(no readable text found in this document — try “Open with” an office app)" }
            }
            val parts: List<String> = when (ext) {
                "docx" -> names.filter { it.equals("word/document.xml", true) }
                "pptx" -> names.filter { it.startsWith("ppt/slides/slide", true) && it.endsWith(".xml", true) }
                    .sortedBy { slideNum(it) }
                "xlsx" -> names.filter { it.equals("xl/sharedStrings.xml", true) }
                "odt", "ods", "odp" -> names.filter { it.equals("content.xml", true) }
                else -> names.filter { it.endsWith(".xml", true) && (it.contains("document", true) || it.contains("content", true) || it.startsWith("ppt/slides/", true)) }
            }
            if (parts.isEmpty()) return "(no readable text found in this document — try “Open with” an office app)"
            val sb = StringBuilder()
            for ((idx, n) in parts.withIndex()) {
                val bytes = zipEntryBytes(ctx, uri, n, 4_000_000) ?: continue
                if (ext == "pptx" && parts.size > 1) sb.append("— Slide ${idx + 1} —\n")
                sb.append(stripOfficeXml(String(bytes, Charsets.UTF_8))).append("\n\n")
                if (sb.length > 2_000_000) { sb.append(PART); break }
            }
            sb.toString().trim().ifEmpty { "(this document had no extractable text)" }
        } catch (_: Exception) { "(couldn't read this document)" }
    }

    /** A Word or Excel 97-2003 file's bytes (null for anything else, or one too big to read whole). */
    private fun oldOffice(ctx: Context, uri: Uri): ByteArray? = if (!OldOffice.isCompound(header(ctx, uri, 8)) || sizeOf(ctx, uri) > 80_000_000) null
        else runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()

    private fun slideNum(path: String): Int =
        Regex("slide(\\d+)\\.xml", RegexOption.IGNORE_CASE).find(path)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /** Strip OOXML/ODF tags to plain text, turning paragraph / line / string boundaries into whitespace so
     *  the extracted text keeps its shape (<w:t>, <a:t>, <t> hold the words; the rest is structure). */
    private fun stripOfficeXml(xml: String): String {
        val withBreaks = xml
            .replace(Regex("(?is)</(w:p|a:p|text:p|text:h|si)>"), "\n")
            .replace(Regex("(?is)<(w:br|a:br|text:line-break)[^>]*/?>"), "\n")
            .replace(Regex("(?is)<(w:tab|text:tab)[^>]*/?>"), "\t")
        val text = withBreaks.replace(Regex("(?s)<[^>]+>"), "")
        return text.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&apos;", "'").replace("&quot;", "\"").replace("&#39;", "'")
            .replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n")
    }

    private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif", "avif", "avifs",
        "ico", "jp2", "wbmp", "dds", "tga", "targa", "pbm", "pgm", "ppm", "pcx", "ras", "sgi", "xbm", "xpm", "jng", "mng")
    private val RAW_EXT = setOf("3fr", "arw", "bay", "cr2", "cr3", "crw", "dcr", "dng", "erf", "kdc", "mos",
        "mrw", "nef", "nrw", "orf", "pef", "raf", "raw", "rw2", "rwl", "sr2", "srf", "srw", "x3f")
    private val EBOOK_EXT = setOf("epub", "mobi", "azw", "azw3", "pdb", "kf8")
    private val EBOOK_LABEL = mapOf("epub" to "EPUB book", "mobi" to "Mobipocket book", "azw" to "Kindle book",
        "azw3" to "Kindle KF8 book", "pdb" to "Palm book", "kf8" to "Kindle KF8 book")
    private val OFFICE_EXT = setOf("docx", "pptx", "xlsx", "odt", "ods", "odp")
    private val OFFICE_MIME = mapOf(
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "odt" to "application/vnd.oasis.opendocument.text",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odp" to "application/vnd.oasis.opendocument.presentation")
    private val CSV_EXT = setOf("csv", "tsv", "psv", "ssv")
    private val AUDIO_EXT = setOf("mp3", "wav", "ogg", "oga", "m4a", "flac", "aac", "opus", "amr", "mid", "midi", "mka", "3ga", "ota", "imy", "wma", "aif", "aiff", "aifc", "caf", "weba")
    private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts")
    private val SQLITE_EXT = setOf("db", "sqlite", "sqlite3", "db3")
    private val ARCHIVE_LABEL = mapOf(
        "7z" to "7-Zip archive", "rar" to "RAR archive", "r00" to "RAR archive", "tar" to "TAR archive",
        "gz" to "Gzip archive", "gzip" to "Gzip archive", "tgz" to "Gzipped TAR", "bz2" to "Bzip2 archive",
        "bzip2" to "Bzip2 archive", "tbz" to "Bzip2 TAR", "tbz2" to "Bzip2 TAR", "xz" to "XZ archive",
        "txz" to "XZ TAR", "zst" to "Zstandard archive", "zstd" to "Zstandard archive", "tzst" to "Zstd TAR",
        "lz4" to "LZ4 archive", "lzma" to "LZMA archive", "lzh" to "LZH archive", "lha" to "LZH archive",
        "cab" to "Windows Cabinet", "arj" to "ARJ archive", "cpio" to "CPIO archive", "ar" to "Unix archive",
        "deb" to "Debian package", "rpm" to "RPM package", "cbr" to "Comic Book RAR", "cbz" to "Comic Book ZIP",
        "iso" to "ISO disc image", "dmg" to "macOS disk image", "img" to "Disk image", "vhd" to "Virtual hard disk",
        "vhdx" to "Hyper-V disk", "vmdk" to "VMware disk", "vdi" to "VirtualBox disk", "qcow" to "QEMU disk",
        "qcow2" to "QEMU disk", "wim" to "Windows image", "xar" to "XAR archive", "z" to "Unix compressed",
        "squashfs" to "SquashFS image", "ext4" to "Ext4 image", "ntfs" to "NTFS image", "fat" to "FAT image",
        "hfs" to "HFS+ image", "apfs" to "APFS image", "udf" to "UDF image", "chm" to "Compiled HTML Help")
    private val TEXT_EXT = setOf("txt", "text", "md", "log", "kt", "kts", "java", "py", "js", "ts", "html", "htm",
        "xhtml", "css", "scss", "sass", "less", "sh", "yml", "yaml", "ini", "cfg", "conf", "htaccess", "c", "cpp",
        "cxx", "cppm", "h", "rs", "go", "rb", "rbp", "php", "sql", "gradle", "groovy", "properties", "toml", "env",
        "gitignore", "lua", "swift", "dart", "scala", "pl", "r", "ada", "ahk", "as", "aspx", "bas", "bicep",
        "coffee", "cs", "f", "for", "f90", "haml", "lisp", "m", "makefile", "mk", "nim", "nsi", "pas", "ps1",
        "tcl", "vb", "wat", "xq", "xquery")

    private fun videoLabel(m: String) = when (m) { "video/mp4" -> "MP4 video"; "video/quicktime" -> "MOV video"; "video/webm" -> "WebM video"; "video/x-matroska" -> "MKV video"; "video/x-msvideo" -> "AVI video"; "video/x-flv" -> "Flash video"; "video/mpeg" -> "MPEG video"; "video/x-ms-wmv" -> "Windows Media video"; else -> "Video" }
    private fun audioLabel(m: String) = when (m) { "audio/aiff" -> "AIFF audio"; "audio/x-caf" -> "CAF audio"; "audio/x-ms-wma" -> "WMA audio"; "audio/webm" -> "WebM audio"; "audio/mpeg" -> "MP3 audio"; "audio/mp4" -> "M4A audio"; "audio/wav" -> "WAV audio"; "audio/flac" -> "FLAC audio"; "audio/ogg" -> "OGG audio"; "audio/amr" -> "AMR audio"; else -> "Audio" }
}

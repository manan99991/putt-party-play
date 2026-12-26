package com.handytools.app.tools.power

/** What a file is, from its first bytes. A name or a type another app gives can be wrong ("octet-stream", ".jpg" on a WebP). */
object FileSniff {
    fun mime(h: ByteArray): String? {
        fun at(i: Int, s: String) = h.size >= i + s.length && s.indices.all { h[i + it].toInt() and 0xFF == s[it].code }
        fun b(i: Int) = h.getOrNull(i)?.toInt()?.and(0xFF) ?: -1
        return when {
            at(0, "%PDF") -> "application/pdf"
            at(1, "PNG") && b(0) == 0x89 -> "image/png"
            b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF -> "image/jpeg"
            at(0, "GIF8") -> "image/gif"
            at(0, "RIFF") && at(8, "WEBP") -> "image/webp"
            at(0, "RIFF") && at(8, "WAVE") -> "audio/wav"
            at(0, "RIFF") && at(8, "AVI") -> "video/x-msvideo"
            at(0, "BM") && b(6) == 0 && b(7) == 0 && b(8) == 0 && b(9) == 0 -> "image/bmp"
            (at(0, "II*") && b(3) == 0) || (at(0, "MM") && b(2) == 0 && b(3) == 0x2A) -> "image/tiff"
            at(4, "ftyp") -> {
                val brand = String(h, 8, minOf(4, h.size - 8).coerceAtLeast(0), Charsets.ISO_8859_1)
                when {
                    brand.startsWith("avi") -> "image/avif"
                    brand in setOf("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1") -> if (String(h, Charsets.ISO_8859_1).contains("avif")) "image/avif" else "image/heic"
                    brand.startsWith("M4A") || brand.startsWith("M4B") -> "audio/mp4"
                    brand.startsWith("3g") -> null                 // sound or video: the phone says which
                    brand.startsWith("qt") -> "video/quicktime"
                    else -> null                                   // an MP4 can hold only sound, so the phone's own word counts
                }
            }
            at(0, "ID3") || (b(0) == 0xFF && b(1) in setOf(0xFB, 0xF3, 0xF2)) -> "audio/mpeg"
            at(0, "fLaC") -> "audio/flac"
            at(0, "OggS") -> "audio/ogg"
            b(0) == 0x1A && b(1) == 0x45 && b(2) == 0xDF && b(3) == 0xA3 -> if (String(h, Charsets.ISO_8859_1).contains("webm")) "video/webm" else "video/x-matroska"
            at(0, "#!AMR") -> "audio/amr"
            // 26 Dec (bug hunt): readable kinds that were trusted by name, called damaged or shown as raw data.
            at(0, "FORM") && (at(8, "AIFF") || at(8, "AIFC")) -> "audio/aiff"
            at(0, "caff") -> "audio/x-caf"
            at(0, "FLV") && b(3) == 1 -> "video/x-flv"
            b(0) == 0 && b(1) == 0 && b(2) == 1 && (b(3) == 0xBA || b(3) == 0xB3) -> "video/mpeg"
            at(0, ".RMF") -> "video/vnd.rn-realvideo"
            ASF.indices.all { b(it) == ASF[it] } -> if (has(h, ASF_VIDEO)) "video/x-ms-wmv" else if (has(h, ASF_AUDIO)) "audio/x-ms-wma" else "video/x-ms-asf"
            b(0) == 0x37 && b(1) == 0x7A && b(2) == 0xBC && b(3) == 0xAF && b(4) == 0x27 && b(5) == 0x1C -> "application/x-7z-compressed"
            else -> null
        }
    }
    private val ASF = intArrayOf(0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11)
    private val ASF_VIDEO = intArrayOf(0xC0, 0xEF, 0x19, 0xBC, 0x4D, 0x5B, 0xCF, 0x11, 0xA8, 0xFD, 0x00, 0x80, 0x5F, 0x5C, 0x44, 0x2B)
    private val ASF_AUDIO = intArrayOf(0x40, 0x9E, 0x69, 0xF8, 0x4D, 0x5B, 0xCF, 0x11, 0xA8, 0xFD, 0x00, 0x80, 0x5F, 0x5C, 0x44, 0x2B)
    private fun has(h: ByteArray, sig: IntArray): Boolean = (0..h.size - sig.size).any { i -> sig.indices.all { (h[i + it].toInt() and 0xFF) == sig[it] } }
    /** Kinds that are ZIPs inside: a ZIP said to be one of them stays that; any other ZIP is a ZIP (one called .pdf too). */
    private val ZIPPED = listOf("zip", "openxmlformats", "opendocument", "epub", "java-archive", "android.package", "cbz", "comicbook", "xpsdocument", "x-xpinstall", "vnd.apple.keynote", "vnd.apple.pages", "vnd.apple.numbers")
    private val OLE = listOf("msword", "vnd.ms-", "x-ole", "x-msi", "vnd.visio", "x-hwp")

    /** How many first bytes to read: enough for a WMA/WMV's stream list. */
    const val HEAD = 4096

    /** The phone's or sender's word, put right by the first bytes: an MP4 called .webm (or video/webm) is an MP4. */
    fun corrected(said: String, h: ByteArray?): String {
        if (h == null) return said
        mime(h)?.let { return it }
        fun b(i: Int) = h.getOrNull(i)?.toInt()?.and(0xFF) ?: -1
        if (b(0) == 0x50 && b(1) == 0x4B && (b(2) == 3 && b(3) == 4 || b(2) == 5 && b(3) == 6)) return if (ZIPPED.any { it in said }) said else "application/zip"
        if (OldOffice.isCompound(h)) return if (OLE.any { it in said }) said else "application/x-ole-storage"
        if (!isMp4(h)) return said
        return when {
            said.startsWith("audio/") -> if (said == "audio/mp4" || said == "audio/3gpp") said else "audio/mp4"
            said in setOf("video/mp4", "video/3gpp", "video/3gpp2", "video/quicktime") -> said
            else -> "video/mp4"
        }
    }
    fun isMp4(h: ByteArray): Boolean = h.size >= 8 && String(h, 4, 4, Charsets.ISO_8859_1) == "ftyp"
}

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
            else -> null
        }
    }
    /** An MP4 with no word from the sender or the phone is a video. */
    /** The phone's or sender's word, put right by the first bytes: an MP4 called .webm (or video/webm) is an MP4. */
    fun corrected(said: String, h: ByteArray?): String {
        if (h == null) return said
        mime(h)?.let { return it }
        if (!isMp4(h)) return said
        return when {
            said.startsWith("audio/") -> if (said == "audio/mp4" || said == "audio/3gpp") said else "audio/mp4"
            said in setOf("video/mp4", "video/3gpp", "video/3gpp2", "video/quicktime") -> said
            else -> "video/mp4"
        }
    }
    fun isMp4(h: ByteArray): Boolean = h.size >= 8 && String(h, 4, 4, Charsets.ISO_8859_1) == "ftyp"
}

package com.handytools.app.tools

/** Readable file names (the iPhone's AudioIntake.cleanName): a file downloaded from the web often keeps its web-encoded name. */
object FileNames {
    private val HEX = Regex("%[0-9A-Fa-f]{2}")

    /** "Jay%2520Final%2520Song_v2.mp3" → "Jay Final Song v2.mp3". A real percent sign ("50% off.pdf") is kept. Pure. */
    fun clean(name: String): String {
        var t = name
        for (i in 0 until 3) {                                  // some names are encoded twice or more
            if (!HEX.containsMatchIn(t)) break
            t = decode(t) ?: break
        }
        return t.replace('_', ' ').trim()
    }

    /** One round of percent decoding as UTF-8; null when it isn't valid (then the name is left as it was). */
    private fun decode(s: String): String? {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val v = if (s[i] == '%' && i + 2 < s.length) s.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (v != null) { out.write(v); i += 3 } else {
                val n = Character.charCount(s.codePointAt(i))
                out.write(s.substring(i, i + n).toByteArray()); i += n
            }
        }
        return runCatching {
            Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString()
        }.getOrNull()?.filter { it >= ' ' }
    }
}

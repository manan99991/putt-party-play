package com.handytools.app.ui

import android.graphics.Paint

/** An older phone's emoji font lacks the newer ones and draws an empty box. Those are left out of names, and swapped in pictures. */
object OldEmoji {
    private val pen = Paint()
    private val known = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    fun has(e: String): Boolean = known.getOrPut(e) { pen.hasGlyph(e) }

    /** The words without an emoji this phone can't draw. */
    fun words(s: String): String {
        if (s.none { it.isSurrogate() }) return s
        val out = StringBuilder(); var i = 0; var cut = false
        while (i < s.length) {
            val c = s.codePointAt(i); val n = Character.charCount(c)
            if (c >= 0x1F900 && !has(s.substring(i, i + n))) cut = true else out.append(s, i, i + n)
            i += n
        }
        return if (cut) out.toString().trim() else s
    }
}

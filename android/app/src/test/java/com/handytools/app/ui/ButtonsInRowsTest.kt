package com.handytools.app.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * HPrimaryButton and HSecondaryButton fill the width they are given. In a Row, one without a weight takes all of it and pushes the
 * rest off the screen (Long Screenshot, 23 Dec). Each one standing straight in a Row says how much is its own.
 */
class ButtonsInRowsTest {
    private fun end(s: String, from: Int, open: Char, close: Char): Int {
        var d = 1; var k = from; var quote = false
        while (d > 0 && k < s.length) { val c = s[k]; if (quote) { if (c == '\\') k++ else if (c == '"') quote = false } else when (c) { '"' -> quote = true; open -> d++; close -> d-- }; k++ }
        return k
    }
    private val row = Regex("(?<![A-Za-z.])Row( \\{|\\()"); private val button = Regex("(?<![A-Za-z.])H(Primary|Secondary)Button\\(")
    private val nest = Regex("(?<![A-Za-z.])(Column|Row|Box|FlowRow|ChipRow|ChipFlow|HCard)\\b[^{\\n]*\\{"); private val sized = Regex("weight\\(|width\\(|size\\(|widthIn\\(|modifier\\b(?!\\s*=)")
    fun loose(s: String): List<String> {
        val out = ArrayList<String>()
        for (m in row.findAll(s)) {
            var i = m.range.last + 1
            if (s[m.range.last] == '(') { i = end(s, i, '(', ')'); while (i < s.length && s[i].isWhitespace()) i++; if (i >= s.length || s[i] != '{') continue; i++ }
            val body = s.substring(i, end(s, i, '{', '}') - 1)
            for (b in button.findAll(body)) {
                if (nest.findAll(body.substring(0, b.range.first)).any { end(body, it.range.last + 1, '{', '}') > b.range.first }) continue
                val said = body.substring(b.range.last + 1, end(body, b.range.last + 1, '(', ')'))
                if (!sized.containsMatchIn(said)) out += (s.substring(0, i + b.range.first).count { it == '\n' } + 1).toString() + " " + said.take(50)
            }
        }
        return out
    }
    @Test fun aLooseButtonIsSeen() {
        assertEquals(1, loose("Row(Modifier) { HPrimaryButton(\"Go\") { } }").size); assertEquals(0, loose("Row { HPrimaryButton(\"Go\", Modifier.weight(1f)) { } }").size)
        assertEquals(0, loose("Row { Column(Modifier.weight(1f)) { HPrimaryButton(\"Go\") { } } }").size)
    }
    @Test fun everyButtonInARowHasItsRoom() {
        val bad = listOf("src/main/java", "src/health/java").flatMap { d -> File(d).walkTopDown().filter { it.extension == "kt" && it.name != "Theme.kt" }.flatMap { f -> loose(f.readText()).map { f.name + ":" + it } } }
        assertEquals("Give these Modifier.weight(1f)", emptyList<String>(), bad)
    }
}

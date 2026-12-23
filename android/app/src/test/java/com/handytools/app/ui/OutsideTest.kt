package com.handytools.app.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** Nothing opens another app with nothing around it: on a phone without that app Tenzy closed (Rate Tenzy, 23 Dec). */
class OutsideTest {
    @Test fun everyWayOutIsGuarded() {
        val bare = ArrayList<String>()
        File("src/main/java").walkTopDown().filter { it.extension == "kt" && it.name != "Outside.kt" }.forEach { f ->
            val s = f.readText()
            for (m in Regex("(?<![A-Za-z])startActivity\\(").findAll(s)) {
                var depth = 0; var ok = false; var k = m.range.first - 1; val end = maxOf(0, k - 600)
                while (k > end && !ok) { if (s[k] == '}') depth++ else if (s[k] == '{') { if (depth > 0) depth-- else if (Regex("(runCatching|try)\\s*$").containsMatchIn(s.substring(maxOf(0, k - 20), k))) ok = true }; k-- }
                if (!ok) bare += f.name + ":" + (s.substring(0, m.range.first).count { it == '\n' } + 1)
            }
        }
        assertEquals("Use Outside.open for these", emptyList<String>(), bare)
    }
}

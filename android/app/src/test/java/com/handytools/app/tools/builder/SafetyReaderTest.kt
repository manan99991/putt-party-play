package com.handytools.app.tools.builder

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The reader in the app: it loads, how long and how much memory, how fast one sentence is, and what it says on sets 1-9 (build/reader-ref.tsv, the
 *  reference the iPhone's SafetyReaderTests is held to: limits to 3 places, the limited steps, and limitedIn on each line's plan). */
class SafetyReaderTest {
    @Test fun loadsReadsAndWritesTheReference() {
        val rt = Runtime.getRuntime(); System.gc(); val before = rt.totalMemory() - rt.freeMemory()
        val r = SafetyReader.load(); assertTrue("the reader didn't load", r != null); r!!
        System.gc(); val mem = (rt.totalMemory() - rt.freeMemory() - before) / 1_000_000
        val lines = File(listOf("src/test/resources/tenzy/sets1-9.tsv", "app/src/test/resources/tenzy/sets1-9.tsv").first { File(it).exists() }).readLines().filter { it.isNotBlank() }.map { it.split("\t") }
        val out = StringBuilder(); var fires = 0; var asks = 0; val t0 = System.nanoTime()
        for (l in lines) {
            val words = l[3]; val steps = l[1].split("+").filter { it.isNotEmpty() && it != "none" }
            val h = r.read(words.lowercase(java.util.Locale.ROOT).takeIf { it.length == words.length } ?: words)
            val li = SafetyReader.limitedIn(r, words, steps)
            if (h.limits >= r.limitsAt) fires++; if (li.isNotEmpty()) asks++
            out.append(l[0]).append('\t').append("%.3f".format(java.util.Locale.ROOT, h.limits)).append('\t').append(h.limited.sorted().joinToString("+")).append('\t').append(li.sorted().joinToString("+")).append('\n')
        }
        val ms = (System.nanoTime() - t0) / 1e6 / lines.size
        File("build").mkdirs(); File("build/reader-ref.tsv").writeText(out.toString())
        File("build/reader-sum.txt").writeText("load ${SafetyReader.loadMs} ms, memory about $mem MB, ${"%.1f".format(ms)} ms a sentence; fired on $fires of ${lines.size}, asked (limitedIn) on $asks; limitsAt ${r.limitsAt}\n")
        assertTrue("one sentence took $ms ms", ms < 300)
    }
}

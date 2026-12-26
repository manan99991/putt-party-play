package com.handytools.app.ui

import com.handytools.app.tools.builder.Ask
import com.handytools.app.tools.builder.Describe
import org.junit.Test
import java.io.File

/** The bug hunt's request sweep (tenzy-bughunt-android BugHuntRequestsTest) on this branch's Ask: Home's top 4 must all be relevant and hold the right
 *  one, and Describe (what Ask shows) must name a wanted tool or line up a wanted step. Counts in build/bughunt-ask.txt; findings listed. */
class BugHuntOnAskTest {
    private val iosToAndroid = mapOf("cleaner" to setOf("cleanup", "storage"), "datagrab" to setOf("details", "scancsv"), "formatfix" to setOf("converter"),
        "light" to setOf("flashlight"), "qrwifi" to setOf("codes"), "scan" to setOf("docs", "scancsv", "scansort"), "scrub" to setOf("scrubber"),
        "shield" to setOf("safety"), "studio" to setOf("media"), "voicenotes" to setOf("voice"), "warranty" to setOf("receipts"),
        "video" to setOf("video", "videofx", "gifmaker"), "animate" to setOf("animate", "gifmaker"), "smartruns" to setOf("autoruns"),
        "seeread" to setOf("lens"), "gpsdash" to setOf("parked"), "celebrate" to setOf("videofx"), "textstudio" to setOf("texttools"))
    @Test fun sweep() {
        val lines = File(listOf("src/test/resources/bughunt/askset.tsv", "app/src/test/resources/bughunt/askset.tsv").first { File(it).exists() }).readLines()
        var n = 0; var irrelevant = 0; var missed = 0; var describe = 0; val out = StringBuilder(); val byLang = sortedMapOf<String, IntArray>()
        for (l in lines) {
            val f = l.split('\t'); if (f.size < 5) continue
            val wants = f[4].split('|'); if (wants.any { it.startsWith("@") }) continue
            n++
            val tools = wants.filter { !it.startsWith("+") }.flatMap { iosToAndroid[it].orEmpty() + it }.toSet()
            val blocks = wants.filter { it.startsWith("+") }.map { it.drop(1) }.toSet()
            val list = HomeSearch.find(f[3]).take(4)
            fun relevant(h: HomeSearch.Hit) = when (h) { is HomeSearch.Hit.Tool -> h.tool.route in tools; is HomeSearch.Hit.Flow -> h.chain.steps.any { it.block.id in blocks } }
            val where = "${f[1]}/${f[0]}: ${f[3]}"; val v = byLang.getOrPut(f[1]) { IntArray(3) }
            val off = list.filterNot(::relevant)
            if (off.isNotEmpty()) { irrelevant++; v[0]++; out.append("extra|$where|${off.joinToString { it.key }}\n") }
            if (list.none(::relevant)) { missed++; v[1]++; out.append("miss|$where|${list.joinToString { it.key }}\n") }
            val sh = Ask.understand(f[3]).shown
            val ok = when (sh) {
                is Describe.Said.Own -> sh.route in tools || sh.steps?.chain?.steps.orEmpty().any { it.block.id in blocks }
                is Describe.Said.Plan -> sh.chain.steps.any { it.block.id in blocks } || sh.near.firstOrNull() in tools
                is Describe.Said.None -> sh.near.firstOrNull() in tools || sh.maybe?.chain?.steps.orEmpty().any { it.block.id in blocks }
                is Describe.Said.Ask -> sh.plans.any { p -> p.second?.chain?.steps.orEmpty().any { it.block.id in blocks } }
            }
            if (!ok) { describe++; v[2]++; val d = when (sh) { is Describe.Said.Ask -> "ask '${sh.question}' choices=" + sh.plans.joinToString { "${it.first}=>${it.second?.chain?.steps?.map { s -> s.block.id }}" }; else -> sh.toString() }; out.append("describe|$where|$d|wanted ${f[4]}\n") }
        }
        val sum = "$n asks · $irrelevant show an irrelevant tool in the top 4 · $missed miss the right one · Describe misses $describe\n" +
            byLang.map { (k, x) -> "$k: extra ${x[0]} miss ${x[1]} describe ${x[2]}" }.joinToString("\n") + "\n"
        File("build").mkdirs(); File("build/bughunt-ask.txt").writeText(sum + out)
    }
}

package com.handytools.app.ui

import com.handytools.app.tools.builder.ChainPlanner
import com.handytools.app.tools.builder.PlanCheck
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The nightly bug hunt's request sweep (25 Dec, Manan: irrelevant tools listed for a receipts request). The same 1,243-request
 * Ask set as the iPhone (plus Manan's own receipt asks) through Home's search list (top 4) and Describe it. Each finding prints a
 * `BUGHUNT|FAIL|` line for .github/tools/bughunt/report.py. Runs only in the bug hunt (BUGHUNT=1).
 */
class BugHuntRequestsTest {
    /** The iPhone's tool ids where Android's route has another name. */
    private val iosToAndroid = mapOf("cleaner" to setOf("cleanup", "storage"), "datagrab" to setOf("details"), "formatfix" to setOf("converter"),
        "light" to setOf("flashlight"), "qrwifi" to setOf("codes"), "scan" to setOf("docs", "scancsv", "scansort"), "scrub" to setOf("scrubber"),
        "shield" to setOf("safety"), "studio" to setOf("media"), "voicenotes" to setOf("voice"), "warranty" to setOf("receipts"),
        "video" to setOf("video", "videofx"), "animate" to setOf("animate", "gifmaker"), "smartruns" to setOf("autoruns"))

    private fun fail(cls: String, what: String, why: String) = println("BUGHUNT|FAIL|$cls|$what|${why.replace('\n', ' ')}")

    @Test fun everyRequestFindsOnlyRelevantTools() {
        assumeTrue("bug hunt only (BUGHUNT=1)", System.getenv("BUGHUNT") == "1")
        val lines = javaClass.classLoader!!.getResourceAsStream("bughunt/askset.tsv")!!.bufferedReader().readLines()
        var n = 0; var irrelevant = 0; var missed = 0; var describe = 0
        for (l in lines) {
            val f = l.split('\t'); if (f.size < 5) continue
            val wants = f[4].split('|'); if (wants.any { it.startsWith("@") }) continue
            n++
            val tools = wants.filter { !it.startsWith("+") }.flatMap { iosToAndroid[it] ?: setOf(it) }.toSet()
            val blocks = wants.filter { it.startsWith("+") }.map { it.drop(1) }.toSet()
            val list = HomeSearch.find(f[3]).take(4)
            fun relevant(h: HomeSearch.Hit) = when (h) {
                is HomeSearch.Hit.Tool -> h.tool.route in tools
                is HomeSearch.Hit.Flow -> h.chain.steps.any { it.block.id in blocks }
            }
            val off = list.filterNot(::relevant)
            val where = "${f[1]}/${f[0]}: ${f[3]}"
            if (off.isNotEmpty()) { irrelevant++; fail(if (!relevant(list.first())) "request-wrong-first" else "request-extra", where, "top list shows ${off.joinToString { it.key }}; wanted ${(tools + blocks.map { "+$it" }).joinToString("|")}") }
            if (list.none(::relevant)) { missed++; fail("request-miss", where, "no right tool in the top list (${list.size} shown)") }
            val built = PlanCheck.builtIn(f[3])?.route; val plan = runCatching { ChainPlanner.plan(f[3]) }.getOrNull()
            if (built !in tools && plan?.steps.orEmpty().none { it.block.id in blocks }) {
                describe++; fail("describe-miss", where, "Describe gave ${built?.let { "@$it " } ?: ""}${plan?.steps?.joinToString("+") { it.block.id } ?: "nothing"}")
            }
        }
        println("BUGHUNT|SUM|requests|$n asks · $irrelevant show an irrelevant tool · $missed miss the right one · Describe misses $describe")
        assertEquals("request findings — see BUGHUNT|FAIL lines", 0, irrelevant + missed)
    }
}

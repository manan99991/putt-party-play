package com.handytools.app.tools.builder

import com.handytools.app.ui.MeaningSearch
import com.handytools.app.ui.searchTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The iPhone's AskTests on Android routes. ask-cases.tsv (made by .github/ask-lab/intents.py, shared with the iPhone): 1243 realistic requests in
 * nine languages, terse / polite / rambling / spoken / typos / saved tools' names, 30% held out. Right = the first answer is a wanted tool, the
 * steps lined up hold a wanted step, or the named saved tool. Search and Describe must name the same first tool. The report goes to
 * build/ask-report.txt (the CI prints it as ASK| lines).
 */
class AskTest {
    /** held: never tuned on (the honest number). The list is qa/ask/cases.tsv -> AskCasesData.kt (python3 qa/ask/gen.py), the iPhone's too. */
    data class Case(val held: Boolean, val style: String, val lang: String, val ask: String, val want: String)
    private val all = AskCasesData.all
    private fun chain(s: Describe.Said): Chain? = when (s) {
        is Describe.Said.Plan -> s.chain; is Describe.Said.Own -> s.steps?.chain; is Describe.Said.None -> s.maybe?.chain; is Describe.Said.Ask -> null
    }
    /** null = right, else the kind of miss. */
    private fun miss(c: Case): Pair<String?, String> {
        val a = Ask.understand(c.ask, flows = custom)
        val got = chain(a.said)?.steps?.map { it.block.id } ?: emptyList()
        val what = "${a.best?.kind}:${a.best?.id} steps=$got others=${a.others.map { it.id }}"
        if (c.want.startsWith("@")) { val id = custom.first { it.name == c.want.drop(1) }.id; return (if (a.best?.id == id) null else "custom tool not first") to what }
        val w = wanted(c.want); val tools = w.filter { !it.startsWith("+") }.toSet(); val steps = w.filter { it.startsWith("+") }.map { it.drop(1) }.toSet()
        val best = a.best ?: return "no answer" to what
        val ok = when (best.kind) {
            Ask.Kind.STEPS -> got.any { it in steps } || a.topTool in tools
            Ask.Kind.TOOL -> best.id in tools
            Ask.Kind.FLOW -> false
        }
        if (ok) return null to what
        return (when { best.kind == Ask.Kind.STEPS -> "wrong steps"; best.kind == Ask.Kind.FLOW -> "saved tool not asked for"; tools.isEmpty() -> "tool, steps wanted"; else -> "wrong tool" }) to what
    }

    private fun missKind(c: Case): String {
        val a = Ask.understand(c.ask)
        return when (a.best?.kind) { null -> "nothing"; Ask.Kind.STEPS -> "steps-miss"; Ask.Kind.FLOW -> "flow"; else -> "wrong-tool" }
    }
    @Test fun rightToolOrSteps() {
        val by = HashMap<String, IntArray>()
        for (c in all) {
            val (ok, got) = right(c)
            val set = if (c.held) "held" else "train"
            for (k in listOf("style:" + c.style, "lang:" + c.lang, "all", set, "$set/lang:${c.lang}", "$set/style:${c.style}")) { val v = by.getOrPut(k) { IntArray(2) }; v[1]++; if (ok) v[0]++ }
            if (!ok) { val m = missKind(c); by.getOrPut("miss:$m") { IntArray(2) }.let { it[0]++; it[1]++ }; println("ASK| wrong: [$set/${c.style}/${c.lang}/$m] ${c.ask} -> $got, wanted ${c.want}") }
        }
        by.toSortedMap().forEach { (k, v) -> println("ASK| $k: ${v[0]}/${v[1]} = ${Math.round(v[0] * 100.0 / v[1])}%") }
        // The gate stays where the engine was tuned (the first 110); the held-out number is reported, 95% is the goal.
        val first = all.take(110); val en = first.filter { it.lang == "en" }
        val enRight = en.count { right(it).first }; val allRight = first.count { right(it).first }
        assertTrue("English $enRight/${en.size}", enRight >= en.size * 0.85)
        assertTrue("All $allRight/${first.size}", allRight >= first.size * 0.75)
    }
    @Test fun searchAndDescribeAgree() {
        val differ = mutableListOf<String>(); var n = 0
        for (c in all) {
            if (c.style == "custom" || MeaningSearch.core(PlanReader.english(c.ask)).size < 2) continue
            val t = Ask.understand(c.ask).topTool ?: continue
            n++
            val s = searchTools(c.ask).firstOrNull()?.route
            if (s != t) differ += "${c.ask}: search $s, describe $t"
        }
        File("build").mkdirs(); File("build/ask-agree.txt").writeText("agree: ${n - differ.size}/$n\n" + differ.joinToString("\n") + "\n")
        assertEquals(emptyList<String>(), differ)
    }
}

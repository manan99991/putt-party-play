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
    data class Case(val style: String, val lang: String, val held: Boolean, val ask: String, val want: String)
    private val all: List<Case> = File(listOf("src/test/resources/ask-cases.tsv", "app/src/test/resources/ask-cases.tsv").first { File(it).exists() }).readLines()
        .filter { it.isNotBlank() }.map { val f = it.split("\t"); Case(f[0], f[1], f[2] == "held", f[3], f[4]) }
    /** Routes Android calls the iPhone's tools by. */
    private val android = mapOf("scan" to "docs", "studio" to "media", "scrub" to "scrubber", "formatfix" to "converter", "qrwifi" to "codes", "warranty" to "receipts",
        "cleaner" to "cleanup|storage", "seeread" to "lens", "voicenotes" to "voice", "gpsdash" to "parked", "shield" to "safety", "celebrate" to "videofx",
        "datagrab" to "scancsv", "textstudio" to "texttools", "light" to "flashlight", "video" to "gifmaker")
    private fun wanted(w: String) = w.split("|").flatMap { p -> listOf(p) + (android[p]?.split("|") ?: emptyList()) }.toSet()
    /** The saved tools a person might have made, each one step. */
    private val custom: List<Chain> = all.filter { it.style == "custom" }.mapIndexed { i, c -> Chain("mine-$i", c.want.drop(1), listOf(Step(Block.READ_TEXT))) }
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
            Ask.Kind.FLOW -> custom.firstOrNull { it.id == best.id }?.steps?.any { it.block.id in steps } ?: false
        }
        if (ok) return null to what
        return (when { best.kind == Ask.Kind.STEPS -> "wrong steps"; best.kind == Ask.Kind.FLOW -> "saved tool not asked for"; tools.isEmpty() -> "tool, steps wanted"; else -> "wrong tool" }) to what
    }

    @Test fun rightToolOrSteps() {
        val by = sortedMapOf<String, IntArray>(); val kinds = sortedMapOf<String, Int>(); val lines = mutableListOf<String>()
        for (c in all) {
            val (m, what) = miss(c)
            for (k in listOf("all", "split:" + (if (c.held) "held" else "open"), "style:" + c.style, "lang:" + c.lang)) { val v = by.getOrPut(k) { IntArray(2) }; v[1]++; if (m == null) v[0]++ }
            if (m != null) { kinds[m] = (kinds[m] ?: 0) + 1; lines += "miss [$m] [${c.style}/${c.lang}${if (c.held) "/held" else ""}] ${c.ask} -> $what, wanted ${c.want}" }
        }
        val report = by.map { (k, v) -> "$k: ${v[0]}/${v[1]} = ${"%.1f".format(v[0] * 100.0 / v[1])}%" } + kinds.map { (k, n) -> "misses of kind '$k': $n" } + lines
        File("build").mkdirs(); File("build/ask-report.txt").writeText(report.joinToString("\n") + "\n"); report.forEach { println("ASK| $it") }
        val a = by["all"]!!
        assertTrue("all ${a[0]}/${a[1]} under 95%", a[0] >= a[1] * 0.95)
    }

    /** What each channel says for a few hard ones, into build/ask-why.txt (read by the lab). */
    @Test fun why() {
        val out = listOf("turn on the torch", "flashlight please", "how long is this table", "sharpen a blurry picture", "make a rnigtone from this song", "me ajude a decidir entre duas opções", "me rappeler où je me suis garé", "fazer uma figurinha do meu cachorro", "aiutami a scegliere tra due opzioni").map { q ->
            val r = Describe.read(Ask.english(q))
            val d = when (r) { is Describe.Said.Own -> "own:${r.route} near=${r.near}"; is Describe.Said.Plan -> "plan:${r.chain.steps.map { it.block.id }} sure=${r.sure} near=${r.near}"; is Describe.Said.None -> "none near=${r.near}"; is Describe.Said.Ask -> "ask" }
            "$q | en='${Ask.english(q)}' | rules=$d | near=${NearTools.ranked(Ask.english(q)).take(3)} | words=${Ask.hits(Ask.english(q), emptyList()).take(3).map { it.id + ":" + "%.2f".format(it.score) }}"
        }
        File("build").mkdirs(); File("build/ask-why.txt").writeText(out.joinToString("\n") + "\n")
    }

    @Test fun searchAndDescribeAgree() {
        val differ = mutableListOf<String>(); var n = 0
        for (c in all) {
            if (c.style == "custom" || MeaningSearch.core(PlanReader.english(c.ask)).size < 2) continue
            // The tool the Describe page puts first: its own tool, or the first of the closest ones.
            val t = when (val sh = Ask.understand(c.ask).shown) { is Describe.Said.Own -> sh.route; is Describe.Said.None -> sh.near.firstOrNull(); else -> null } ?: continue
            n++
            val s = searchTools(c.ask).firstOrNull()?.route
            if (s != t) differ += "${c.ask}: search $s, describe $t"
        }
        File("build").mkdirs(); File("build/ask-agree.txt").writeText("agree: ${n - differ.size}/$n\n" + differ.joinToString("\n") + "\n")
        assertEquals(emptyList<String>(), differ)
    }

    /** Manan's own words (25 Dec, 1.2.71 showed "Watermark my ID" and "Hear the words in a photo"): the receipts-to-expense-sheet job first, and only
     *  receipt / expense tools on the list. */
    @Test fun receiptsFromTheLastDayIntoMyExcelSheet() {
        val ask = "Build me an app that can scan my receipts in the last 24 hours, identify the expense and put them in my Excel sheet"
        val receiptJobs = setOf("receipts", "scancsv", "f-receipt-run", "f-receipt-to-row", "f-table-to-sheet", "steps")
        val a = Ask.understand(ask, flows = ChainTemplates.listed)
        val steps = chain(a.said)?.steps?.map { it.block.id } ?: emptyList()
        File("build").mkdirs(); File("build/ask-manan.txt").writeText("best ${a.best} others ${a.others} steps $steps\nsearch ${com.handytools.app.ui.HomeSearch.find(ask).take(6).map { it.key }}\n")
        val first = a.best!!
        assertTrue("first: $first steps $steps", first.id in receiptJobs || first.id.contains("receipt") || first.kind == Ask.Kind.STEPS && steps.any { it in setOf("pullReceipt", "expenseRow") })
        val shown = com.handytools.app.ui.HomeSearch.find(ask).map { it.key }
        assertTrue("search leads with the receipts runner: $shown", shown.firstOrNull() == "f-receipt-run")
        // Only receipt / expense / table-to-sheet jobs on the list.
        assertTrue("search: $shown", shown.isNotEmpty() && shown.all { k -> listOf("receipt", "expense", "scancsv", "table", "sheet", "warranty").any { k.contains(it) } })
    }

    /** The phone's model only reorders the few tools found, never adds one. */
    @Test fun theModelOnlyReorders() = kotlinx.coroutines.runBlocking {
        AskJudge.standIn = { _, n -> if (n.size > 1) 1 else null }
        assertEquals(listOf("media", "gifmaker", "docs"), AskJudge.judge("x", listOf("gifmaker", "media", "docs")))
        AskJudge.standIn = { _, _ -> 7 }
        assertEquals(listOf("gifmaker", "media"), AskJudge.judge("x", listOf("gifmaker", "media")))
        AskJudge.standIn = null
    }
}

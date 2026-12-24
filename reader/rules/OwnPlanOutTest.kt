package com.handytools.app.tools.builder
import org.junit.Test
import java.io.File
/** The reader, the rules and the planner's own checks together, on each sentence: which steps would really be built. */
class OwnPlanOutTest {
    private fun ids(c: Chain) = c.steps.map { it.block.id } + listOfNotNull(when (c.finish?.kind) { "mail" -> ">email"; "message" -> ">message"; "whatsapp" -> ">whatsapp"; else -> null })
    @Test fun out() {
        val d = File(System.getenv("READER")); val r = OwnReader(File(d, "reader.bin").inputStream(), File(d, "pieces.tsv").inputStream(), File(d, "labels.txt").inputStream()); val own = OwnPlan(r, File(d, "say.txt").readLines())
        val rules = File(System.getenv("RULES_OUT")).readLines().associate { l -> l.split("\t").let { it[0] to it } }; val o = StringBuilder(); var n = 0L; var c = 0
        File(System.getenv("SENTENCES")).forEachLine { l -> val p = l.split("\t"); if (p.size != 4) return@forEachLine; val ru = rules[p[0]] ?: return@forEachLine
            val t = System.nanoTime(); val s = own.settle(p[3], ru[1].split("|").map { it.split("+") }, ru[2] == "1"); n += System.nanoTime() - t; c++
            fun say(x: List<String>?, k: Chain?) = if (x == null) "-" else if (k != null) "built " + ids(k).joinToString("+") + " {" + k.steps.flatMap { it.settings.entries }.joinToString(",") { it.key + "=" + it.value } + "}" else if (x.any { it.startsWith("@") } || x == listOf("none")) "tool" else "NOT BUILT"
            o.append(listOf(p[0], if (s.sure) "plan" else "ask", s.steps.joinToString("+"), say(s.steps, s.chain), s.other?.joinToString("+") ?: "-", say(s.other, s.otherChain)).joinToString("\t")).append('\n') }
        File(System.getenv("OWN_OUT")).writeText(o.toString()); println("rules: reader and planner ${n / 1e6 / c} ms a sentence")
    }
}

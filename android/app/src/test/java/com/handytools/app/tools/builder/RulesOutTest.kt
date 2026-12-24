package com.handytools.app.tools.builder
import org.junit.Test
import java.io.File
/** What today's rules make of each sentence, best first, for the side-by-side with Tenzy's own reader. */
class RulesOutTest {
    private fun steps(c: Chain): String = ((when { c.collage -> listOf("@collage"); c.gif -> listOf("@gifmaker"); else -> emptyList() }) + c.steps.map { it.block.id } + listOfNotNull(when (c.finish?.kind) { "mail" -> ">email"; "message" -> ">message"; "whatsapp" -> ">whatsapp"; else -> null })).joinToString("+")
    private fun all(s: Describe.Said, deep: Int = 0): List<String> = when (s) {
        is Describe.Said.Plan -> listOf(steps(s.chain)) + listOfNotNull(s.elsewhere?.let { "@$it" }) + s.near.map { "@$it" }
        is Describe.Said.Own -> listOf("@" + s.route) + listOfNotNull(s.steps?.let { steps(it.chain) }) + s.near.map { "@$it" }
        is Describe.Said.None -> listOf("none") + listOfNotNull(s.maybe?.let { steps(it.chain) }) + s.near.map { "@$it" }
        // A question is a tap: its answers, never "right at once".
        is Describe.Said.Ask -> listOf("?") + (if (deep > 1) emptyList() else listOfNotNull(s.first.second, s.second?.second).mapNotNull { all(Describe.read(it, answered = true), deep + 1).firstOrNull() })
    }
    /** Whether the rules themselves were sure of it. */
    private fun sure(t: String) = runCatching { when (val s = Describe.read(t)) { is Describe.Said.Plan -> s.sure && s.not.isEmpty(); is Describe.Said.Own -> s.not.isEmpty() && s.steps == null; else -> false } }.getOrDefault(false)
    @Test fun out() {
        val o = StringBuilder(); var n = 0L; var c = 0
        String(java.util.Base64.getMimeDecoder().decode(javaClass.getResourceAsStream("/up-r.txt")!!.readBytes())).lines().forEach { l -> val p = l.split("\t"); if (p.size == 4) { val t = System.nanoTime(); val a = runCatching { all(Describe.read(p[3])) }.getOrElse { listOf("crash") }; n += System.nanoTime() - t; c++; o.append(p[0]).append('\t').append(a.joinToString("|")).append('\t').append(if (sure(p[3])) '1' else '0').append('\n') } }
        println("NEWWORK " + java.util.Base64.getEncoder().encodeToString(o.toString().toByteArray())); println("rules: ${n / 1e6 / c} ms a sentence")
    }
}

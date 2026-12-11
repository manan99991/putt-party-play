package com.handytools.app.tools.shield

/**
 * The on-device model's read of a message — the iPhone's ScamVerdictCard rules, word for word: a verdict line it must
 * start with, then why and what to do. It can only make the verdict stricter, never softer. Pure, so it's JVM-tested.
 */
object ScamAI {
    const val INSTRUCTIONS = """You judge whether a message someone received is a scam. Reply in exactly this form:
VERDICT: scam | suspicious | ordinary
WHY: one or two plain sentences naming the trick.
DO: one plain sentence on what to do.
Most everyday messages (appointment reminders, a delivery update, a code sent to the person, a note from someone they know) are ordinary — say so. Call it a scam when it pushes a charge or problem the person didn't cause and gives a number or link to "fix" it (callback scams: fake Apple Pay, PayPal, Geek Squad, bank or antivirus charges), demands money, gift cards or crypto, asks for a code or password, threatens arrest or account loss with a deadline, or dangles an unrealistic job or prize. Real companies never ask you to call a number inside a purchase alert. Never ask for more details. Never promise it is definitely safe."""

    /** Reads the "VERDICT:" line; falls back to the words in the reply. Null when the model declined. */
    fun verdict(s: String): ScamAnalyzer.Verdict? {
        val l = s.lowercase()
        val at = l.indexOf("verdict:")
        if (at >= 0) {
            val line = l.substring(at + 8).substringBefore('\n')
            if (line.contains("scam") && !line.contains("not")) return ScamAnalyzer.Verdict.LIKELY_SCAM
            if (line.contains("suspicious")) return ScamAnalyzer.Verdict.SUSPICIOUS
            if (line.contains("ordinary")) return ScamAnalyzer.Verdict.LOW_RISK
        }
        if (listOf("sorry", "can't help", "cannot help", "i can't assist").any { l.contains(it) }) return null
        val negated = listOf("not a scam", "isn't a scam", "not suspicious", "ordinary").any { l.contains(it) }
        if (!negated && listOf("likely scam", "likely a scam", "is a scam").any { l.contains(it) }) return ScamAnalyzer.Verdict.LIKELY_SCAM
        if (!negated && l.contains("suspicious")) return ScamAnalyzer.Verdict.SUSPICIOUS
        return if (negated) ScamAnalyzer.Verdict.LOW_RISK else null
    }

    /** The reply without the form's labels, for showing. */
    fun readable(s: String): String = s.split('\n').map { line ->
        var t = line.trim()
        for (k in listOf("VERDICT:", "WHY:", "DO:")) if (t.uppercase().startsWith(k)) t = t.substring(k.length).trim()
        // Each part reads as its own sentence (as on the iPhone, 10 Dec).
        if (t.isNotEmpty() && t[0].isLowerCase()) t = t[0].uppercaseChar() + t.substring(1)
        if (t.isNotEmpty() && t.last() !in ".!?") t += "."
        t
    }.filter { it.isNotEmpty() && it.lowercase().trimEnd('.') !in listOf("scam", "suspicious", "ordinary") }.joinToString(" ")

    private fun sev(v: ScamAnalyzer.Verdict) = when (v) { ScamAnalyzer.Verdict.LIKELY_SCAM -> 2; ScamAnalyzer.Verdict.SUSPICIOUS -> 1; else -> 0 }

    /** The model can raise the verdict, never lower it. */
    fun stricter(rules: ScamAnalyzer.Verdict, ai: ScamAnalyzer.Verdict?): ScamAnalyzer.Verdict =
        if (ai != null && sev(ai) > sev(rules)) ai else rules

    /** A raised verdict's score never reads lower than the verdict. */
    fun score(rulesScore: Int, verdict: ScamAnalyzer.Verdict): Int =
        maxOf(rulesScore, when (verdict) { ScamAnalyzer.Verdict.LIKELY_SCAM -> 75; ScamAnalyzer.Verdict.SUSPICIOUS -> 45; else -> 0 })
}

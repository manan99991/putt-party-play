package com.handytools.app.tools.builder

import com.handytools.app.I18n
import org.json.JSONObject

/** "Only if…" on a step (the iPhone's StepRule): what is looked at just before the step runs. Plain data, so a shared tool can hold it. */
data class StepRule(val test: Test, val value: String = "", /** The other way round: unless it says, only if under, only if wide. */ val not: Boolean = false) {
    enum class Test(val id: String, val start: Double = 0.0) { SAYS("says"), OVER_MB("overMB", 2.0), OVER_PAGES("overPages", 1.0), OVER_WORDS("overWords", 100.0), OVER_SECONDS("overSeconds", 60.0), TALL("tall") }

    val number: Double get() = value.replace(",", ".").toDoubleOrNull() ?: test.start
    /** A rule that can't be judged (no word given) is as good as none. */
    val isBlank: Boolean get() = test == Test.SAYS && value.isBlank()

    /** "only if it's over 2 MB" */
    val label: String get() {
        val n = short(number)
        return when (test) {
            Test.SAYS -> I18n.f(if (not) "unless it says “%@”" else "only if it says “%@”", value)
            Test.OVER_MB -> I18n.f(if (not) "only if it's under %@ MB" else "only if it's over %@ MB", n)
            Test.OVER_PAGES -> I18n.f(if (not) "only if it has %@ pages or fewer" else "only if it has more than %@ pages", n)
            Test.OVER_WORDS -> I18n.f(if (not) "only if it's under %@ words" else "only if it's over %@ words", n)
            Test.OVER_SECONDS -> I18n.f(if (not) "only if it's shorter than %@ seconds" else "only if it's longer than %@ seconds", n)
            Test.TALL -> I18n.t(if (not) "only if it's wide" else "only if it's tall")
        }
    }
    fun toJson(): JSONObject = JSONObject().put("test", test.id).put("value", value).also { if (not) it.put("not", true) }

    companion object {
        /** The same shape as the iPhone's, so a tool passes between the two. Null: a question this phone doesn't know. */
        fun fromJson(o: JSONObject): StepRule? = Test.values().firstOrNull { it.id == o.optString("test") }?.let { StepRule(it, o.optString("value"), o.optBoolean("not")) }
        /** The questions that make sense for a kind of thing. */
        fun tests(k: Kind): List<Test> = when (k) {
            Kind.TEXT -> listOf(Test.SAYS, Test.OVER_WORDS)
            Kind.IMAGE, Kind.PHOTO_FILE -> listOf(Test.OVER_MB, Test.TALL, Test.SAYS)
            Kind.PDF -> listOf(Test.OVER_PAGES, Test.OVER_MB, Test.SAYS)
            Kind.VIDEO, Kind.AUDIO -> listOf(Test.OVER_MB, Test.OVER_SECONDS)
            Kind.FILE -> listOf(Test.OVER_MB)
        }
        fun short(v: Double): String = java.math.BigDecimal(v).setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

        /** The whole word or phrase, however it's written: "tax" isn't in "taxi", "Café" is "cafe". */
        fun says(text: String, word: String): Boolean {
            fun plain(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            val want = plain(word.trim()); if (want.isEmpty()) return false
            return Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(want) + "(?![\\p{L}\\p{N}])").containsMatchIn(plain(text)) ||
                (want.any { it.code > 0x2E7F } && text.contains(word.trim()))      // Chinese and Japanese have no spaces
        }
    }
}

/**
 * "Only if", "unless", "on every page" and "line by line" in a described tool (the iPhone's RuleReader). The condition is taken out of
 * the sentence, the rest is planned as before, and the condition goes on the steps its own part of the sentence asked for.
 */
object RuleReader {
    class Said(val rest: String, val without: String, val rule: StepRule)

    private val numbers = mapOf("one" to 1.0, "two" to 2.0, "three" to 3.0, "four" to 4.0, "five" to 5.0, "six" to 6.0, "ten" to 10.0)
    private const val MORE = "over|above|bigger than|larger than|more than|longer than|exceeds?|at least"
    private const val LESS = "under|below|smaller than|less than|fewer than|shorter than"
    private const val LEAD = """(?<!check )(?<!see )(?<!tell me )(?<!know )(?<!ask )(?<!out )(?:\bbut )?(?:\bonly )?\b(if|when|whenever|unless) (?:(?:it|they|this|that|there|(?:the|my|a|an|any) \w+)(?:'s| is| are| has| have)? ?)?"""
    private const val N = """(\d+(?:\.\d+)?|one|two|three|four|five|six|ten)"""
    private const val BARE = """(?:is |are |has |have |isn't |is not |not |already )*"""
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private val size = rx("$LEAD$BARE($MORE|$LESS) $N ?(mb|megabytes?|megs?|kb|kilobytes?|gb)\\b")
    private val pages = rx("$LEAD$BARE($MORE|$LESS) $N pages?\\b")
    private val words = rx("$LEAD$BARE($MORE|$LESS) $N words?\\b")
    private val long = rx("$LEAD$BARE($MORE|$LESS) (?:a |an )?$N? ?(seconds?|secs?|minutes?|mins?|hours?)\\b")
    private val shape = rx("$LEAD$BARE(tall|portrait|vertical|wide|landscape|horizontal)\\b")
    private val saying = rx(LEAD + """(?:doesn't |does not |don't |do not )?(?:says?|mentions?|contains?|includes?|has|have|with|got)?(?: ?the)? ?(?:words?|phrase)? ?["“‘']?((?<=["“‘'])[^"”’']{1,300}|[\p{L}\p{N}]+(?: [\p{L}\p{N}]+)?)["”’']?(?= ?(?:,|;|$|\band\b|\bthen\b|\bin it\b|\bon it\b|\bsomewhere\b))(?: (?:in|on) it\b)?""")
    private val verb = rx("""\b(?:say|says|mention|mentions|contain|contains|include|includes|word|words|phrase)\b""")
    private val no = rx("""\b(?:isn't|is not|not|doesn't|does not|don't|do not)\b""")
    private val noun = rx("""\b(?:photo|picture|image|screenshot|video|recording|pdf|text|message|article|receipt)s?\b""")
    private val stops = rx(""",|;|\band then\b|\bthen\b|\band\b""")

    /** The first condition Tenzy can judge, or null. "Check if this is a scam" asks a question; it isn't a condition. */
    fun condition(s: String): Said? {
        fun value(w: String) = w.toDoubleOrNull() ?: numbers[w.lowercase()] ?: 0.0
        fun less(w: String) = rx("^(?:$LESS)$").matches(w)
        fun flip(m: MatchResult, base: Boolean) = ((m.groupValues[1].lowercase() == "unless") != no.containsMatchIn(m.value)) != base
        val hit: Pair<MatchResult, StepRule> = size.find(s)?.let { m ->
            val u = m.groupValues[4].lowercase(); val v = value(m.groupValues[3]) * (if (u.startsWith("k")) 0.001 else if (u == "gb") 1000.0 else 1.0)
            m to StepRule(StepRule.Test.OVER_MB, StepRule.short(v), flip(m, less(m.groupValues[2])))
        } ?: pages.find(s)?.let { m -> m to StepRule(StepRule.Test.OVER_PAGES, StepRule.short(value(m.groupValues[3])), flip(m, less(m.groupValues[2]))) }
        ?: words.find(s)?.let { m -> m to StepRule(StepRule.Test.OVER_WORDS, StepRule.short(value(m.groupValues[3])), flip(m, less(m.groupValues[2]))) }
        ?: long.find(s)?.let { m ->
            val k = when (m.groupValues[4].first()) { 'm', 'M' -> 60.0; 'h', 'H' -> 3600.0; else -> 1.0 }
            m to StepRule(StepRule.Test.OVER_SECONDS, StepRule.short((if (m.groupValues[3].isEmpty()) 1.0 else value(m.groupValues[3])) * k), flip(m, less(m.groupValues[2])))
        } ?: shape.find(s)?.let { m -> m to StepRule(StepRule.Test.TALL, "", flip(m, m.groupValues[2].lowercase() in listOf("wide", "landscape", "horizontal"))) }
        ?: saying.find(s)?.takeIf { verb.containsMatchIn(it.value) }?.let { m ->
            val w = m.groupValues[2].trim()
            if (w.isEmpty() || w.lowercase() in listOf("it", "the", "word", "so")) return null
            m to StepRule(StepRule.Test.SAYS, w, flip(m, false))
        } ?: return null
        val (m, rule) = hit
        // The part of the sentence it belongs to: what follows it when it comes first, otherwise what it was said after.
        val before = s.substring(0, m.range.first); val after = s.substring(m.range.last + 1)
        fun lastStop(t: String) = stops.findAll(t).lastOrNull()?.let { it.range.last + 1 } ?: 0
        fun join(a: String, b: String) = (a.trim(' ', ',', ';') + " , " + b.trim(' ', ',', ';')).trim(' ', ',', ';')
        val from = lastStop(before)
        val without = when {
            before.substring(from).any { it.isLetter() } -> join(before.substring(0, from), after)
            // "Shrink it, unless it's small": nothing of its own follows, so it's the part before the comma.
            Regex("""^[\s,;.]*(?:$|and\s)""").containsMatchIn(after) && before.any { it.isLetter() } -> { val clause = before.trimEnd(' ', ',', ';'); join(clause.substring(0, lastStop(clause)), after) }
            else -> {
                val at = after.indexOfFirst { !it.isWhitespace() && it != ',' }.let { if (it < 0) after.length else it }
                join(before, after.substring(stops.find(after, at)?.range?.first ?: after.length))
            }
        }
        // "If the PDF is over 10 MB, shrink it": what the condition was about is what the job is for.
        var tail = after
        noun.find(m.value)?.takeIf { rule.test != StepRule.Test.SAYS || it.range.first < (verb.find(m.value)?.range?.first ?: m.value.length) }?.let { thing ->
            if (!noun.containsMatchIn("$before $after")) {
                val it = Regex("""\b(?:it|them)\b""").find(after)
                tail = if (it != null) after.replaceRange(it.range, "the " + thing.value) else after + " the " + thing.value
            }
        }
        return Said(join(before, tail), without, rule)
    }

    /** [whole]: the tool for the sentence without its condition; [other]: for the sentence without that part altogether. */
    fun put(rule: StepRule, whole: Chain, other: Chain?, sized: Boolean): Chain? {
        var kind = whole.start; val keep = other?.steps.orEmpty().map { it.block }.toSet(); var c = whole; var did = false
        for (i in whole.steps.indices) {
            val given = kind; val s = c.steps[i]; kind = s.gives(kind) ?: s.block.gives
            if (s.block in keep || rule.test !in StepRule.tests(given)) continue
            var one = s.copy(only = rule)
            // "Shrink it if it's over 2 MB" means down to 2 MB, when no other size was said.
            if (rule.test == StepRule.Test.OVER_MB && !rule.not && !sized && s.block in listOf(Block.SHRINK, Block.VIDEO_SHRINK, Block.PDF_SHRINK)) one = one.copy(settings = one.settings + ("mb" to rule.value))
            val t = c.copy(steps = c.steps.toMutableList().also { it[i] = one })
            if (t.problem(whole.start) == null) { c = t; did = true }
        }
        return if (did) c else null
    }

    val everyPage = Regex("""\b(?:on|in|of|from|for|to)? ?(?:every|each|all(?: of)?(?: the| its| my)?) (?:single )?pages?\b(?: (?:of|in) (?:the|this|my|a) pdf)?""")
    val everyLine = Regex("""\b(?:on|in|of|from|for)? ?(?:every|each) (?:single )?(?:line|sentence|item)\b|\bline by line\b""")

    /** Marks a photo's steps to be done on each page of a PDF; null when some of them can't be. */
    fun onPages(photo: Chain): Chain? {
        val steps = photo.steps.filter { it.block != Block.PHOTO_PDF }
        if (steps.isEmpty() || steps.any { it.block.takes == Kind.IMAGE && !it.canRepeat }) return null
        val c = photo.copy(steps = steps.map { if (it.block.takes == Kind.IMAGE) it.copy(each = true) else it })
        return c.takeIf { it.steps[0].each && it.problem(Kind.PDF) == null }
    }
    fun onLines(text: Chain): Chain? {
        val i = text.steps.indexOfFirst { it.block in listOf(Block.TRANSLATE, Block.REWRITE, Block.CLEAN_LINKS) }
        return if (text.start != Kind.TEXT || i < 0) null else text.copy(steps = text.steps.toMutableList().also { it[i] = it[i].copy(each = true) })
    }
}

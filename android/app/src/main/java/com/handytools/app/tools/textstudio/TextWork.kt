package com.handytools.app.tools.textstudio

import java.text.BreakIterator
import java.util.Locale
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Text Studio's engines that need no language model (the iPhone's TextTools, ported 14 Dec): sentences, an extractive
 * summary that picks real sentences by what the text is about, bullets, the spelling-and-spacing tidy, and the
 * word / reading-time / grade line. Pure, so a JVM test holds them.
 */
object TextWork {
    fun sentences(text: String): List<String> {
        val out = ArrayList<String>()
        val it = BreakIterator.getSentenceInstance(Locale.getDefault())
        // A line break ends a sentence too (lists and chat messages have no full stops).
        for (block in text.split(Regex("\\n\\s*"))) {
            it.setText(block)
            var start = it.first(); var end = it.next()
            while (end != BreakIterator.DONE) {
                // The system misses a sentence that starts in lower case ("…before then. also remember…"): split those too.
                for (piece in block.substring(start, end).split(Regex("(?<=[.!?])\\s+(?=\\p{Ll})"))) {
                    val s = piece.trim()
                    if (s.isNotEmpty()) out.add(s)
                }
                start = end; end = it.next()
            }
        }
        return out
    }

    private val stop = setOf("this", "that", "with", "from", "have", "will", "your", "about", "there", "their", "they", "them", "then", "than", "what", "when",
        "which", "would", "could", "should", "been", "were", "into", "also", "just", "like", "more", "some", "very", "over", "only", "such", "here", "these",
        "those", "because", "while", "where", "after", "before")
    val fillers = setOf("right", "okay", "yeah", "know", "really", "going", "think", "said", "well", "actually", "basically", "kind", "mean", "stuff", "thing",
        "things", "something", "anyway", "anyways", "sorry", "thanks", "thank", "yes", "sure", "gonna", "want", "guys", "look", "maybe", "pretty", "much", "even",
        "back", "forth", "still")

    fun words(text: String): List<String> = text.lowercase().split(Regex("[^\\p{L}\\p{N}']+")).filter { it.length > 3 && it !in stop }

    private val asks = Regex("(?i)\\b(please|can you|could you|would you|need you to|let me know|deadline|due|by (monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|tonight|noon|end of))\\b|\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|tonight)\\b|\\d{1,2}(:\\d{2})?\\s?[ap]\\.?m\\b|\\d{1,2}:\\d{2}")
    /** About half as long, and never without what was asked: a question, a request, a date or a time always stays (the iPhone's rule). */
    fun shorten(text: String): String {
        val all = sentences(text); val n = max(1, all.size / 2)
        if (all.size < 2) return text.trim()
        val keep = all.indices.filter { i -> all[i].contains("?") || asks.containsMatchIn(all[i]) || com.handytools.app.tools.receipts.PaperDates.all(all[i]).isNotEmpty() }.toMutableSet()
        if (keep.size < n) { val best = summarize(text, n).toSet(); for (i in all.indices) if (keep.size < n && all[i] in best) keep += i }
        // "Hi Sam," goes with the first line that stays.
        val hello = Regex("(?i)^\\s*((hi|hello|hey|dear)\\b[^,.!?\\n]{0,30}[,!])").find(text)?.groupValues?.get(1)?.takeIf { h -> keep.none { all[it].startsWith(h) } }
        return (hello?.let { "$it\n\n" } ?: "") + keep.sorted().joinToString(" ") { all[it].trim() }
    }

    /** Picks [count] real sentences by the distinct topic words each carries, never two that say the same thing. */
    fun summarize(text: String, count: Int = 3): List<String> {
        val sents = sentences(text)
        if (sents.size <= count) return sents
        fun wc(s: String) = s.split(Regex("\\s+")).count { it.isNotEmpty() }
        var pool = sents.indices.filter { wc(sents[it]) >= 8 }
        if (pool.size < count) pool = sents.indices.filter { wc(sents[it]) >= 5 }
        if (pool.size < count) pool = sents.indices.toList()
        val freq = HashMap<String, Int>()
        for (w in words(text)) freq[w] = (freq[w] ?: 0) + 1
        fun topics(s: String) = words(s).filter { it !in fillers }.toSet()
        val maxF = (freq.values.maxOrNull() ?: 1).toDouble()
        fun score(i: Int): Double {
            val t = topics(sents[i]); if (t.isEmpty()) return 0.0
            val sum = t.sumOf { ln(1.0 + (freq[it] ?: 0)) / ln(1.0 + maxF) }
            val n = wc(sents[i]).toDouble()
            val lengthFit = if (n > 45) 45 / n else 1.0
            val lead = if (i < max(1, sents.size / 10)) 1.15 else 1.0
            return sum / sqrt(max(n, 1.0)) * lengthFit * lead
        }
        val ranked = pool.sortedByDescending { score(it) }
        val chosen = ArrayList<Int>()
        for (i in ranked) {
            if (chosen.size == count) break
            val ti = topics(sents[i])
            val repeats = chosen.any { j -> val tj = topics(sents[j]); ti.intersect(tj).size.toDouble() / max(1, min(ti.size, tj.size)) > 0.6 }
            if (!repeats) chosen.add(i)
        }
        for (i in ranked) if (chosen.size < count && i !in chosen) chosen.add(i)
        return chosen.sorted().map { tidySpoken(sents[it]) }
    }

    fun capitalizeSentences(s: String): String {
        val out = StringBuilder(); var capNext = true
        for (ch in s) {
            if (capNext && ch.isLetter()) { out.append(ch.uppercaseChar()); capNext = false } else out.append(ch)
            if (".!?".contains(ch)) capNext = true else if (ch.isLetterOrDigit()) capNext = false
        }
        return out.toString()
    }

    fun tidySpoken(s: String): String {
        var t = s.trim()
        val lead = Regex("""^((um+|uh+|er|ah|hmm|so|and|but|well|okay|ok|right|yeah|like|you know|i mean|basically|actually)[,\s]+)+""", RegexOption.IGNORE_CASE)
        lead.find(t)?.let { if (t.length - it.range.last - 1 > 12) t = t.substring(it.range.last + 1) }
        t = t.replace(Regex("""\b(um+|uh+),?\s*""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex(" {2,}"), " ")
        return capitalizeSentences(t)
    }

    fun bullets(text: String): String = sentences(text).joinToString("\n") { "• $it" }

    /** Web and email addresses, file names and @handles: never "fixed" (dont.com became don't.com, and jane@site.com became Jane@site.Com). */
    val addresses = Regex("""\S*(?:://|@|\b\w[\w-]*\.[A-Za-z]{2,}\b)\S*""")
    private fun aroundAddresses(s: String, work: (String) -> String): String {
        val kept = addresses.findAll(s).filter { m -> "://" in m.value || "@" in m.value || looksLikeAddress(m.value) }.map { it.value }.toList()
        if (kept.isEmpty()) return work(s)
        // Held as a mark and a letter without capitals, so a sentence that starts with an address still counts as started.
        var held = s; kept.forEachIndexed { i, a -> held = held.replaceFirst(a, "\uE000${(0x3400 + i).toChar()}") }
        var out = work(held); kept.forEachIndexed { i, a -> out = out.replace("\uE000${(0x3400 + i).toChar()}", a) }
        return out
    }
    /** "example.com" or "notes.txt", not two sentences run together ("later.Thanks"). */
    private fun looksLikeAddress(w: String): Boolean = Regex("""(?:^|[/(<"'])(?:www\.)?[\w-]+(?:\.[\w-]+)*\.(?:com|org|net|edu|gov|io|co|app|dev|ai|me|info|biz|tv|us|uk|ca|au|in|de|fr|es|it|pt|br|jp|cn|eu|nl|ch|pdf|docx?|xlsx?|pptx?|txt|csv|jpe?g|png|mp[34]|zip)\b""", RegexOption.IGNORE_CASE).containsMatchIn(w)

    /** Spacing, punctuation, "i" → "I" (English only) and capitals after a full stop. */
    fun mechanics(input: String, english: Boolean): String = aroundAddresses(input) { mechanicsOf(it, english) }
    private fun mechanicsOf(input: String, english: Boolean): String {
        var s = input.replace(Regex(" {2,}"), " ").replace(Regex(" +([,.!?;:])"), "$1")
        if (english) s = s.replace(Regex("""\bi\b"""), "I")
        return capitalizeSentences(s)
    }

    /** The commonest typos, put right on any phone (the system spell checker adds the rest where the phone has one). */
    val typos: Map<String, String> = mapOf("teh" to "the", "tomorow" to "tomorrow", "tommorow" to "tomorrow", "tommorrow" to "tomorrow", "shoud" to "should",
        "recieve" to "receive", "recieved" to "received", "seperate" to "separate", "definately" to "definitely", "occured" to "occurred", "untill" to "until",
        "wich" to "which", "becuase" to "because", "beacuse" to "because", "thier" to "their", "freind" to "friend", "beleive" to "believe", "goverment" to "government",
        "enviroment" to "environment", "adress" to "address", "accomodate" to "accommodate", "acheive" to "achieve", "calender" to "calendar", "begining" to "beginning",
        "existance" to "existence", "foward" to "forward", "wierd" to "weird", "truely" to "truly", "alot" to "a lot", "dont" to "don't", "cant" to "can't",
        "wont" to "won't", "doesnt" to "doesn't", "isnt" to "isn't", "didnt" to "didn't", "im" to "I'm", "ive" to "I've", "thats" to "that's", "whats" to "what's",
        "youre" to "you're", "wouldnt" to "wouldn't", "couldnt" to "couldn't", "shouldnt" to "shouldn't", "tounge" to "tongue",
        "neccessary" to "necessary", "necessery" to "necessary", "occassion" to "occasion", "publically" to "publicly", "realy" to "really", "remeber" to "remember",
        "succesful" to "successful", "sucessful" to "successful", "tho" to "though", "thru" to "through", "wether" to "whether", "writting" to "writing",
        "comming" to "coming", "finaly" to "finally", "basicly" to "basically", "buisness" to "business", "busness" to "business", "colleage" to "colleague",
        "concious" to "conscious", "embarass" to "embarrass", "excercise" to "exercise", "grammer" to "grammar", "independant" to "independent", "knowlege" to "knowledge",
        "liason" to "liaison", "maintainance" to "maintenance", "noticable" to "noticeable", "occurence" to "occurrence", "persistant" to "persistent", "posession" to "possession",
        "prefered" to "preferred", "reccomend" to "recommend", "recomend" to "recommend", "refered" to "referred", "relevent" to "relevant", "resturant" to "restaurant",
        "schedual" to "schedule", "similiar" to "similar", "speach" to "speech", "suprise" to "surprise", "tomatos" to "tomatoes", "wensday" to "Wednesday",
        "wendsday" to "Wednesday", "febuary" to "February", "thursady" to "Thursday", "freind" to "friend", "invoce" to "invoice", "slids" to "slides", "prepair" to "prepare")

    /** Known typos put right, keeping capitals; returns the text and how many were fixed. */
    fun fixTypos(text: String): Pair<String, Int> {
        var n = 0
        val out = aroundAddresses(text) { t -> Regex("[A-Za-z']+").replace(t) { m ->
            val w = m.value
            val fix = typos[w.lowercase()]
            if (fix == null || fix == w.lowercase()) w else {
                n++
                if (w[0].isUpperCase() && fix[0].isLowerCase()) fix.replaceFirstChar { it.uppercaseChar() } else fix
            }
        } }
        return out to n
    }

    data class Stats(val words: Int, val characters: Int, val sentences: Int, val readingSeconds: Int, val grade: Double)

    fun stats(text: String): Stats {
        val w = text.split(Regex("\\s+")).count { it.isNotEmpty() }
        val s = max(1, sentences(text).size)
        val syll = text.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.sumOf { syllables(it) }
        val grade = if (w > 0) 0.39 * w / s + 11.8 * syll.toDouble() / w - 15.59 else 0.0
        return Stats(w, text.length, s, (w / 230.0 * 60).toInt(), max(0.0, grade))
    }

    fun syllables(word: String): Int {
        val w = word.lowercase(); if (w.length <= 2) return 1
        var count = 0; var prev = false
        for (ch in w) { val v = "aeiouy".contains(ch); if (v && !prev) count++; prev = v }
        if (w.endsWith("e") && !w.endsWith("le") && count > 1) count--
        return max(1, count)
    }

    enum class Action(val title: String, val needsAI: Boolean) {
        FIX("Fix", false), REWRITE("Rewrite", true), SHORTEN("Shorten", false), EXPAND("Expand", true), BULLETS("Bullets", false),
        SUMMARIZE("Summarize", false), REPLY("Reply", true), SUBJECT("Subject line", true), YOURS("Your way", true)
    }
    val tones = listOf("Clearer", "Friendlier", "More formal", "More casual", "Confident", "Apologetic", "Neutral")
    val answers = listOf("Yes", "Yes, but later", "No, sorry", "Ask for details", "Thank them")

    fun label(a: Action, tone: String): String = when (a) {
        Action.FIX -> "Fix spelling & grammar"
        Action.REWRITE -> "Rewrite — " + tone.lowercase()
        Action.SHORTEN -> "Make it shorter"
        Action.EXPAND -> "Expand it"
        Action.BULLETS -> "Turn into bullet points"
        Action.SUMMARIZE -> "Summarize this"
        Action.REPLY -> "Draft a " + tone.lowercase() + " reply"
        Action.SUBJECT -> "Suggest subject lines"
        Action.YOURS -> "Do it my way"
    }

    /** What the phone's AI is asked for each job (the iPhone's instructions, word for word). */
    fun instructions(a: Action, tone: String, answer: String, wish: String = ""): String = when (a) {
        Action.YOURS -> "Rewrite the user's text the way they ask: \"${wish.trim()}\". Keep every fact, name, number and date; invent nothing. Return only the finished text."
        Action.FIX -> "Correct spelling, grammar and punctuation. Keep the author's words, tone and formatting. Return only the corrected text."
        Action.REWRITE -> "Rewrite the text to be ${tone.lowercase()} while keeping its meaning and the author's voice. Return only the rewritten text."
        Action.SHORTEN -> "Cut the text to about half its length without losing any fact, name, number or request. Return only the shorter text."
        Action.EXPAND -> "Expand the text into a fuller, well-structured version with natural transitions — no filler, no invented facts. Return only the text."
        Action.BULLETS -> "Turn the text into concise bullet points, one idea each, in the original order. Return only the bullets."
        Action.SUMMARIZE -> "Summarize in 3–5 tight bullet points: key facts, decisions, dates and action items. No preamble."
        Action.REPLY -> {
            val say = mapOf(
                "Yes" to " The answer is yes: agree to what was asked.",
                "Yes, but later" to " The answer is yes, but it will take longer than asked: agree, say it needs a little more time and offer a realistic new time without inventing a specific date.",
                "No, sorry" to " The answer is a polite no: decline kindly, briefly say it isn't possible, and offer an alternative only in general terms.",
                "Ask for details" to " Don't commit yet: ask the one or two questions needed to answer well.",
                "Thank them" to " Simply thank them warmly for the message.")[answer] ?: ""
            "The user pastes a message they received. Draft a ${tone.lowercase()} reply they could send as-is: matches the sender's formality, answers every question asked, under 120 words unless the message demands more.$say Return only the reply."
        }
        Action.SUBJECT -> "Suggest 5 subject lines for this email, each under 8 words, from most to least formal. One per line, no numbering."
    }
}

package com.handytools.app.tools.textstudio

/**
 * Text Studio without the phone's AI: rewriting in a tone, expanding short forms, drafting a reply and suggesting
 * subject lines by rules, so every button works on every phone (Gemini Nano only does it better where a phone has
 * it). Nothing is invented: rules only reword, tidy, and wrap the person's own words. English rules; other languages
 * get the tidy and the reply wrapper. Pure, so a JVM test holds it.
 */
object TextRules {
    private fun swap(text: String, pairs: List<Pair<String, String>>): String {
        var s = text
        for ((from, to) in pairs) {
            s = Regex("(?i)(?<![\\w'\u2019])" + Regex.escape(from) + "(?![\\w'\u2019])").replace(s) { m ->
                val w = m.value
                when {
                    to.isEmpty() -> ""
                    w.length > 1 && w.all { !it.isLetter() || it.isUpperCase() } -> to.uppercase()
                    w[0].isUpperCase() -> to.replaceFirstChar { it.uppercaseChar() }
                    else -> to
                }
            }
        }
        return s
    }

    /** Double spaces, spaces before punctuation, a lone comma left behind and capitals, after words were taken out. */
    fun settle(text: String): String {
        var s = text.replace(Regex("[ \\t]{2,}"), " ").replace(Regex(" +([,.!?;:])"), "$1")
            .replace(Regex("(^|[.!?]\\s+),\\s*"), "$1").replace(Regex(",\\s*([.!?])"), "$1").replace(Regex("\\s+\\n"), "\n")
            .lines().joinToString("\n") { it.trim() }
        s = TextWork.capitalizeSentences(s)
        return s.trim()
    }

    private val contractions = listOf(
        "can't" to "cannot", "won't" to "will not", "don't" to "do not", "doesn't" to "does not", "didn't" to "did not", "isn't" to "is not",
        "aren't" to "are not", "wasn't" to "was not", "weren't" to "were not", "haven't" to "have not", "hasn't" to "has not", "hadn't" to "had not",
        "couldn't" to "could not", "shouldn't" to "should not", "wouldn't" to "would not", "I'm" to "I am", "I've" to "I have", "I'll" to "I will",
        "I'd" to "I would", "you're" to "you are", "you've" to "you have", "you'll" to "you will", "we're" to "we are", "we've" to "we have",
        "we'll" to "we will", "they're" to "they are", "they'll" to "they will", "it's" to "it is", "that's" to "that is", "there's" to "there is",
        "let's" to "let us", "what's" to "what is")
    private val informal = listOf("hey there" to "hello", "hey" to "hello", "hiya" to "hello", "thanks a lot" to "thank you very much", "thanks" to "thank you",
        "thx" to "thank you", "yeah" to "yes", "yep" to "yes", "nope" to "no", "gonna" to "going to", "wanna" to "want to", "gotta" to "have to",
        "kinda" to "somewhat", "sorta" to "somewhat", "asap" to "as soon as possible", "pls" to "please", "plz" to "please", "btw" to "by the way",
        "fyi" to "for your information", "cheers" to "kind regards", "cool" to "fine", "ok" to "all right", "okay" to "all right", "kids" to "children",
        "a bunch of" to "several", "get back to you" to "reply to you", "check out" to "review", "figure out" to "determine", "find out" to "learn")
    private val wordy = listOf("in order to" to "to", "due to the fact that" to "because", "at this point in time" to "now", "at the present time" to "now",
        "in the event that" to "if", "for the purpose of" to "for", "with regard to" to "about", "with regards to" to "about", "in regard to" to "about",
        "a large number of" to "many", "the majority of" to "most", "prior to" to "before", "subsequent to" to "after", "in spite of the fact that" to "although",
        "is able to" to "can", "are able to" to "can", "make a decision" to "decide", "give consideration to" to "consider", "in the near future" to "soon",
        "each and every" to "every", "first and foremost" to "first", "until such time as" to "until")
    private val fillers = listOf("basically", "actually", "literally", "just", "really", "very", "totally", "quite", "kind of", "sort of", "you know", "I mean")
    private val hedges = listOf("I just wanted to", "I was just wondering if", "I was wondering if", "I think that", "I think", "I feel like", "I guess",
        "maybe", "perhaps", "possibly", "hopefully", "sort of", "kind of", "I'm not sure but", "sorry to bother you, but", "sorry to bother you",
        "if that's okay", "if that's ok", "if possible", "a little bit", "a bit")
    private val shortForms = listOf("pls" to "please", "plz" to "please", "thx" to "thanks", "ty" to "thank you", "u" to "you", "ur" to "your",
        "b4" to "before", "tmrw" to "tomorrow", "tmr" to "tomorrow", "2moro" to "tomorrow", "msg" to "message", "asap" to "as soon as possible",
        "fyi" to "for your information", "btw" to "by the way", "approx" to "approximately", "info" to "information", "mins" to "minutes",
        "hrs" to "hours", "mtg" to "meeting", "eod" to "end of day", "eow" to "end of week", "w/" to "with", "w/o" to "without", "bc" to "because",
        "cuz" to "because", "idk" to "I don't know", "imo" to "in my opinion", "lmk" to "let me know", "np" to "no problem", "rn" to "right now",
        "tbh" to "to be honest", "wrt" to "about", "dept" to "department", "govt" to "government", "mgr" to "manager")
    private val emoji = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}\\x{200D}]")

    private fun polite(text: String): String {
        // "Send me the file" → "Could you send me the file?" for a bare instruction at the start of a sentence.
        val verbs = "send|give|call|email|tell|let|bring|pay|book|check|fix|update|share|forward|reply|confirm|sign|review"
        return Regex("(^|[.!?]\\s+)($verbs)\\b([^.!?]*)[.!]?", RegexOption.IGNORE_CASE).replace(text) { m ->
            m.groupValues[1] + "Could you " + m.groupValues[2].lowercase() + m.groupValues[3] + "?"
        }
    }

    private fun hasThanks(t: String) = Regex("(?i)\\b(thanks|thank you|thx|cheers|appreciate)").containsMatchIn(t)
    private fun hasGreeting(t: String) = Regex("(?i)^\\s*(hi|hello|hey|dear|good (morning|afternoon|evening))\\b").containsMatchIn(t)

    /** The text in [tone] (one of TextWork.tones, or the builder's clear / short / friendly / formal), by rules. */
    fun rewrite(text: String, tone: String): String {
        val (typed, _) = TextWork.fixTypos(text.trim())
        var s = TextWork.mechanics(typed, english = true)
        when (tone.lowercase()) {
            "clearer", "clear" -> { s = swap(s, wordy); s = swap(s, fillers.map { it to "" }); s = splitLong(s) }
            "shorter", "short" -> {
                s = swap(swap(s, wordy), fillers.map { it to "" })
                if (TextWork.sentences(s).size > 2) s = TextWork.shorten(s)
            }
            "friendlier", "friendly" -> {
                s = swap(s, listOf("asap" to "when you get a chance", "immediately" to "soon", "you must" to "could you please", "you need to" to "could you"))
                s = polite(s)
                if (!hasGreeting(s)) s = "Hi! $s"
                if (!hasThanks(s)) s = "$s\n\nThanks so much!"
            }
            "more formal", "formal" -> {
                s = swap(s, contractions); s = swap(s, informal); s = swap(s, fillers.map { it to "" })
                s = s.replace(emoji, "").replace(Regex("!+"), ".").replace(Regex("\\?{2,}"), "?")
                // "Can you send me…?" and "I want…" are fine to a friend; to a stranger they're put more gently.
                s = swap(s, listOf("can you please" to "could you please", "could you please" to "could you please", "can you" to "could you please", "could you" to "could you please", "can I" to "may I", "can we" to "could we",
                    "I want to" to "I would like to", "I want" to "I would like", "I need" to "I require", "let me know" to "please let me know", "get" to "receive", "a lot of" to "a great deal of", "lots of" to "many", "sorry" to "I apologize", "I am I apologize" to "I apologize",
                    "hope you had" to "I hope you had", "hope you are" to "I hope you are", "I I hope" to "I hope", "please please" to "please", "talk about" to "discuss", "ask about" to "enquire about", "buy" to "purchase", "help" to "assist"))
                if (hasGreeting(s)) s = s.replaceFirst(Regex("(?i)^\\s*(hi|hello|hey)\\b"), "Hello")
            }
            "more casual", "casual" -> {
                s = swap(s, contractions.map { it.second to it.first })
                s = swap(s, listOf("hello" to "hi", "dear" to "hi", "thank you very much" to "thanks a lot", "thank you" to "thanks",
                    "kind regards" to "cheers", "best regards" to "cheers", "regards" to "cheers", "sincerely" to "cheers", "however" to "but",
                    "therefore" to "so", "approximately" to "about", "purchase" to "buy", "assistance" to "help", "require" to "need", "inform" to "tell"))
            }
            "confident" -> { s = swap(s, hedges.map { it to "" }); s = swap(s, listOf("I hope to" to "I will", "I'll try to" to "I will", "I will try to" to "I will", "try to" to "")) }
            "apologetic" -> {
                if (!Regex("(?i)\\b(sorry|apolog)").containsMatchIn(s)) s = "I'm sorry for the trouble. $s"
                if (!Regex("(?i)\\b(patience|understanding)\\b").containsMatchIn(s)) s = "$s\n\nThank you for your patience."
            }
            "neutral" -> { s = s.replace(emoji, "").replace(Regex("!+"), "."); s = swap(s, listOf("very" to "", "really" to "", "extremely" to "", "super" to "", "totally" to "", "absolutely" to "")) }
        }
        return settle(s)
    }

    /** A sentence over 25 words is split where it joins two thoughts (", and", ", but", "; "). */
    private fun splitLong(text: String): String = TextWork.sentences(text).joinToString(" ") { sent ->
        if (sent.split(Regex("\\s+")).size <= 25) sent
        else sent.replace(Regex(";\\s+"), ". ").replaceFirst(Regex(",\\s+(and|but|so)\\s+"), ". ").let { TextWork.capitalizeSentences(it) }
    }

    /** Short forms spelt out and every line made a full sentence: a fuller version with nothing invented. */
    fun expand(text: String): String {
        var s = swap(TextWork.fixTypos(text.trim()).first, shortForms)
        s = swap(s, contractions)
        s = s.lines().joinToString("\n") { line ->
            val l = line.trim().removePrefix("-").removePrefix("•").trim()
            if (l.isEmpty() || l.last() in ".!?:") l else "$l."
        }
        return settle(TextWork.mechanics(s, english = true))
    }

    /** The person the message is from, when it signs off or greets with a name ("Thanks, Priya"). Null if none. */
    fun sender(message: String): String? {
        val lines = message.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
        val last = lines.lastOrNull() ?: return null
        Regex("^(?:thanks|thank you|cheers|best|regards|kind regards|best regards|sincerely|-+|—)[,!.]?\\s*([A-Z][a-z]+)$", RegexOption.IGNORE_CASE).find(last)?.let { return it.groupValues[1].replaceFirstChar { c -> c.uppercaseChar() } }
        if (lines.size > 1 && Regex("^[A-Z][a-z]+$").matches(last)) return last
        return null
    }

    /** The questions in the message, as they were written. */
    fun questions(message: String): List<String> = TextWork.sentences(message).filter { it.trim().endsWith("?") }

    /** A reply the person could send, from their [answer] (TextWork.answers) in [tone], using the sender's own question. */
    fun reply(message: String, tone: String, answer: String): String {
        val name = sender(message)
        val formal = tone == "More formal" || tone == "Neutral" || tone == "Confident"
        val casual = tone == "More casual"
        val hello = when { formal -> "Hello" + (name?.let { " $it" } ?: "") + ","; casual -> "Hey" + (name?.let { " $it" } ?: "") + "!"; else -> "Hi" + (name?.let { " $it" } ?: "") + "," }
        val q = questions(message).firstOrNull()?.let { if (it.length > 90) it.take(87).trimEnd() + "…" else it }
        val about = q?.let { "About “$it”: " } ?: ""
        val body = when (answer) {
            "Yes" -> about + when { formal -> "yes, I can confirm that."; casual -> "yep, sounds good!"; else -> "yes, happy to!" }
            "Yes, but later" -> about + when { formal -> "yes, although I will need a little more time. I will confirm a new time shortly."; casual -> "yes, but I need a bit more time. I'll get back to you with a new time soon."; else -> "yes, I'd be glad to, but I need a little more time. I'll let you know a new time soon." }
            "No, sorry" -> about + when { formal -> "unfortunately, that will not be possible this time. I hope we can find another way."; casual -> "sorry, I can't make that work this time. Maybe another way?"; else -> "I'm sorry, but I can't this time. Happy to help another way if I can." }
            "Ask for details" -> if (q != null) "Before I answer “$q”, could you tell me a bit more: when do you need it, and is there anything I should know first?"
                else "Thanks for this. Could you tell me a bit more, such as when you need it and what matters most, so I can answer properly?"
            "Thank them" -> when { formal -> "Thank you for your message. I appreciate it."; casual -> "Thanks so much for this!"; else -> "Thank you so much for your message. I really appreciate it." }
            else -> when { formal -> "Thank you for your message. I will get back to you shortly."; casual -> "Thanks for the message! I'll get back to you soon."; else -> "Thanks for your message! I'll get back to you soon." }
        }
        val bye = when { formal -> "Kind regards"; casual -> "Cheers"; tone == "Apologetic" -> "Sorry again, and thank you"; else -> "Thanks" }
        return "$hello\n\n${body.replaceFirstChar { it.uppercaseChar() }}\n\n$bye"
    }

    /** Five subject lines, under eight words each, most to least formal, made from what the email is about. */
    fun subjects(text: String): List<String> {
        val sents = TextWork.sentences(text)
        val freq = HashMap<String, Int>()
        val order = ArrayList<String>()
        // What it's about: the things named, not what happened to them ("moved", "sending" make poor subjects).
        val verbish = Regex("(ed|ing)$")
        for (w in TextWork.words(text)) { if (w !in TextWork.fillers && w.none { it.isDigit() } && !(w.length > 4 && verbish.containsMatchIn(w))) { if (w !in freq) order.add(w); freq[w] = (freq[w] ?: 0) + 1 } }
        val top = order.sortedWith(compareByDescending<String> { freq[it] ?: 0 }.thenBy { order.indexOf(it) }).take(3)
        val topic = order.filter { it in top }.joinToString(" ").replaceFirstChar { it.uppercaseChar() }.ifEmpty { "Your message" }
        val asks = sents.any { it.endsWith("?") }
        val date = Regex("(?i)\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|today|tomorrow|next week|\\d{1,2}(st|nd|rd|th)?\\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)\\w*)\\b").find(text)?.value
        val out = linkedSetOf(
            "Regarding: $topic",
            if (asks) "Question about " + topic.lowercase() else "Update on " + topic.lowercase(),
            date?.let { "$topic by ${it.lowercase().replaceFirstChar { c -> c.uppercaseChar() }}" } ?: com.handytools.app.I18n.f("%@: next steps", topic),
            "Follow-up: " + topic.lowercase(),
            "Quick note on " + topic.lowercase(),
        )
        return out.map { it.split(" ").take(8).joinToString(" ") }.take(5)
    }
}

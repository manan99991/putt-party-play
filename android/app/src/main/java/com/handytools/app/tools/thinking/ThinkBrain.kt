package com.handytools.app.tools.thinking

import com.handytools.app.tools.builder.ThinkingEngine
import com.handytools.app.tools.builder.ThinkingPlaces
import com.handytools.app.tools.untangle.ThinkKind

/**
 * Think it through — the one thinking box, the twin of iOS `ThinkBrain.swift`. A person types (or says, pastes,
 * screenshots) whatever is on their mind; Tenzy first works out what they actually need — a worry, a decision,
 * things to do, a question, a message to fix, something to get ready for, an idea — and answers THAT, instead of
 * chopping their words into a timetable.
 *
 * iPhone has three engines, best first: Apple's Private Cloud Compute model, Apple's on-device model, and a
 * built-in reader that needs no model. Android has no on-device language model that every phone can run, so it
 * ships the built-in reader — pure, deterministic and unit-tested — which gives a real, specific answer for the
 * kinds a reader can handle (worry, decision, to-dos, how a message comes across, places near you), and a general starting plan for a trip,
 * a party, a dispute, getting ready or a message ([ThinkStarts]). A fact to look up opens the web search with the words filled in.
 */
object ThinkBrain {

    enum class Kind(val label: String, val icon: String) {
        WORRY("Something weighing on you", "heart"),
        DECISION("A decision", "branch"),
        TASKS("Things to get done", "checklist"),
        QUESTION("A question", "bulb"),
        MESSAGE("A message to get right", "bubble"),
        PREP("Getting ready", "bag"),
        IDEA("An idea to shape", "sparkles"),
        RECIPE("A meal from what you have", "fork"),
        JUDGE("How a message comes across", "eye"),
        ESTIMATE("How long it will take", "hourglass"),
        PLACES("Places near you", "mappin");

        companion object {
            fun from(k: ThinkKind.Kind): Kind = when (k) {
                ThinkKind.Kind.WORRY -> WORRY
                ThinkKind.Kind.DECISION -> DECISION
                ThinkKind.Kind.TASKS -> TASKS
                ThinkKind.Kind.QUESTION -> QUESTION
                ThinkKind.Kind.MESSAGE -> MESSAGE
                ThinkKind.Kind.PREP -> PREP
                ThinkKind.Kind.IDEA -> IDEA
                ThinkKind.Kind.RECIPE -> RECIPE
                ThinkKind.Kind.JUDGE -> JUDGE
                ThinkKind.Kind.ESTIMATE -> ESTIMATE
                ThinkKind.Kind.PLACES -> PLACES
            }
        }
    }

    /** On Android only the built-in engine ships; this note never claims a model answered. */
    const val ENGINE_NOTE =
        "Built-in answer, worked out on your phone. Nothing left your phone. A fuller AI-written answer comes to Android when an on-device model lands."

    data class Section(val title: String, val bullets: List<String>)
    data class Step(val text: String, val minutes: Int?)
    data class Point(val text: String, var weight: Int)
    data class Option(val name: String, val pros: MutableList<Point>, val cons: MutableList<Point>) {
        val score: Int get() = pros.sumOf { it.weight } - cons.sumOf { it.weight }
    }
    data class Variant(val label: String, val text: String)
    data class Support(val line: String, val call: String?, val text: String?, val web: String)

    data class Answer(
        val kind: Kind,
        val understood: String,
        val headline: String,
        val sections: List<Section> = emptyList(),
        val steps: List<Step> = emptyList(),
        val recommendation: String = "",
        val rewrite: String = "",
        val followUps: List<String> = emptyList(),
        val caution: String? = null,
        val support: Support? = null,
        val tone: String? = null,
        val variants: List<Variant> = emptyList(),
        val options: List<Option> = emptyList(),
        val places: List<String>? = null,
        val needsModel: Boolean = false,
        /** What to search the web for, when the answer is a fact to look up. */ val web: String? = null,
    )

    /** The option the weights favour, and by how much — null when they tie. Twin of iOS `lean`. */
    fun lean(options: List<Option>): Pair<Option, Int>? {
        val ranked = options.sortedByDescending { it.score }
        val top = ranked.firstOrNull() ?: return null
        if (ranked.size < 2 || top.score <= ranked[1].score) return null
        return top to (top.score - ranked[1].score)
    }

    /** How finely to break a step down — goblin's "spiciness", in plain words. */
    enum class Detail(val label: String) { FEW("A few big steps"), BALANCED("Balanced"), TINY("Tiny steps") }

    // MARK: - Reading what it is (no model)

    private fun has(t: String, pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(t)
    private fun count(t: String, words: List<String>) = words.count { has(t, "\\b$it") }

    fun kind(raw: String): Kind = Kind.from(ThinkKind.kind(raw) { ThinkingPlaces.isPlaces(it) })

    fun placeQueries(t: String): List<String> = ThinkingPlaces.queries(t)
    fun isPlaces(t: String): Boolean = ThinkingPlaces.isPlaces(t)

    /** Words that mean the person may be thinking of ending their life or hurting themselves. */
    fun needsSupport(t: String): Boolean =
        has(t, "(kill(ing)? my ?self|suicid|end (it all|my life)|want to die|don'?t want to (live|be here)|no reason to live|hurt(ing)? my ?self|self[- ]?harm|better off without me)")

    fun support(region: String?): Support = when (region) {
        "US" -> Support("988 Suicide & Crisis Lifeline — free, 24/7", "988", "988", "https://988lifeline.org")
        "CA" -> Support("9-8-8 Suicide Crisis Helpline — free, 24/7", "988", "988", "https://988.ca")
        "GB", "IE" -> Support("Samaritans — free, 24/7", "116123", null, "https://www.samaritans.org")
        "IN" -> Support("Tele-MANAS — free, 24/7", "14416", null, "https://telemanas.mohfw.gov.in")
        "AU" -> Support("Lifeline — free, 24/7", "131114", "0477131114", "https://www.lifeline.org.au")
        else -> Support("Find a free helpline in your country", null, null, "https://findahelpline.com")
    }

    // MARK: - Built-in answers (every phone)

    class Theme(val name: String, val words: List<String>, val control: List<String>, val firstStep: Step)

    val themes: List<Theme> = listOfNotNull(
        Theme(
            "Money",
            listOf("money", "debt", "loan", "credit card", "bills?", "rent", "mortgage", "margin", "stock", "loss", "invest",
                "interest", "broke", "overdraft", "tax", "savings", "paycheck", "salary"),
            listOf(
                "Get the whole picture on one page: every debt, what you owe, the interest rate and the next due date. Seeing it is smaller than imagining it.",
                "Anything with a deadline or a rising cost — a payment about to bounce, the highest interest rate — comes first.",
                "Hold off on big money moves (new trades, new loans) while you feel this way; decide them on a calmer day.",
                "Call a lender before you miss a payment, not after — most have hardship options they don't advertise."),
            Step("List every debt: who, how much, interest rate, next due date", 20)
        ),
        Theme(
            "Work",
            listOf("work", "job", "boss", "deadline", "career", "fired", "laid off", "office", "client", "project"),
            listOf(
                "Write down the one deliverable that matters most this week; the rest can wait or be asked about.",
                "Tell your manager early what's slipping — a heads-up lands far better than a surprise."),
            Step("Pick the one work thing that matters most this week", 10)
        ),
        if (!com.handytools.app.tools.health.HealthTools.ON) null else Theme(
            "Health & energy",
            listOf("sick", "ill", "pain", "tired", "exhausted", "sleep", "health", "doctor", "burn"),
            listOf(
                "Sleep, food and a short walk are the cheapest fixes for a heavy head — protect them first.",
                "If it's been going on for a while, book a check-up; that's one less thing to carry alone."),
            Step("Drink water, eat something, take a 10-minute walk", 15)
        ),
        Theme(
            "People",
            listOf("wife", "husband", "partner", "kids?", "family", "parents?", "mom", "dad", "friend", "divorce", "break ?up", "lonely"),
            listOf(
                "Say it out loud to one person you trust — problems shared get smaller.",
                "You don't have to fix the relationship today; you only need the next honest conversation."),
            Step("Message one person you trust and tell them how you're doing", 5)
        ),
    )

    /** Which themes the words touch, and the words that put them there (in the person's spelling). */
    fun themesIn(text: String): List<Pair<Theme, List<String>>> {
        val parts = ThinkingEngine.split(text).ifEmpty { listOf(text) }
        return themes.mapNotNull { th ->
            val hits = parts.filter { p -> th.words.any { has(p, "\\b$it") } }
            if (hits.isEmpty()) null else th to hits
        }
    }

    /** How the person sounds, read from their words. Null when it's plain. */
    fun tone(t: String): String? {
        if (needsSupport(t)) return "in pain"
        if (count(t, listOf("overwhelm", "stress", "anxious", "panic", "can'?t cope", "scared", "worried", "exhausted", "too much", "hopeless")) > 0) return "stressed"
        if (has(t, "\\b(asap|urgent|right now|hurry|deadline (is )?(today|tomorrow))\\b|!!")) return "in a hurry"
        if (has(t, "\\b(angry|furious|pissed|annoyed|fed up|unfair)\\b")) return "frustrated"
        if (has(t, "\\b(excited|can'?t wait|thrilled)\\b")) return "excited"
        return null
    }

    /** One step, broken into smaller ones you can start right away — the no-model breakdown. */
    fun breakDown(step: Step, detail: Detail = Detail.BALANCED): List<Step> {
        val own = com.handytools.app.I18n.t(step.text)
        // Split at its commas only in the words it was written in; a translated step is started from as a whole.
        val parts = if (own != step.text) emptyList() else ThinkingEngine.split(step.text.replace(" and ", ", "))
        if (parts.size > 1) {
            return parts.map { Step(it.replaceFirstChar { c -> c.uppercase() }, step.minutes?.let { m -> maxOf(2, m / parts.size) }) }
        }
        val what = if (own != step.text) own else step.text.replaceFirstChar { it.lowercase() }
        val m = step.minutes ?: 20
        if (detail == Detail.TINY) {
            return listOf(
                Step(com.handytools.app.I18n.f("Stand up and go to where you'll %@", what), 1),
                Step("Put out everything you need, where you can see it", 3),
                Step("Do just the first small part — 5 minutes, then you can stop", 5),
                Step("Take one breath, then do the next small part", 5),
                Step("Keep going in 5-minute bits until it's done", maxOf(2, m - 16)),
                Step("Put things away", 1),
                Step("Tick it off — that counts", 1),
            )
        }
        return listOf(
            Step(com.handytools.app.I18n.f("Get out everything you need to %@", what), 3),
            Step("Set a 10-minute timer and just start", 10),
            Step(com.handytools.app.I18n.f("Keep going until it's done — %@", what), maxOf(5, m - 14)),
            Step("Tick it off and note what's next", 1),
        )
    }

    /** How a message comes across, from its words alone — the reading behind "is she annoyed with me?". */
    fun reading(t: String): List<String> {
        val r = ArrayList<String>()
        if (has(t, "(per my last|as (previously|already) (mentioned|stated)|just a (gentle )?reminder|going forward|noted\\.?$|as discussed)")) r.add("Pointed — they think they've said this before")
        if (has(t, "\\b(asap|urgent|immediately|right away|by (eod|end of day|today))\\b|!!")) r.add("Urgent — they want it soon")
        if (has(t, "\\b(disappointed|unacceptable|not ok|frustrat|annoyed|upset|angry)") || t.count { it.isUpperCase() } > maxOf(12, t.length / 3)) r.add("Upset — something has bothered them")
        if (has(t, "\\b(thanks|thank you|appreciate|great|love|awesome|no worries|no rush)\\b|:\\)|😊|🙂")) r.add("Friendly and warm")
        if (has(t, "^\\s*(k|ok|okay|fine|sure|whatever)\\.?\\s*$")) r.add("Very short — could be busy, could be cool; don't read too much into one word")
        if (has(t, "\\b(please|kindly|regards|dear)\\b") && r.isEmpty()) r.add("Polite and formal")
        if (r.isEmpty()) r.add("Neutral — nothing in the words themselves says they're upset")
        return r
    }

    /** "rent" → "Rent", but "iPhone" stays "iPhone". */
    fun capFirst(s: String): String {
        if (s.length > 1 && s[1].isUpperCase()) return s
        return s.replaceFirstChar { it.uppercase() }
    }

    private fun splitting(s: String, pattern: String): List<String> {
        return s.split(Regex(pattern, RegexOption.IGNORE_CASE))
    }

    /** The choices in a decision, read from how it's asked: "A or B", "A vs B", or "should I X" (X, or stay). */
    fun decisionOptions(raw: String): List<Option> {
        // The question is one sentence; what follows ("My lease ends in March.") is about it, not part of a choice.
        val asked = raw.trim().split(Regex("(?<=[?.!])\\s+|\\n+")).let { ss -> ss.firstOrNull { has(it, "\\bor\\b|\\bvs\\b|\\bversus\\b") } ?: ss.firstOrNull { has(it, "\\bshould i\\b") } ?: ss.first() }
        val t = asked.trim().trim('?', '.', '!', ' ', '\n', '\r', '\t')
        val lead = Regex("(?i)^(should i|do i|which is better[:,]?|help me decide[:,]?|i can'?t decide (between|whether to)?)\\s*(?:(move|go|travel|fly|switch) to\\s+)?")
        val body = t.replace(lead, "")
        for (sep in listOf("""\s+vs\.?\s+""", """\s+versus\s+""", """\s+or\s+""")) {
            val parts = splitting(body, sep).map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 2 && !parts.last().lowercase().startsWith("not")) {
                return parts.take(4).map { Option(capFirst(it), mutableListOf(), mutableListOf()) }
            }
        }
        val what = body.replace(Regex("(?i)\\s+or not$"), "")
        // A whole sentence is not a choice: then the person adds their own (the iPhone's rule).
        if (what.contains(",") || what.split(" ").size > 14 || ThinkStarts.isHelpRequest(t)) return emptyList()
        return listOf(
            Option(capFirst(what), mutableListOf(), mutableListOf()),
            Option("Stay as you are", mutableListOf(), mutableListOf()),
        )
    }

    /** Every answer passes through here before it's shown — the twin of iOS `checked`: a decision gets "The numbers"
     *  worked out exactly, loses pros that get the arithmetic backwards, and loses a reply that only repeats the ask. */
    fun checked(a: Answer, asked: String): Answer {
        if (a.kind != Kind.DECISION && a.options.isEmpty()) return a
        var sections = a.sections
        val nums = ThinkNumbers.compare(asked)
        if (nums != null && sections.none { it.title == "The numbers" }) {
            sections = listOf(Section("The numbers", nums)) + sections
        }
        val names = a.options.map { it.name }
        val options = a.options.map { o ->
            val others = names.filter { it != o.name } + asked
            Option(o.name, o.pros.filter { !ThinkNumbers.wrongUpfront(it.text, o.name, others) }.toMutableList(), o.cons.toMutableList())
        }
        val rewrite = if (repeats(a.rewrite, asked)) "" else a.rewrite
        return a.copy(sections = sections, options = options, rewrite = rewrite)
    }

    /** True when `text` is mostly the person's own words back at them. */
    fun repeats(text: String, asked: String): Boolean {
        fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()
        val w = words(text)
        val q = words(asked)
        if (w.isEmpty()) return false
        return w.intersect(q).size.toDouble() / w.size >= 0.6
    }

    fun builtIn(raw: String, region: String? = null, nowMs: Long = System.currentTimeMillis()): Answer {
        val a = builtInCore(raw, region, nowMs)
        return a.copy(tone = tone(raw))
    }

    private fun builtInCore(raw: String, region: String?, nowMs: Long): Answer {
        val text = raw.trim()
        if (needsSupport(text)) {
            return Answer(
                kind = Kind.WORRY,
                understood = "It sounds like you're in a lot of pain right now.",
                headline = "You don't have to carry this alone",
                sections = listOf(Section("Right now", listOf(
                    "Please reach out to someone today — a helpline, a friend, or someone you live with.",
                    "If you're in immediate danger, call your local emergency number."))),
                support = support(region)
            )
        }
        // One right answer: worked out, never guessed.
        ThinkExact.answer(text, nowMs)?.let { return it }
        val k0 = kind(text)
        ThinkExact.ready(text, k0)?.let { return it }
        return when (val k = k0) {
            Kind.WORRY -> {
                val found = themesIn(text)
                val sections = ArrayList<Section>()
                if (found.isNotEmpty()) {
                    sections.add(Section("What's weighing on you", found.map { "${com.handytools.app.I18n.t(it.first.name)}: ${it.second.joinToString(", ")}" }))
                }
                for ((th, _) in found) {
                    val control = th.control.toMutableList()
                    if (th.name == "Money" && has(text, "\\bmargin")) {
                        control.add(1, "Margin debt can force sales at the worst moment: know your margin balance and how far prices can fall before a margin call.")
                    }
                    sections.add(Section(com.handytools.app.I18n.f("%@ — what you can do", com.handytools.app.I18n.t(th.name)), control))
                }
                if (found.isEmpty()) {
                    sections.add(Section("What you can do", listOf(
                        "Write each worry on its own line. Next to each, write the one thing you could do about it — or 'nothing right now'.",
                        "Cross out the ones that are 'nothing right now'. What's left is your real list, and it's shorter.")))
                }
                val steps = found.map { it.first.firstStep }.toMutableList()
                if (has(text, "\\bmargin")) {
                    steps.add(minOf(1, steps.size), Step("Check your margin balance and how close you are to a margin call", 10))
                }
                if (has(text, "overwhelm|too much|can'?t cope|stress|anxious|panic") && found.none { it.first.name == "People" }) {
                    steps.add(Step("Tell one person you trust how you're really doing", 5))
                }
                if (steps.size < 3) steps.add(Step("Write down the one thing that would make tomorrow a bit lighter", 5))
                val money = found.any { it.first.name == "Money" }
                Answer(
                    kind = Kind.WORRY,
                    understood = if (found.size > 1) com.handytools.app.I18n.f("A lot is landing at once — %@ — and that's why it feels overwhelming.", found.joinToString(", ") { com.handytools.app.I18n.t(it.first.name).lowercase() })
                    else "That's a heavy load, and it makes sense that it feels overwhelming.",
                    headline = "Make it smaller, one piece at a time",
                    sections = sections,
                    steps = steps.take(4),
                    recommendation = if (money)
                        "Start with the money picture on paper tonight — the debt with a deadline or the highest interest goes first. If it's more than you can sort alone, a free nonprofit credit counselor can go through it with you."
                    else "Pick the smallest step above and do it today. Momentum beats a perfect plan.",
                    followUps = if (money) listOf("How do I pay down debt with the highest interest first?", "What should I ask a credit counselor?", "How do I stop panicking about losses?")
                    else listOf("What should I do first?", "How do I stop overthinking this?"),
                    caution = if (money) "General guidance, not financial advice." else null
                )
            }
            Kind.TASKS -> {
                val tasks = ThinkingEngine.tasks(text, nowMs)
                Answer(
                    kind = Kind.TASKS,
                    understood = if (tasks.size == 1) "1 thing to get done." else com.handytools.app.I18n.f("%@ things to get done.", tasks.size),
                    headline = "Your list, tidied",
                    steps = tasks.map { Step(it.text.replaceFirstChar { c -> c.uppercase() }, null) },
                    recommendation = if (tasks.size > 1) "Do the quickest one first — it gets you moving." else "Give it a time today, so it happens.",
                    followUps = if (tasks.size > 1) listOf("Which of these should I do first?", "Plan my day around these") else listOf("Plan my day around this")
                )
            }
            Kind.JUDGE -> {
                val m = Regex("[:\"“](.+)$").find(text)
                val quoted = m?.value?.trim(':', '"', '“', '”', ' ') ?: text
                val read = reading(quoted)
                Answer(
                    kind = Kind.JUDGE,
                    understood = "You want to know how this message really comes across.",
                    headline = read[0].substringBefore(" — "),
                    sections = listOf(
                        Section("How it comes across", read),
                        Section("Before you reply", listOf(
                            "Read it once more as if a friend sent it — the kindest reading is usually closest.",
                            "If you're unsure, ask: a short \"Just checking — all good?\" clears it up fast."))),
                    recommendation = if (read.any { it.startsWith("Upset") || it.startsWith("Pointed") })
                        "Reply calmly and fix the thing they mention first; keep it short and skip the defending."
                    else "Take it at face value and reply normally.",
                    rewrite = "Thanks for letting me know — I'm on it.",
                    followUps = listOf("Write me a calm reply", "Am I overthinking this?"),
                    variants = listOf(
                        Variant("Friendly", "Thanks for the heads-up! I'll sort it out and get back to you."),
                        Variant("Short", "On it — will update you soon."),
                        Variant("Clear the air", "Just checking — is everything all right? Happy to talk it through."))
                )
            }
            Kind.DECISION -> {
                val options = decisionOptions(text)
                val asked = text.split(Regex("(?<=[?.!])\\s+|\\n+")).filter { it.isNotBlank() }
                val main = asked.firstOrNull { has(it, "\\bshould i\\b|\\bor\\b|\\bvs\\b") } ?: asked.first()
                val facts = asked.filter { it != main }.map { it.trim() }
                Answer(
                    kind = Kind.DECISION,
                    understood = if (options.size >= 2 && options[1].name != "Stay as you are") com.handytools.app.I18n.f("You're choosing between %@ and %@.", options.dropLast(1).joinToString(", ") { it.name }, options.last().name)
                        else com.handytools.app.I18n.f("You're deciding whether to %@.", main.replace(Regex("(?i)^.*?\\bshould i\\s+"), "").trim('?', '.', ' ')),
                    headline = "Questions that settle it",
                    sections = (if (facts.isEmpty()) emptyList() else listOf(Section("Keep in mind", facts))) + listOf(Section("Ask yourself", listOf(
                        "A year from now, which would I regret more — doing it or not doing it?",
                        "Can I undo it if it goes wrong? Easy to undo means try it.",
                        "What does it cost — money, time, and what I'd give up?",
                        "If a friend asked me this, what would I tell them?"))),
                    recommendation = "Weigh each side below — tap a point to make it matter more or less, and add your own. The lean updates as you go.",
                    followUps = listOf("What are the pros and cons?", "What would change your answer?"),
                    options = options
                )
            }
            Kind.PLACES -> {
                val qs = placeQueries(text)
                val names = qs.map { com.handytools.app.I18n.t(it).lowercase() }
                Answer(
                    kind = Kind.PLACES,
                    understood = com.handytools.app.I18n.f("You're looking for %@ near you.", names.joinToString(", ")),
                    headline = "Near you right now",
                    sections = if (has(text, "\\b(live )?(games?|match(es)?|sports?)\\b")) listOf(Section("Today's games", listOf(
                        "Sports bars show the big games on their screens; a stadium or arena has its own schedule. Tap a place to see its hours, or check today's listings below."))) else emptyList(),
                    recommendation = "Pick one place from each list below; a tap opens it in Maps, searched around you.",
                    places = qs
                )
            }
            Kind.QUESTION, Kind.MESSAGE, Kind.PREP, Kind.IDEA, Kind.RECIPE, Kind.ESTIMATE -> ThinkStarts.answer(text, k)
        }
    }

    /** The answer as plain text, to share or keep. Twin of iOS `ThinkBoxView.plain`. */
    fun plain(a: Answer): String {
        val out = ArrayList<String>()
        val say = { w: String -> com.handytools.app.I18n.t(w) }
        out.add(say(a.headline)); out.add(say(a.understood)); out.add("")
        if (a.rewrite.isNotEmpty()) { out.add(a.rewrite); out.add("") }
        for (s in a.sections) { out.add(say(s.title)); out.addAll(s.bullets.map { "• ${say(it)}" }); out.add("") }
        if (a.steps.isNotEmpty()) {
            out.add(say("Next steps"))
            out.addAll(a.steps.mapIndexed { i, s -> "${i + 1}. ${say(s.text)}" })
            out.add("")
        }
        for (o in a.options) {
            out.add("${say(o.name)} (${if (o.score >= 0) "+" else ""}${o.score})")
            out.addAll(o.pros.map { "  + ${it.text}" })
            out.addAll(o.cons.map { "  − ${it.text}" })
        }
        if (a.options.isNotEmpty()) out.add("")
        if (a.recommendation.isNotEmpty()) out.add(com.handytools.app.I18n.f("What I'd do: %@", say(a.recommendation)))
        return out.joinToString("\n").trim()
    }
}

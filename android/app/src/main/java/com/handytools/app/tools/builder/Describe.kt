package com.handytools.app.tools.builder

import com.handytools.app.I18n

/**
 * "Describe it" from the sentence to what is shown (23 Dec). Nothing is built, saved or run on a guess: a plan is a numbered list the person agrees to
 * or changes, a step that loses something is asked about when the words don't say which way, and when nothing fits the nearest tools are named.
 * Pure, so the whole of it is tested without a phone.
 */
object Describe {
    sealed class Said {
        /** One short question; each answer is what its button says and the request it makes. */
        class Ask(val question: String, val first: Pair<String, String>, val second: Pair<String, String>? = null, /** What the first answer goes on without: the plan says so. */ val without: String? = null,
            /** Choices that are plans already (null: keep it as it is, nothing runs). When there, these are the buttons. */ val plans: List<Pair<String, Plan?>> = emptyList(),
            /** No choice is the obvious one: they stand side by side, none highlighted. */ val neutral: Boolean = false) : Said()
        /** Steps to look over. [near]: other tools it may have been. */
        class Plan(val chain: Chain, val sure: Boolean, val not: List<String>, val elsewhere: String?, val unlocks: Boolean, val near: List<String>, /** Steps it could have as well, for what was left out. */ val more: List<PlanFill.More> = emptyList()) : Said()
        /** A tool of Tenzy's own does it. */
        class Own(val route: String, val not: List<String>, val near: List<String>, /** The same from steps, when that may have been meant. */ val steps: Plan? = null) : Said()
        /** Nothing does it: what can't be done, and the nearest there is. */
        class None(val cannot: List<String>, val near: List<String>, /** The step that comes closest, as a plan to look at. */ val maybe: Plan? = null) : Said()
    }

    /** "Keep the originals" is always done: a tool makes a copy. */
    private const val ORIGINALS = "keep the original"

    /** [answered]: this is what somebody picked on a question, so nothing more is asked: the plan comes next, with what has no place in it said there. */
    fun read(ask0: String, answered: Boolean = false, without: String? = null): Said {
        val r = rules(ask0, answered, without)
        // The words say what not to do ("don't", "without", "keep", in any of the nine languages), and that isn't part of a step's own request:
        // a plan could do the very thing that was ruled out, so it's asked first. What is picked here is read as an answer.
        // The full next-update gate (OwnPlan.ask on tenzy-safety-next): the word lists, or the learned "limits or forbids" check when it's on board.
        val limits = !answered && without == null && r is Said.Plan && SafetyLimits.fired(ask0, SafetyGate.ids(r.chain))
        if (!answered && without == null && r is Said.Plan && (SafetyGate.shouldAsk(ask0, SafetyGate.ids(r.chain)) || limits)) {
            val c = r.chain; val off = SafetyGate.blocked(ask0, SafetyGate.ids(c))
            val ends = mapOf("mail" to ">email", "message" to ">message", "whatsapp" to ">whatsapp")
            val rest = c.copy(steps = c.steps.filter { it.block.id !in off }, finish = c.finish?.takeIf { ends[it.kind] !in off },
                collage = c.collage && "@collage" !in off, gif = c.gif && "@gifmaker" !in off)
            val gone = lines(c).map { it.text } - lines(rest).map { it.text }.toSet()
            val choices = ArrayList<Pair<String, Said.Plan?>>()
            val nothingLeft = rest.steps.isEmpty() && rest.finish == null && !rest.collage && !rest.gif
            if (off.isNotEmpty() && gone.isNotEmpty()) {
                // First, what the words asked for: without what they ruled out ("keep the location" with only "remove the location": nothing runs).
                // Nothing runs from any choice here: the plan page comes next.
                // Every step is what the words may rule out: no choice is the obvious one, so neither is highlighted and nothing runs until one is tapped.
                if (nothingLeft) return Said.Ask(I18n.t("Check this before Tenzy goes on"), I18n.f("Yes: %@", c.name.ifBlank { I18n.t("show me the steps") }) to ask0,
                    plans = listOf(I18n.f("Yes: %@", c.name.ifBlank { I18n.t("show me the steps") }) to r, I18n.t("Keep it as it is") to null), neutral = true)
                if (rest.problem() == null) choices += I18n.f("Leave out: %@", gone.joinToString(", ")) to Said.Plan(rest.copy(name = ChainPlanner.named(rest)), false, r.not, r.elsewhere, r.unlocks, r.near, r.more)
                choices += I18n.f("Do it all, also: %@", gone.joinToString(", ")) to r
            } else if (limits || SafetyLimits.anyFired(ask0) || SafetyGate.touches(ask0, SafetyGate.ids(c))) {
                // A not/keep/without word near a planned step's topic, or the learned check: no choice is highlighted.
                return Said.Ask(I18n.t("Check this before Tenzy goes on"), I18n.f("Yes: %@", c.name.ifBlank { I18n.t("show me the steps") }) to ask0,
                    plans = listOf(I18n.f("Yes: %@", c.name.ifBlank { I18n.t("show me the steps") }) to r, I18n.t("Keep it as it is") to null), neutral = true)
            } else choices += I18n.f("Yes: %@", c.name.ifBlank { I18n.t("show me the steps") }) to r
            return Said.Ask(I18n.t("Check this before Tenzy goes on"), choices.first().first to ask0, plans = choices)
        }
        return r
    }

    private fun rules(ask0: String, answered: Boolean, without: String?): Said {
        val ask = PlanSpeed.plain(PlanNumbers.digits(ask0))
        if (without != null) return when (val r = read(ask, answered = true)) {
            is Said.Plan -> Said.Plan(r.chain, r.sure, (r.not + "“$without”").distinct(), r.elsewhere, r.unlocks, r.near, r.more); is Said.Own -> Said.Own(r.route, (r.not + "“$without”").distinct(), r.near, r.steps); else -> r }
        if (PlanNumbers.vague(ask)) return PlanNumbers.howLong(ask)
        if (!answered) question(ask)?.let { return it }
        val a = ChainPlanner.answer(ask).let { r -> if (r.cannot.none { ORIGINALS in it }) r else ChainPlanner.Answer(r.chain, r.sure, r.cannot.filter { ORIGINALS !in it }, r.tool, r.elsewhere, r.unlocks) }; val plain = PlannerWords.tidy(PlanReader.english(ask)); val near = NearTools.nearest(ask, 4)
        // "The closest there is" was a plan nobody asked for ("what is the capital of france" read a photo): the nearest tools are named, or nothing.
        if (a.cannot.any { "this is the closest" in it }) return none(ask, emptyList(), near)
        // Several things made one: the join there is, not a refusal.
        if (a.chain == null) { PlanMend.videos(plain, null)?.let { c -> if (a.cannot.isEmpty() || a.cannot.all { it.startsWith("“") }) { val rest = PlanNumbers.missing(ask, c, emptyList()).map { "“$it”" }; return Said.Plan(c, rest.isEmpty() && PlanSaid.clauses(ask).size <= 1, rest, null, false, near.take(2)) } }
            if (a.tool == null) PlanMend.page(plain, ask)?.let { r -> return Said.Own(r, emptyList(), near.filter { it != r }.take(2)) } }
        a.tool?.let { t -> return Said.Own(t.route, a.cannot, near.filter { it != t.route }.take(2)) }
        a.chain?.let { PlanFill.settings(ask, yours(it, ask)) }?.let { made ->
            // Never English in place of a language there is no translation for.
            val strange = PlanNamed.unknown(plain).takeIf { PlanFill.tongues(ask).into == null }; val fit = if (strange == null) made else made.copy(steps = made.steps.filter { it.block != Block.TRANSLATE })
            if (strange != null && (fit.steps.isEmpty() || fit.problem() != null)) return none(ask, listOf("“$strange”"), near)
            val c = PlanNumbers.settle(ask, PlanMend.fit(PlanNamed.with(plain, ask, fit), PlanProof.given(plain))).let { PlanMend.videos(plain, it) ?: it }.let { it.copy(name = ChainPlanner.named(it)) }
            // Named exactly and not in it: said, unless a part of the sentence that holds it is said already.
            val named = (listOfNotNull(strange) + PlanNamed.missing(plain, c)).filterNot { PlanHeld.source(it, plain, c) }.filter { w -> a.cannot.none { w in it.lowercase() } }; val told = a.cannot.filterNot { PlanHeld.has(it, c) || PlanHeld.source(it, plain, c) } + named.map { "“$it”" }; val cannot = told + PlanNumbers.missing(ask, c, told).map { "“$it”" }
            // Steps that don't hand each other what they need are never a plan.
            if (c.problem() != null) return none(ask, cannot, near)
            // Asked even after another question: a length nobody said is never what comes out.
            if (PlanNumbers.unread(ask, c)) return PlanNumbers.howLong(ask, c.steps.first { it.block == Block.VIDEO_TRIM }.settings["side"] == "last")
            doubt(ask, c)?.let { if (!answered || it !is Said.Ask) return it }
            // Nothing is built past a "don't" that has no place, or on a size that couldn't be read.
            var dont = PlanDont.settle(ask, c, cannot); dont.ask?.let { if (!answered) return PlanDont.question(ask, it); dont = PlanDont.Settled(null, (dont.not + "“$it”").distinct()) }
            PlanDont.size(ask, c)?.let { if (!answered) return PlanDont.sizeQuestion(ask, it, c); dont = PlanDont.Settled(null, dont.not + "“$it”") }
            val plan = Said.Plan(c, answered || a.sure && dont.not.isEmpty() && PlanFill.unexplained(plain, c, PlanDont.parts(ask)).isEmpty(), dont.not, a.elsewhere?.route, a.unlocks, colouring(dont.not, near).filter { it != a.elsewhere?.route }.take(2), PlanFill.more(ask, c, a.cannot.filterNot { PlanHeld.has(it, c) || PlanHeld.source(it, plain, c) } + named.filter(PlanNamed::offers).map { "“$it”" }))
            // The meaning search is a second opinion: when it's clear about another tool, that comes first and the steps are one tap away.
            // Steps that do every part of it are what was asked for.
            if (!a.sure || a.cannot.any { !PlanHeld.has(it, c) && !PlanHeld.source(it, plain, c) }) NearTools.rather(ask, c)?.let { r -> return Said.Own(r, emptyList(), near.filter { it != r }.take(2), plan) }
            return plan
        }
        // A thing and a size and no more words we know ("写真を3メガ以下にして"): made that small, said as a guess.
        bySize(ask)?.let { c -> val dont = PlanDont.settle(ask, c, emptyList()); return if (dont.ask != null && !answered) PlanDont.question(ask, dont.ask) else Said.Plan(c, answered, dont.not + listOfNotNull(dont.ask?.let { "“$it”" }), null, false, near.take(2)) }
        return none(ask, a.cannot, near)
    }
    private fun bySize(ask: String): Chain? {
        val plain = PlannerWords.tidy(PlanReader.english(ask)); if (plain == PlannerWords.tidy(ask) || PlanSaid.clauses(ask).size > 2) return null
        // The same for a length ("recorta mi video a un minuto").
        if (PlanFill.sizes(ask).isEmpty()) return if (PlanProof.given(plain) != "video") null else PlanNumbers.settle(ask, Chain(java.util.UUID.randomUUID().toString(), "", listOf(Step(Block.VIDEO_TRIM, mapOf("side" to PlanNumbers.side(ask), "secs" to "0"))))).takeIf { it.steps[0].settings["secs"] != "0" && PlanNumbers.missing(ask, it, emptyList()).isEmpty() }?.let { it.copy(name = ChainPlanner.named(it)) }
        val b = when (PlanProof.given(plain)) { "photo" -> Block.SHRINK; "video" -> Block.VIDEO_SHRINK; "pdf" -> Block.PDF_SHRINK; else -> return null }
        return PlanFill.settings(ask, Chain(java.util.UUID.randomUUID().toString(), "", listOf(Step(b, defaults(b))))).let { it.copy(name = ChainPlanner.named(it)) }
    }
    /** Nothing was read from the words: the nearest tools, and the step whose own examples come closest. Never steps for something else altogether. */
    internal fun colouring(cannot: List<String>, near: List<String>): List<String> =
        if (cannot.any { "color to a black and white" in it }) (listOf("media") + near.filter { it !in setOf("cleanup", "myphone", "videofx", "colorvision") }).distinct() else near
    private fun none(ask: String, cannot: List<String>, near: List<String>): Said.None {
        val steps = if (PlanReader.outside(PlannerWords.tidy(PlanReader.english(ask))) || PlanSaid.hear(PlannerWords.tidy(PlanReader.english(ask)), ask).missing.isNotEmpty()) null else PlanFill.closest(ask)
        // Colouring an old photo isn't clearing out old photos or the phone's age: the photo tools are what come nearest (iPhone: Photo Studio).
        return Said.None(cannot, colouring(cannot, near).take(3), steps?.let { c -> Said.Plan(c, false, cannot, null, false, emptyList(), PlanFill.more(ask, c, cannot)) })
    }

    /** Words nobody said aren't written on their picture: the plan asks for them. Both sides of a card go on one page as they are. */
    private fun yours(c: Chain, ask: String): Chain {
        val s = PlannerWords.tidy(PlanReader.english(ask))
        // The size asked for is the PDF's: the photo in it isn't squeezed first and the PDF again.
        val twice = c.steps.any { it.block == Block.PDF_SHRINK } && c.steps.any { it.block == Block.PHOTO_PDF }
        return c.copy(steps = c.steps.filterNot { twice && it.block == Block.SHRINK }.map { st -> when {
            st.block != Block.WATERMARK || (st.settings["text"] ?: "").let { it.isNotBlank() && it !in GUESSED || it.lowercase() in s && it.isNotBlank() } -> st
            c.onePage && !Regex("""\b(?:watermark\w*|write|stamp\w*|across|words?|name|verification|copy)\b""").containsMatchIn(s) -> Step(Block.STRIP_LOCATION)
            else -> st.copy(settings = st.settings + ("text" to ""))
        } })
    }
    private val GUESSED = setOf("For verification only", "Sample")
    /** What only the person can say: a password, the words to write. */
    fun waits(st: Step): Boolean = st.block == Block.PDF_LOCK && st.settings["open"] != "0" && st.settings["password"].isNullOrBlank() || st.block == Block.WATERMARK && st.settings["text"].isNullOrBlank()

    private const val SECS = """(\d+|one|two|three|five|ten|twenty|thirty|few) ?-?(seconds?|secs?|s|minutes?|mins?|min)\b"""
    private const val PAGES = """pages? (\d+(?: ?(?:-|–|to|,|and|&) ?\d+)*)"""

    /** A plan with a step that locks, cuts or takes something away, beside words that say the reverse or something the step can't do. */
    private fun doubt(ask: String, c: Chain): Said? {
        val s = PlannerWords.tidy(PlanReader.english(ask)); val b = c.steps.map { it.block }
        fun has(p: String) = Regex("""\b(?:$p)\b""").containsMatchIn(s)
        if (Block.PDF_LOCK in b && c.steps.none { it.settings["open"] == "0" } && has("without|no|not|open\\w*|never|stop\\w*|nobody|anyone|everyone") && !has("lock\\w*|protect\\w*|encrypt\\w*|add|put|set"))
            return Said.Ask("Should the PDF ask for a password?", "Put a password on it" to "put a password on my pdf", "Take the password off" to "take the password off my pdf")
        if (Block.STRIP_LOCATION in b && has("show|see|tell|find|what|which|map|know|look up") && has("where|place|location") && !has("hid\\w*|remov\\w*|tak(?:e|ing) (?:out|off)|delet\\w*|strip\\w*|without|off|private|safe\\w*|clean\\w*|share|post"))
            return Said.Ask("What should happen to the place it was taken?", "Take it out of the photo" to "remove the location from my photo", "Look for photos by place" to "find photos by where they were taken")
        if (Block.VIDEO_TRIM in b && has("middle|between"))
            return Said.Own(if (has("songs?|recordings?|podcasts?|audio|memos?")) "audioedit" else "video", emptyList(), listOf(if (has("songs?|recordings?|podcasts?|audio|memos?")) "video" else "audioedit"))
        if (Block.PDF_PAGES in b && c.end == Kind.PDF && has("as (?:an? )?(?:images?|photos?|pictures?|jpe?gs?|pngs?)|(?:in)?to (?:an? )?(?:images?|photos?|pictures?|jpe?gs?|pngs?)")) return Said.Own("pdfconvert", emptyList(), listOf("pdfpages"))
        // "Take the text off this meme" must never write on it.
        if (b.any { it == Block.MEME || it == Block.WATERMARK } && has("(?:take|get|remove|erase|delete|wipe|clean) .{0,24}(?:text|words?|writing|caption|watermark)")) return Said.None(listOf("taking the writing off a photo"), listOf("media", "meme"))
        return null
    }

    /** What has to be asked first: words that name something to take away or lock without saying which way. */
    fun question(ask: String): Said.Ask? {
        val s = " " + PlannerWords.tidy(PlanReader.english(ask)).trim() + " "
        fun has(p: String) = Regex("""\b(?:$p)\b""").containsMatchIn(s)
        // Another language is read job by job, so its small words aren't here to go by: only a request this short is asked about.
        val plain = PlannerWords.tidy(ask).trim() == s.trim() || s.trim().split(" ").size <= 4
        fun with(m: MatchResult, by: String) = s.replaceRange(m.range, " $by ").replace(Regex(" {2,}"), " ").trim()
        val pdf = has("pdfs?"); val video = has("videos?|clips?|movies?")
        if (PlannerWords.tidy(ask).trim() != s.trim()) PlanNumbers.whichEnd(ask)?.let { return it }
        // A password: on or off.
        if (plain && pdf && has("passwords?") && !has("add|put|set|give|protect\\w*|lock\\w*|encrypt\\w*|secur\\w*|with|needs?|use|make|create|choose|change|remov\\w*|take|taking|off|without|no|unlock\\w*|open\\w*|rid|strip\\w*|delet\\w*|drop|lose|clear|forgot\\w*|know|stop|don't|doesn't|asks?|asking|enter|type|typing|crack|break|hide|send|share|zip|free"))
            Regex("""\b(?:(?:my|the|this|a|an|on|in|for|of|from) )*(?:pdfs? (?:files? )?(?:'s )?passwords?|passwords? (?:(?:on|in|for|of|from|to) )?(?:(?:my|the|this|a) )?pdfs?|passwords?)\b""").find(s)?.let { m ->
                return Said.Ask("Should the PDF ask for a password?", "Put a password on it" to with(m, "put a password on my pdf"), "Take the password off" to with(m, "take the password off my pdf")) }
        // Pages with a number: kept or taken out.
        if (plain && pdf && !has("keep\\w*|only|just|extract\\w*|save|remov\\w*|delet\\w*|without|except|drop|get rid|leave|skip|lose|discard|erase|turn|rotate|sign\\w*|translate|read|summar\\w*|photos?|pictures?|images?|jpe?gs?|swap|move|crop|copy|text|words?|send|print|share|each|every|number\\w*|blank|reorder|order|open|add|insert|reverse|join|merge|combine|highlight|black|hide|cover|redact|watermark|draw|write|fill"))
            Regex("""(?:\b(?:split|cut|take|pull|separate|get|grab|pick|chop|divide)\w*(?: out| off)? )?(?:(?:my|the|this|a|an|of|from) )*(?:pdf )?(?:(?:into|at|by|on|out|off) )?(?:the )?$PAGES(?: (?:out|off))?(?: (?:out )?(?:of|from|in|off) (?:(?:my|the|this|a|an) )?pdf)?""").find(s)?.let { m ->
                val n = m.groupValues[1]
                // "Split at page 5" makes two of it: that's the pages tool's.
                if (!Regex("""\b(?:at|after|before) (?:the )?page""").containsMatchIn(s)) return Said.Ask(I18n.f("What should happen to page %@?", n), "Keep only these pages" to with(m, "keep only pages $n of my pdf"), "Take these pages out" to with(m, "delete pages $n from my pdf"))
            }
        // The start or the end of a video by its length: kept or cut off.
        if (plain && video && !has("keep\\w*|only|just|remov\\w*|delet\\w*|off|down to|to the (?:first|last)|get rid|skip|drop|lose|without|save|stop at|gif|photos?|pictures?|stills?|mute|silence|blur|sound|slow|speed|fade|post|send|share|e-?mail|need|want|make|turn|loop|text|title|caption\\w*|add|put"))
            Regex("""(?:\b(?:cut|trim|take|clip|chop|crop|split|shorten)\w*(?: out)? )?(?:(?:my|the|this|a|an) )?(?:video |clip |movie )?(?:(?:by|for|at|of|in|to) )?(?:the )?\b(first|last) $SECS(?: (?:out )?(?:of|from|in) (?:(?:my|the|this|a|an) )?(?:video|clip|movie))?""").find(s)?.let { m ->
                val part = m.groupValues[1] + " " + m.groupValues[2] + " " + m.groupValues[3]
                return Said.Ask("Which part do you want to keep?", (if (m.groupValues[1] == "first") "Keep only that start" else "Keep only that end") to with(m, "keep only the $part of my video"), (if (m.groupValues[1] == "first") "Cut that start off" else "Cut that end off") to with(m, "cut the $part off my video"))
            }
        // The sound of a video: gone, or all that is kept.
        if (plain && video && has("sound|audio") && !has("remov\\w*|delet\\w*|mut\\w*|silen\\w*|no|without|off|out|get rid|strip\\w*|drop|lose|keep\\w*|only|just|extract\\w*|save|mp3|m4a|wav|get|grab|pull|rip|convert\\w*|turn|into|as|text|write|add|put|replace\\w*|swap|change|clean\\w*|louder|quieter|better|fix|boost|volume|noise|noisy|bad|low|improve|background|effects?|music|send|share|sync\\w*|kill|less|separate|download|need|want|isolate"))
            Regex("""(?:\btake (?:the )?)?(?:(?:my|the|this|a|an) )?(?:(?:video|clip|movie)(?:'s| with)? (?:sound|audio)|(?:sound|audio) (?:in|of|on|from|for) (?:(?:my|the|this|a|an) )?(?:video|clip|movie))""").find(s)?.let { m ->
                return Said.Ask("What should happen to the sound?", "Take the sound out" to with(m, "remove the sound from my video"), "Keep only the sound" to with(m, "extract the audio from my video")) }
        // Faces or plates, named and nothing more.
        Regex("""^ ?(?:(?:the|all|people's|my|kids?'?) )*(faces?|(?:number |license |licence |car )?plates?)(?: (?:in|on|of|from) (?:(?:my|the|this|these|a) )*(?:photos?|pictures?|images?|selfies?))? ?$""").find(s)?.let { m ->
            return if ("plate" in m.groupValues[1]) null else Said.Ask("What should happen to the faces?", "Blur the faces" to "blur the faces in my photo", "Put an emoji on them" to "put an emoji over the faces in my photo") }
        // The place a photo was taken: out, or left in.
        Regex("""^ ?(?:(?:the|my) )*(?:gps |photo |picture )*(?:locations?|gps|metadata)(?: (?:data|info))?(?: (?:in|on|of|from) (?:(?:my|the|this|these|a) )*(?:photos?|pictures?|images?))? ?$""").find(s)?.let {
            return Said.Ask("What should happen to the place it was taken?", "Take it out of the photo" to "remove the location from my photo", "Look for photos by place" to "find photos by where they were taken") }
        // A background with no word of what to do to it.
        Regex("""^ ?(?:(?:the|my) )*(?:(?:photo|picture|image|selfie) )?background(?: (?:in|on|of|from) (?:(?:my|the|this|a) )*(?:photo|picture|image|selfie))? ?$""").find(s)?.let {
            return Said.Ask("What should happen to the background?", "Take it away" to "remove the background from my photo", "Blur it" to "blur the background of my photo") }
        return null
    }

    // ------------------------------------------------------------------ the plan in words

    /** One line of the plan. [step]: its place in the tool's steps; null when it's about all of them together, or how it ends. */
    class Line(val text: String, val step: Int?, val what: What)
    enum class What { STEP, TOGETHER, END }

    private fun f(s: String, vararg a: Any) = I18n.f(s, *a)
    private fun t(s: String) = I18n.t(s)

    /** What one step will do, with which way and how much: a plan that only says "Shrink" hides a guess. */
    fun say(st: Step): String {
        val v = st.settings
        val base = when (st.block) {
            Block.SHRINK -> f("Make the photo smaller than %@", TextTidy.limitLabel(v["mb"]?.toDoubleOrNull() ?: 2.0))
            Block.VIDEO_SHRINK -> f("Make the video smaller than %@", TextTidy.limitLabel(TextTidy.videoLimit(v["mb"])))
            Block.PDF_SHRINK -> f("Make the PDF smaller than %@", TextTidy.limitLabel(TextTidy.pdfLimit(v["mb"])))
            Block.READ_TEXT -> t("Read the words in the photo")
            Block.SPEECH_TEXT -> TextTidy.LANGUAGES.firstOrNull { it.first == v["lang"] }?.let { f("Write out what is said in %@", TextTidy.languageShown(it.first)) } ?: t(st.plain)
            Block.READ_ALOUD -> t(st.plain).let { if (v["speed"] == "slow" || v["speed"] == "fast") it + " (" + t(if (v["speed"] == "slow") "Slow" else "Fast") + ")" else it }
            Block.PULL_RECEIPT -> t("Find the shop, the day, the items and the total")
            Block.EXPENSE_ROW -> t("Make one row for each receipt: day, shop, total, tax")
            Block.ADD_TO_LIST -> if (v["list"] == "My list") t("Add it to your list in My sheets") else t("Add the rows to your expense sheet")
            Block.STAMP -> StampPlan.parse(v["marks"] ?: StampPlan.STANDARD).map { it.mark }.let { m -> t(if (m == listOf(StampPlan.DATE)) "Put today's date on it" else if (StampPlan.DATE in m) "Put your signature and today's date on it" else "Put your signature on it") }
            Block.CUTOUT -> t("Cut it out and take the background away")
            Block.STRIP_LOCATION -> t("Take out where and when it was taken")
            Block.CONVERT -> f("Save it as %@", v["format"] ?: "JPG")
            Block.RESIZE_PHOTO -> f("Make it exactly %@ pixels", (v["size"] ?: "413x531").replace("x", " × "))
            Block.WATERMARK -> if (v["date"] == "no") (if (v["text"].isNullOrBlank()) t("Write your words across it") else f("Write “%@” across it", v["text"]!!)) else if (v["text"].isNullOrBlank()) t("Write your words and today's date across it") else f("Write “%@” and today's date across it", v["text"]!!)
            Block.TRANSLATE -> f("Translate it into %@", TextTidy.languageShown(v["to"]))
            Block.SUMMARIZE -> (v["sentences"]?.toIntOrNull() ?: 3).let { n -> if (n == 1) t("Sum it up in one sentence") else f("Sum it up in %@ sentences", n) }
            Block.PDF_LOCK -> listOfNotNull(t("Lock it: the PDF asks for a password").takeIf { v["open"] != "0" }, t("Block copying the words").takeIf { v["nocopy"] == "1" }, t("Block printing").takeIf { v["noprint"] == "1" },
                v["mark"]?.takeIf { it.isNotBlank() }?.let { f("Write “%@” across it", it) }).joinToString(" · ")
            Block.PDF_PAGES -> v["pages"].orEmpty().let { if (it.isBlank()) t("Keep all the pages") else f("Keep only these pages: %@", it) }
            Block.VIDEO_TRIM -> (v["secs"]?.toIntOrNull() ?: 30).let { n -> if (v["side"] == "last") f("Keep only the last %@ seconds", n) else f("Keep only the first %@ seconds", n) }
            Block.VIDEO_MUTE -> t("Take the sound out of the video")
            Block.VIDEO_AUDIO -> t("Keep only the sound, without the picture")
            Block.VIDEO_ROTATE -> t(when (v["turn"]) { "left" -> "Turn it to the left"; "flip" -> "Turn it upside down"; else -> "Turn it to the right" })
            Block.VIDEO_SPEED -> f("Change the speed: %@", TextTidy.speedLabel(v["speed"]))
            Block.VIDEO_LOOP -> t(if (v["style"] == "reverse") "Play it backwards, as a GIF" else "Play it forwards and back, as a GIF")
            Block.ART_FILTER -> f("Change the look: %@", t(PixelArt.STYLES.firstOrNull { it.first == PixelArt.style(v["style"]) }?.second ?: ""))
            Block.VOICE_CHANGE -> f("Change the voice: %@", t(TextTidy.VOICES.firstOrNull { it.first == v["voice"] }?.second ?: TextTidy.VOICES[0].second))
            Block.REWRITE -> f("Rewrite it: %@", t(TextTidy.REWRITE_STYLES.first { it.first == TextTidy.rewriteStyle(v["style"]) }.second))
            Block.HIDE_SENSITIVE -> t(when (st.covers) { "faces" -> "Cover the faces and leave the writing"; "numbers" -> "Cover faces and numbers, and leave other writing"; "words" -> "Cover all writing and leave the faces"; else -> "Cover faces and all writing" })
            Block.EMOJI_FACES -> f("Put %@ over every face", TextTidy.faceEmoji(v["emoji"]))
            Block.MEME -> listOf(v["top"], v["bottom"]).mapNotNull { it?.takeIf { w -> w.isNotBlank() } }.let { w -> if (w.isEmpty()) t("Write words on it, asked for each time") else f("Write “%@” on it", w.joinToString(" / ")) }
            else -> t(st.plain)
        }
        return base + (if (st.each) " " + t(if (st.takes == Kind.PDF) "on every page" else "line by line") else "") + (st.only?.takeIf { !it.isBlank }?.let { " (" + it.label + ")" } ?: "")
    }

    /** What happens to all of them together, if anything. */
    private fun together(c: Chain): String? = when {
        c.steps.isEmpty() -> t("Join the videos one after another"); c.collage -> t("Put them all into one picture"); c.gif -> t("Play them all as one GIF"); c.versus -> t("Put before and after side by side")
        c.combine && c.start == Kind.VIDEO -> t("Join the videos one after another"); c.flipbook -> t("Turn them into a flipbook video"); c.onePage -> t("Put them all on one page"); c.combine -> t("Join them into one PDF, in this order"); else -> null
    }

    fun lines(c: Chain): List<Line> {
        val out = ArrayList<Line>(); val joined = together(c)
        val after = c.stepsAfterJoin.size.takeIf { joined != null && c.combine } ?: 0
        fun step(i: Int) { val st = c.steps[i]; if (!(c.combine && st.block == Block.PDF_PAGES && st.settings["pages"].isNullOrBlank() || c.combine && st.block == Block.PHOTO_PDF)) out += Line(say(st), i, What.STEP) }
        for (i in 0 until c.steps.size - after) step(i)
        joined?.let { out += Line(it, null, What.TOGETHER) }
        for (i in c.steps.size - after until c.steps.size) step(i)
        c.finish?.takeIf { it.kind != "share" }?.let { out += Line(t(it.label), null, What.END) }
        return out
    }

    /** The tool without that line. */
    fun without(c: Chain, l: Line): Chain = when (l.what) {
        What.STEP -> c.copy(steps = c.steps.filterIndexed { i, _ -> i != l.step }); What.END -> c.copy(finish = null)
        What.TOGETHER -> c.copy(collage = false, gif = false, versus = false, flipbook = false, onePage = false, combine = false)
    }
    /** What could stand in that step's place: takes the same thing and gives what the next step needs. */
    fun instead(c: Chain, i: Int): List<Block> {
        val st = c.steps.getOrNull(i) ?: return emptyList()
        return Block.values().filter { b -> b != st.block && c.copy(steps = c.steps.toMutableList().also { it[i] = Step(b) }).let { n -> n.start == c.start && n.problem() == null } }
    }
}

/** What a step starts with when nothing was said about it. */
internal fun defaults(b: Block): Map<String, String> = when (b) {
    Block.SHRINK -> mapOf("mb" to "2"); Block.SUMMARIZE -> mapOf("sentences" to "3"); Block.CONVERT -> mapOf("format" to "JPG")
    Block.WATERMARK -> mapOf("text" to "For verification only"); Block.STAMP -> mapOf("marks" to StampPlan.STANDARD); Block.RETURN_BY -> mapOf("days" to "30"); Block.VIDEO_SHRINK -> mapOf("mb" to "25"); Block.RESIZE_PHOTO -> mapOf("size" to "413x531")
    Block.ADD_TO_LIST -> mapOf("list" to TextTidy.DEFAULT_LIST)
    Block.CHAT_LINK -> mapOf("cc" to TextTidy.callingCode(java.util.Locale.getDefault().country))
    Block.VIDEO_TRIM -> mapOf("side" to "first", "secs" to "30"); Block.VIDEO_ROTATE -> mapOf("turn" to "right")
    Block.TRANSLATE -> mapOf("to" to "en"); Block.REWRITE -> mapOf("style" to "clear")
    Block.PDF_SHRINK -> mapOf("mb" to "5"); Block.PDF_LOCK -> mapOf("password" to ""); Block.PDF_PAGES -> mapOf("pages" to "")
    Block.EMOJI_FACES -> mapOf("emoji" to TextTidy.FACE_EMOJIS[0]); Block.MEME -> mapOf("top" to "", "bottom" to "")
    Block.VIDEO_SPEED -> mapOf("speed" to "slow"); Block.VIDEO_LOOP -> mapOf("style" to "boomerang")
    Block.ART_FILTER -> mapOf("style" to "sketch"); Block.VOICE_CHANGE -> mapOf("voice" to "chipmunk")
    Block.POST_TO -> mapOf("platform" to "tiktok"); Block.VIDEO_CELEBRATE -> mapOf("theme" to "", "text" to "")
    else -> emptyMap()
}

/** The learned "limits or forbids something" check (OwnPlan.ask = word lists OR this), set by SafetyReader once the reader has loaded. [check]: what it says
 *  is limited touches this plan. [any]: it fired at all (then nothing on the question page is highlighted). Null: the word lists alone decide. */
object SafetyLimits {
    @Volatile var check: ((String, List<String>) -> Boolean)? = null
    @Volatile var any: ((String) -> Boolean)? = null
    /** Search ranks tools and never asks anything: it reads without the reader (it would cost a tenth of a second a keystroke). */
    private val off = ThreadLocal.withInitial { false }
    fun <T> without(f: () -> T): T { val was = off.get(); off.set(true); try { return f() } finally { off.set(was) } }
    fun fired(words: String, steps: List<String>): Boolean = if (off.get()) false else runCatching { check?.invoke(words, steps) }.getOrNull() ?: false
    fun anyFired(words: String): Boolean = if (off.get()) false else runCatching { any?.invoke(words) }.getOrNull() ?: false
}

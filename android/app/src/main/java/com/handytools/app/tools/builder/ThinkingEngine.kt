package com.handytools.app.tools.builder

/**
 * The structuring thinking tools that need no language model, so they deliver the same on every phone
 * (Android has no on-device LLM): Clear My Head and My Day. Both turn a brain-dump into clean, deduped
 * tasks, each already routed to its apps (via [ThinkingActions]) and given a concrete due time where it
 * has one. Pure and deterministic; the iOS twin (`ThinkingEngine.swift`) uses the same rules. The
 * language-model tools (Untangle, Crossroads, Plain, Reword, Prep) sit behind a separate engine.
 */
object ThinkingEngine {
    /** One task pulled from a dump: its words, the apps it flows into, and when it's due (if ever). */
    data class Task(val text: String, val actions: ThinkingActions.Plan, val due: Long?)

    private const val CUT = "\u001F"
    private const val VERBS = "pay|reply|respond|call|ring|phone|text|email|e-mail|message|book|clean|finish|send|go|get|pick|take|make|do|fix|return|renew|write|check|schedule|wash|walk|cook|order|cancel|file|submit|buy|drop|post|mail|tidy|vacuum|water|feed|study|read|prepare|prep|print|sign|update|start|sort|change|charge|collect|visit|meet|see|plan|organi[sz]e|answer|follow"

    /**
     * Split a brain-dump into candidate task lines — the iPhone's rules: by line, comma and semicolon; sentences
     * ("taxes. renew passport"); "but" / "then" / "also"; and "and" when a new job follows ("get groceries and reply to
     * Sarah's email"; "milk and eggs" stays one). Leading "I need to / should" is dropped; "so much to do" goes.
     */
    fun split(dump: String): List<String> {
        var pieces = dump.replace("’", "'").split('\n', '\r').flatMap { it.split(',', ';') }
        val ci = RegexOption.IGNORE_CASE
        pieces = pieces.flatMap { it.replace(Regex("(?<!\\b(?:dr|mr|mrs|ms|st|vs|etc|e\\.g|i\\.e|no|jr|sr))([.!?])\\s+(?=\\S)", ci), "$1$CUT").split(CUT) }
        pieces = pieces.flatMap { it.replace(Regex("\\s+(?:but|and then|then|also|plus)\\s+", ci), CUT).split(CUT) }
        pieces = pieces.flatMap { it.replace(Regex("\\s+and\\s+(?=(?:also\\s+)?(?:$VERBS)\\b)", ci), CUT).split(CUT) }
        return pieces.map { p ->
            p.trim().trim('.', '!', '?')
                .replace(Regex("^(?:and\\s+|so\\s+|oh\\s+and\\s+)?(?:i\\s+)?(?:still\\s+|really\\s+|also\\s+)?(?:need to|needs to|have to|has to|gotta|got to|should|must|want to|wanna|ought to|remember to|don't forget to|dont forget to|i'll|i will)\\s+", ci), "")
                .trim()
        }.filter { it.isNotEmpty() && !isFiller(it) }
    }

    /** "so much to do", "where do I start", "ugh" — words about the list, not a job on it. */
    fun isFiller(s: String): Boolean = Regex("^(?:ugh+|argh+|ok(?:ay)?|so|hmm+|help|lol|idk|(?:there's\\s+|i\\s+have\\s+|got\\s+)?(?:so much|too much|a lot|lots|loads|tons)(?:\\s+(?:of\\s+stuff|of\\s+things))?(?:\\s+to\\s+do|\\s+on\\s+my\\s+plate)?|where (?:do|should) i (?:even )?start|(?:my )?to ?do(?: list)?(?: today)?|today|things to do)$")
        .matches(s.lowercase().trim())

    /** Dump → unique enriched tasks (case-insensitive dedupe, first kept), in the order dumped. */
    fun tasks(dump: String, nowMs: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): List<Task> {
        val seen = HashSet<String>()
        val out = ArrayList<Task>()
        for (line in split(dump)) {
            if (!seen.add(line.lowercase())) continue
            out.add(Task(line, ThinkingActions.plan(line), ThinkingActions.dueDateMs(line, nowMs, zone)))
        }
        return out
    }

    /** Clear My Head: the tasks, deduped, in the order they came out. */
    fun clearMyHead(dump: String, nowMs: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): List<Task> =
        tasks(dump, nowMs, zone)

    /** My Day: the same tasks laid out by time — the ones with a due time in order, then the rest. */
    fun myDay(dump: String, nowMs: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): List<Task> {
        val all = tasks(dump, nowMs, zone)
        val timed = all.filter { it.due != null }.sortedBy { it.due!! }
        return timed + all.filter { it.due == null }
    }

    /** How loudly a task wants attention — the adaptive behaviour the thinking tools were asked for: a real
     * deadline is flagged plainly, a soft-but-actionable task earns a gentle nudge, and a trivial or vague
     * line stays quiet so the list never nags. Pure and deterministic; the iOS twin uses the same rules. */
    enum class Urgency { DEADLINE, NUDGE, QUIET }

    /** A short, everyday set of action verbs — a line with one and some substance is worth a nudge even
     * without a date; a bare fragment ("milk", "that thing") stays quiet. */
    val actionVerbs = setOf(
        "email", "send", "pay", "book", "buy", "get", "pick", "finish", "fix", "write", "reply", "submit",
        "renew", "cancel", "schedule", "order", "return", "print", "sign", "review", "ask", "check", "clean",
        "update", "plan", "prepare", "file", "draft", "confirm", "call", "text", "message", "follow",
    )

    /** Classify one task: dated → DEADLINE; a place/call or a real action verb with substance → NUDGE; else QUIET. */
    fun urgency(task: Task): Urgency {
        if (task.due != null) return Urgency.DEADLINE
        if (task.actions.isCall || task.actions.place != null) return Urgency.NUDGE
        val words = task.text.split(Regex("[^A-Za-z]+")).filter { it.isNotEmpty() }.map { it.lowercase() }
        if (words.any { it in actionVerbs }) return Urgency.NUDGE
        return Urgency.QUIET
    }
}

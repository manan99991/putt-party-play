package com.handytools.app.tools.builder

/**
 * The phone's own language model reading a request, where there is one (23 Dec). It only chooses from Tenzy's steps, and what it chooses passes the same
 * checks as everything else: known steps that fit together, starting from what was named, and nothing that locks or loses something unless the words ask
 * for it. Never the only way: without the model, or with an answer that doesn't pass, the rules and the nearest tools stand. The parsing is pure, tested.
 */
object PlanModel {
    /** Steps that can't be guessed at: they lock, hide or leave something out. */
    val losing = setOf(Block.PDF_LOCK, Block.PDF_PAGES, Block.VIDEO_TRIM, Block.VIDEO_MUTE, Block.VIDEO_AUDIO, Block.HIDE_SENSITIVE, Block.EMOJI_FACES, Block.STRIP_LOCATION, Block.CUTOUT, Block.VIDEO_VERTICAL)

    fun instructions(): String = "You turn a request into steps for an app. Answer with step ids only, one per line, in order. Use only these ids. If they can't do the whole request, answer NONE.\n" +
        Block.values().joinToString("\n") { "${it.id}: takes ${it.takes.name.lowercase()}, ${it.blurb}" }

    /** The steps in the model's answer, or null when they don't pass. */
    fun parse(answer: String, ask: String): Chain? {
        val rows = answer.lines().map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("""^\d+[.)]\s*"""), "").trim('`', ' ', '.') }.filter { it.isNotEmpty() }
        if (rows.isEmpty() || rows.size > 6) return null
        val steps = rows.map { r -> Step(Block.byId(r.substringBefore(':').trim()) ?: return null) }
        val s = PlannerWords.tidy(PlanReader.english(ask))
        // Said the other way round ("take the password off"): the model's word isn't taken for it.
        if (PlanSaid.hear(s, ask).missing.isNotEmpty()) return null
        val c = Chain(java.util.UUID.randomUUID().toString(), "", PlanProof.covering(s, Chain("x", "", steps)).steps.map { PlanComplete.filled(s, ask, it) })
        if (c.problem() != null || PlanProof.otherThing(s, c) || PlanProof.missed(s, c)) return null
        if (PlanProof.unasked(s, c).any { it in losing }) return null
        if (c.steps.any { it.block == Block.PDF_PAGES && it.settings["pages"].isNullOrBlank() }) return null
        return c.copy(name = ChainPlanner.autoName(c))
    }

    suspend fun read(ask: String): Chain? = com.handytools.app.tools.ai.OnDeviceAI.ask(instructions(), "Request: " + ask.take(400), 12_000)?.let { runCatching { parse(it, ask) }.getOrNull() }
}

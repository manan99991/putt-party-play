package com.handytools.app.ui

import androidx.compose.material.icons.outlined.AutoAwesome
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainTemplates

/**
 * One ranked list for every search box: the tools AND the ready-made jobs (as on the iPhone), so "organize my expenses from
 * photos into Excel" finds "Read a receipt into your expenses", not only whole tools. Pure, so it's unit-tested.
 */
object HomeSearch {
    sealed class Hit {
        data class Tool(val tool: HTool) : Hit()
        data class Flow(val chain: Chain) : Hit()
        val title: String get() = when (this) { is Tool -> HomeShelves.jobName(tool.route) ?: tool.name; is Flow -> chain.name }
        val key: String get() = when (this) { is Tool -> "t-" + tool.route; is Flow -> "f-" + chain.id }
    }

    /** A ready-made job a full tool does better is offered once, as the tool (the iPhone's Guide.coveredBy, in Android's names). */
    val coveredBy: Map<String, String> = mapOf("card-to-contact" to "cards", "safe-to-share" to "scrubber", "photo-under-2mb" to "fitit", "video-post" to "post",
        "sticker" to "sticker", "hide-sensitive" to "scrubber", "video-celebrate" to "videofx", "sticker-maker" to "sticker", "emoji-faces" to "faceemoji",
        "what-is-this" to "identify", "photo-comic" to "comicstrip", "meme" to "meme")

    /** Search words for a ready-made job, from the steps it uses (the iPhone's flowKeywords, 21 Dec). */
    fun keywords(c: Chain): List<String> {
        val k = LinkedHashSet<String>()
        for (s in c.steps) when (s.block) {
            Block.EXPENSE_ROW, Block.PULL_RECEIPT -> k += listOf("expense", "expenses", "spending", "spend", "budget", "receipt", "receipts", "money", "excel", "spreadsheet", "sheet", "csv", "xls", "cost", "costs", "weekly")
            Block.MAKE_TABLE -> k += listOf("spreadsheet", "excel", "sheet", "csv", "xls", "table", "rows", "columns", "data")
            Block.ADD_TO_LIST -> k += listOf("list", "log", "track", "tally", "running")
            Block.READ_TEXT, Block.PULL_DETAILS -> k += listOf("read", "scan", "photo", "image", "picture")
            else -> {}
        }
        return k.toList()
    }

    /** The page for the small jobs Tenzy does by itself: not a tool, but people look for it. */
    private val autoruns = HTool("autoruns", "Smart autoruns", "Small jobs done for you each day", 0, 0, vicon = androidx.compose.material.icons.Icons.Outlined.AutoAwesome)
    private val autorun = Regex("""\bauto ?-?runs?\b|\bsmart runs?\b|\bautomat\w*|\bby itself\b""")

    fun find(raw: String, mine: List<Chain> = emptyList(), limit: Int = 40, quick: Boolean = false): List<Hit> {
        val q = com.handytools.app.tools.builder.Ask.quick; val was = q.get(); q.set(quick)
        val found = try { search(raw, mine, limit) } finally { q.set(was) }
        return if (autorun.containsMatchIn(raw.lowercase())) (listOf(Hit.Tool(autoruns)) + found).take(limit) else found
    }

    private fun search(raw: String, mine: List<Chain>, limit: Int): List<Hit> {
        if (com.handytools.app.tools.builder.ReminderWords.isReminder(raw)) return emptyList()          // "remind me to call Mum at 6" is a reminder to set, not a search
        val tools = searchTools(raw)
        val byRoute = SEARCHABLE.associateBy { it.route }
        val flows = (mine + ChainTemplates.listed.filter { it.id !in coveredBy }).filter { it.steps.isNotEmpty() }
        val byId = flows.associateBy { it.id }
        val docs = SEARCHABLE.map { MeaningSearch.Doc(it.route, MeaningSearch.Kind.TOOL, listOfNotNull(HomeShelves.jobName(it.route), it.name).distinct().joinToString(" "), it.blurb, it.keywords) } +
            flows.map { c -> MeaningSearch.Doc(c.id, MeaningSearch.Kind.FLOW, c.name, c.steps.joinToString(" ") { it.block.title + " " + it.block.blurb }, keywords(c)) }
        val scored = MeaningSearch.rank(raw, docs, MeaningSearch::synonyms)
        // A whole sentence ("scan my receipts from the last day into my Excel sheet"): only what answers it well is listed, not every tool that
        // shares one word with it (1.2.71 listed "Watermark my ID" and "Hear the words in a photo" under it). Half the best score or more.
        val ranked = scored.mapNotNull { h ->
            if (h.kind == MeaningSearch.Kind.TOOL) byRoute[h.id]?.let { Hit.Tool(it) } else byId[h.id]?.let { Hit.Flow(it) }
        }
        // One plain word keeps the tuned order of the tools in front ("free up", "pdf"); a described job goes by meaning.
        // A sentence: searchTools already leads with what Describe understood (Ask), so that tool comes first here too.
        // A sentence, or words in a script without spaces: Ask's own understanding is the list — its first answer, the others that score at least half
        // as well, and ready-made tools whose steps are the ones it lined up. Nothing that only shares a word with it (25 Dec bug hunt: 613 of 1228
        // asks showed an unrelated tool in the top 4).
        val script = raw.any { it in '\u3040'..'\u30FF' || it in '\u4E00'..'\u9FFF' || it in '\u0900'..'\u097F' }
        // Two words or more ("what plant is this", "flashlight please") — not just two meaning words.
        // One word too (26 Dec: "receipts" listed Bill split and Invoice): Ask reads it, and the tuned word list answers only when Ask finds nothing.
        val sentence = raw.isNotBlank()
        val a = if (sentence && !com.handytools.app.tools.builder.Ask.quick.get()) com.handytools.app.tools.builder.SafetyLimits.without { com.handytools.app.tools.builder.Ask.understand(raw, flows) } else null
        val out: List<Hit> = if (a?.best != null) {
            val picks = (listOfNotNull(a.best) + a.others).filter { it.kind != com.handytools.app.tools.builder.Ask.Kind.STEPS }
            // Steps came first: the best tool for them, and only what is nearly as strong (90%); a tool first: others at 60% of it.
            val bar = (picks.firstOrNull()?.score ?: 0.0) * (if (a.best?.kind == com.handytools.app.tools.builder.Ask.Kind.STEPS) 0.9 else 0.6)
            // Steps came first: the tool people name for this, among the tools that do those steps ("sharpen a blurry picture" -> the photo
            // studio, not Clean up, which shares the word "blurry").
            val plannedBlocks = when (val sd = a.said) { is com.handytools.app.tools.builder.Describe.Said.Plan -> sd.chain.steps.map { it.block }; else -> emptyList() }
            val doers = plannedBlocks.flatMap { com.handytools.app.tools.builder.NearTools.homes(it) }.toSet()
            val lead = if (a.best?.kind == com.handytools.app.tools.builder.Ask.Kind.STEPS && doers.isNotEmpty())
                com.handytools.app.tools.builder.NearTools.ranked(com.handytools.app.tools.builder.Ask.english(raw)).firstOrNull { it.first in doers && it.first in byRoute }?.first else null
            if (lead != null) return (flows.filter { f -> f.steps.size >= 2 && f.steps.map { it.block }.toSet() == plannedBlocks.toSet() }.map { Hit.Flow(it) } +
                listOfNotNull(byRoute[lead]?.let { Hit.Tool(it) })).distinctBy { it.key }.take(limit)
            val firm = picks.filterIndexed { i, p -> i == 0 || p.score >= bar }.mapNotNull { p -> if (p.kind == com.handytools.app.tools.builder.Ask.Kind.FLOW) byId[p.id]?.let { Hit.Flow(it) } else byRoute[p.id]?.let { Hit.Tool(it) } }
            val planned = when (val sd = a.said) { is com.handytools.app.tools.builder.Describe.Said.Plan -> sd.chain.steps.map { it.block }.toSet(); else -> emptySet() }
            val same = if (planned.isEmpty()) emptyList() else flows.filter { f -> f.steps.size >= 2 && f.steps.map { it.block }.toSet() == planned }.map { Hit.Flow(it) }
            // One word: the tuned word list's own first answer is kept too ("medicine" -> Medicine reminders, which Ask's sentences don't name).
            val word = if (raw.trim().split(Regex("\\s+")).size == 1) tools.take(1).map { Hit.Tool(it) } else emptyList()
            (same + firm + word).ifEmpty { ranked.take(1) }
        } else {
            val lead = if (sentence) tools.take(1).map { Hit.Tool(it) } else emptyList()
            lead + if (MeaningSearch.core(raw).size <= 1 || ranked.isEmpty()) tools.map { Hit.Tool(it) } + ranked else ranked + tools.map { Hit.Tool(it) }
        }
        return out.distinctBy { it.key }.distinctBy { it.title.lowercase() }.take(limit)
    }
}

/** Home's list while typing (25 Dec: a keystroke took 1.6 s on an emulator): the quick list at once, then what Ask understood a moment after the
 *  typing pauses, worked out off the main thread. */
@androidx.compose.runtime.Composable
fun rememberSearch(query: String, mine: List<Chain>): List<HomeSearch.Hit> {
    val fast = androidx.compose.runtime.remember(query) { HomeSearch.find(query, mine, quick = true) }
    val full = androidx.compose.runtime.produceState<List<HomeSearch.Hit>?>(null, query) {
        value = null; kotlinx.coroutines.delay(220)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { HomeSearch.find(query, mine) }
    }
    return full.value ?: fast
}

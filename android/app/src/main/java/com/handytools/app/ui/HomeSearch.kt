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

    fun find(raw: String, mine: List<Chain> = emptyList(), limit: Int = 40): List<Hit> {
        val found = search(raw, mine, limit)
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
        val long = MeaningSearch.core(com.handytools.app.tools.builder.PlanReader.english(raw)).size >= 4
        val top = scored.firstOrNull()?.score ?: 0.0
        val ranked = scored.filter { !long || it.score >= top * 0.5 }.mapNotNull { h ->
            if (h.kind == MeaningSearch.Kind.TOOL) byRoute[h.id]?.let { Hit.Tool(it) } else byId[h.id]?.let { Hit.Flow(it) }
        }
        // One plain word keeps the tuned order of the tools in front ("free up", "pdf"); a described job goes by meaning.
        // A sentence: searchTools already leads with what Describe understood (Ask), so that tool comes first here too.
        // A whole sentence: what Ask understood leads (a ready-made tool that is exactly those steps first), then its other picks.
        val asked = if (long) com.handytools.app.tools.builder.SafetyLimits.without { com.handytools.app.tools.builder.Ask.understand(raw, flows) } else null
        val picked = asked?.let { a -> (listOfNotNull(a.best) + a.others).mapNotNull { p -> if (p.kind == com.handytools.app.tools.builder.Ask.Kind.FLOW) byId[p.id]?.let { Hit.Flow(it) } else byRoute[p.id]?.let { Hit.Tool(it) } } }
        val lead = picked ?: if (MeaningSearch.core(com.handytools.app.tools.builder.PlanReader.english(raw)).size >= 2) tools.take(1).map { Hit.Tool(it) } else emptyList()
        val rest = if (long) emptyList() else tools.map { Hit.Tool(it) }
        val out = lead + if (MeaningSearch.core(raw).size <= 1 || ranked.isEmpty()) rest + ranked else ranked + rest
        return out.distinctBy { it.key }.distinctBy { it.title.lowercase() }.take(limit)
    }
}

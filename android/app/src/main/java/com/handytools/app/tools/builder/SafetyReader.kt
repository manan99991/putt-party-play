package com.handytools.app.tools.builder

import kotlin.concurrent.thread

/**
 * Tenzy's own reader (OwnReader, the safety owner's from-zero model on tenzy-safety-next) in the app, for one narrow job: the learned "these words limit
 * or forbid something" check in front of every plan (OwnPlan.ask = word lists OR this). It loads once on a quiet background thread when the app starts;
 * until it's there, or if it can't load, the word lists alone decide, as in 1.0.26. It asks only when what it says is limited touches the plan (or it
 * can't name what is limited), and when it fires at all nothing on the question page is highlighted. Same as the iPhone's SafetyReader.swift.
 */
object SafetyReader {
    @Volatile var reader: OwnReader? = null; private set
    /** How long the load took, for the device test and diagnostics; -1 until loaded. */
    @Volatile var loadMs = -1L; private set
    @Volatile private var started = false

    fun start() { if (started) return; started = true; thread(name = "tenzy-reader", isDaemon = true, priority = Thread.MIN_PRIORITY) { load() } }

    @Synchronized fun load(): OwnReader? {
        reader?.let { return it }
        val t0 = System.nanoTime()
        fun res(n: String) = SafetyReader::class.java.getResourceAsStream("/tenzy/reader/$n")
        val bin = res("reader.bin") ?: return null; val pieces = res("pieces.tsv") ?: return null; val labels = res("labels.txt") ?: return null; val lim = res("limits.txt") ?: return null
        val r = runCatching { OwnReader(bin, pieces, labels).also { it.loadLimits(lim.bufferedReader().use { b -> b.readText() }) } }.getOrNull() ?: return null
        reader = r; loadMs = (System.nanoTime() - t0) / 1_000_000
        SafetyLimits.check = { words, steps -> limitedIn(r, words, steps).isNotEmpty() }
        SafetyLimits.any = { words -> heard(r, words).limits >= r.limitsAt }
        return r
    }

    /** The last few sentences read: the gate asks twice about the same words (touches the plan? fired at all?). */
    private val seen = object : LinkedHashMap<String, OwnReader.Heard>(16, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<String, OwnReader.Heard>?) = size > 8 }
    private fun heard(r: OwnReader, words: String): OwnReader.Heard = synchronized(seen) { seen[words] } ?: r.read(words.lowercase(java.util.Locale.ROOT).takeIf { it.length == words.length } ?: words).also { h -> synchronized(seen) { seen[words] = h } }

    /** OwnPlan.limitedIn (tenzy-safety-next): what the learned check says is limited in this plan. Empty unless it fired and a limited step, or one
     *  sharing its topic, is planned; when it can't name what is limited, the topics the words mention name it, and with none the whole plan counts. */
    fun limitedIn(r: OwnReader, words: String, steps: List<String>): List<String> {
        val h = heard(r, words)
        if (h.limits < r.limitsAt) return emptyList()
        if (h.limited.isEmpty()) { val tp = SafetyGate.topicSteps(words); return if (tp.isEmpty()) steps else steps.filter { it in tp } }
        val hot = SafetyGate.siblings(h.limited); return steps.filter { it in hot }
    }
}

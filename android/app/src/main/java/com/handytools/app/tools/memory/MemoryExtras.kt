package com.handytools.app.tools.memory

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.handytools.app.tools.ai.OnDeviceAI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** One line that answers the question, taken from the photos found. */
object MemoryAnswer {
    /** What was found, and the photo it's from. */
    data class Found(val line: String, val from: MemEntry)

    private val money = Regex("[$£€₹]\\s?\\d[\\d,]*(?:\\.\\d{2})?|\\b\\d[\\d,]*\\.\\d{2}\\b")
    private val date = Regex("\\b\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}\\b|\\b\\d{4}-\\d{2}-\\d{2}\\b|\\b(?:\\d{1,2}\\s+)?(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\\.?\\s+\\d{1,4}(?:,?\\s+\\d{4})?", RegexOption.IGNORE_CASE)
    private val phone = Regex("\\+?\\(?\\d{3}\\)?[ .-]\\d{3}[ .-]\\d{4}")

    /**
     * Found by rules, on every phone: a "how much", "when", "phone number" or "password" question gets that very thing
     * from the best-matching photo. Null when the words in the photos don't hold it; nothing is guessed. Pure.
     */
    fun byRules(question: String, hits: List<MemHit>): Found? {
        val q = question.lowercase()
        fun has(vararg w: String) = w.any { it in q }
        for (h in hits.take(4)) {
            val lines = h.entry.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val hit: String? = when {
                has("how much", "price", "cost", "total", "paid", "owe") -> (lines.firstOrNull { it.contains(Regex("\\b(grand )?total\\b", RegexOption.IGNORE_CASE)) && !it.contains("sub", true) && money.containsMatchIn(it) }
                    ?: lines.lastOrNull { money.containsMatchIn(it) })?.let { l -> money.findAll(l).last().value }
                has("when", "what date", "what day", "expire", "expiry") -> (lines.firstOrNull { l -> date.containsMatchIn(l) && MemoryEngine.tokens(question).any { it in l.lowercase() } } ?: lines.firstOrNull { date.containsMatchIn(it) })?.let { date.find(it)!!.value }
                has("phone", "number to call", "call") -> lines.firstNotNullOfOrNull { phone.find(it)?.value }
                has("password", "wifi", "wi-fi", "code") -> lines.firstOrNull { it.contains(Regex("pass(word|code)?|key|pin", RegexOption.IGNORE_CASE)) && it.contains(":") }?.substringAfter(":")?.trim()?.ifEmpty { null }
                else -> null
            }
            if (hit != null) return Found(hit, h.entry)
        }
        return null
    }

    /** The phone's own AI where it has one, otherwise the rules. */
    suspend fun answer(question: String, hits: List<MemHit>): Found? {
        byRules(question, hits)?.let { return it }
        val top = hits.filter { it.entry.text.isNotBlank() }.take(3)
        if (top.isEmpty() || question.trim().split(" ").size < 3) return null
        val notes = top.mapIndexed { i, h -> "Photo ${i + 1}: ${h.entry.text.take(700)}" }.joinToString("\n\n")
        val said = OnDeviceAI.ask("Answer the question in one short line using only the words found in these photos. If they don't hold the answer, reply NONE.", "Question: $question\n\n$notes")?.trim()
        return said?.takeIf { it.isNotEmpty() && !it.contains("NONE") && it.length < 160 }?.let { Found(it, top[0].entry) }
    }

    fun day(e: MemEntry): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.date * 1000))
}

/** Reads new photos by itself while the phone charges and isn't being used, so a search is ready when it's wanted. */
object MemoryNight {
    private const val JOB = 7303
    fun schedule(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB) != null) return
        runCatching {
            js.schedule(JobInfo.Builder(JOB, ComponentName(ctx, MemoryNightJob::class.java)).setRequiresCharging(true).setRequiresDeviceIdle(true)
                .setPersisted(true).setPeriodic(12 * 3600_000L).build())
        }
    }
}

class MemoryNightJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var work: Job? = null
    @Volatile private var stop = false
    override fun onStartJob(params: JobParameters): Boolean {
        stop = false
        work = scope.launch {
            runCatching { MemoryEngine.index(applicationContext, limit = Int.MAX_VALUE, shouldPause = { stop || ThermalGuard.busy(applicationContext) }) { } }
            jobFinished(params, false)
        }
        return true
    }
    /** The phone is wanted again: stop after the photo in hand. What's been read is kept. */
    override fun onStopJob(params: JobParameters): Boolean { stop = true; return false }
}

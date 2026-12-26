package com.handytools.app.tools.meds

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.handytools.app.I18n
import java.io.ByteArrayOutputStream
import java.util.Calendar
import kotlin.math.abs

/**
 * What was taken, day by day, to look back on and to show a doctor or pharmacist (the iPhone's MedReport, 24 Dec: only this week
 * could be seen). Only what the person marked, in plain words; nothing is judged or advised. Pure apart from the PDF.
 */
object MedReport {
    sealed class State { data class Taken(val at: Long) : State(); object Skipped : State(); /** due and not marked */ object Open : State(); object Ahead : State() }
    data class Dose(val med: Med, val at: Long, val state: State)

    private fun near(a: Long, b: Long) = abs(a - b) < 60_000

    /** Everything of one day: what was due, and what was taken as needed or at a time that isn't in the plan any more. */
    fun day(day: Long, meds: List<Med>, log: List<DoseLog>, now: Long = System.currentTimeMillis()): List<Dose> {
        val out = ArrayList<Dose>()
        val d0 = MedLogic.startOfDay(day); val d1 = MedLogic.startOfDay(d0 + MedLogic.DAY + 3_600_000)
        for (m in meds) {
            val mine = log.filter { it.medId == m.id }
            val due = MedLogic.doses(m, day)
            for (at in due) {
                val l = mine.firstOrNull { near(it.scheduled, at) }
                when {
                    l?.taken != null -> out += Dose(m, at, State.Taken(l.taken))
                    l?.skipped == true -> out += Dose(m, at, State.Skipped)
                    at > now -> out += Dose(m, at, State.Ahead)
                    MedLogic.counts(m, at) -> out += Dose(m, at, State.Open)
                }
            }
            for (l in mine) if (l.scheduled in d0 until d1 && due.none { near(it, l.scheduled) }) {
                if (l.taken != null) out += Dose(m, l.scheduled, State.Taken(l.taken)) else if (l.skipped) out += Dose(m, l.scheduled, State.Skipped)
            }
        }
        return out.sortedWith(compareBy<Dose> { it.at }.thenBy { it.med.name })
    }

    data class Line(val taken: Int = 0, val due: Int = 0, val skipped: Int = 0)
    /** The last [days] days of one medicine. [Line.due] counts what was planned and has passed, without what was skipped on purpose. */
    fun sum(m: Med, log: List<DoseLog>, days: Int, now: Long = System.currentTimeMillis()): Line {
        var t = 0; var d = 0; var s = 0
        for (back in 0 until days) {
            val day = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -back) }.timeInMillis
            for (x in day(day, listOf(m), log, now)) when (x.state) { is State.Taken -> { t++; d++ }; State.Open -> d++; State.Skipped -> s++; State.Ahead -> {} }
        }
        return Line(t, d, s)
    }

    /** The oldest day there is anything to show for. */
    fun first(meds: List<Med>, log: List<DoseLog>): Long? = (log.map { it.scheduled } + meds.map { it.start }).minOrNull()

    /** "2h 10m", for "last taken … ago". */
    fun since(at: Long, now: Long = System.currentTimeMillis()): String {
        val mins = maxOf(1L, (now - at) / 60_000)
        return if (mins >= 24 * 60) "${mins / 1440}d" + (mins % 1440 / 60).let { if (it > 0) " ${it}h" else "" }
        else if (mins >= 60) "${mins / 60}h" + (mins % 60).let { if (it > 0) " ${it}m" else "" } else "${mins}m"
    }

    /** What the person's own limits say about one more now. Null: nothing stands in the way. */
    fun early(m: Med, taken: List<Long>, now: Long = System.currentTimeMillis(), clock: (Long) -> String = { t -> java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(t)) }): String? {
        val g = m.gapHours; val last = taken.lastOrNull { it <= now }
        if (g != null && last != null) {
            val next = last + g * 3_600_000L
            if (next > now) return I18n.fmt("You set at least %1\$d hours between two. That's at %2\$@.", g, clock(next))
        }
        val most = m.maxADay
        if (most != null) {
            val day = taken.count { it <= now && it > now - MedLogic.DAY }
            if (day >= most) return I18n.fmt("You set at most %1\$d in a day, and %2\$d were taken in the last 24 hours.", most, day)
        }
        return null
    }

    private fun time(t: Long) = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(t))
    private fun dayName(t: Long) = java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEEdMMMM"), java.util.Locale.getDefault()).format(java.util.Date(t))
    private fun date(t: Long) = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(t))

    /** How one dose reads in the history and on the paper. */
    fun said(x: Dose): String = when (val s = x.state) {
        is State.Taken -> time(x.at) + " · " + if (abs(s.at - x.at) < 300_000) I18n.t("taken") else I18n.f("taken at %@", time(s.at))
        State.Skipped -> time(x.at) + " · " + I18n.t("skipped")
        State.Open -> time(x.at) + " · " + I18n.t("not marked")
        State.Ahead -> time(x.at)
    }

    /** The paper for the doctor: every medicine with how often it was taken, then each day. Letter size. */
    fun pdf(meds: List<Med>, log: List<DoseLog>, days: Int, name: String = "", now: Long = System.currentTimeMillis()): ByteArray {
        val w = 612; val h = 792; val m = 46f
        val doc = PdfDocument()
        val ink = Color.rgb(20, 20, 20); val grey = Color.rgb(107, 107, 107); val red = Color.rgb(184, 38, 26)
        fun paint(size: Float, bold: Boolean = false, col: Int = ink) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = col; isFakeBoldText = bold }
        var page: PdfDocument.Page? = null; var y = 0f; var sheet = 0
        fun next() {
            page?.let { doc.finishPage(it) }
            sheet++; page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, sheet).create()); y = m
            page!!.canvas.drawText(I18n.t("Marked by hand in Tenzy. Not medical advice.") + "  ·  $sheet", m, h - m + 20, paint(8.5f, col = grey))
        }
        fun room(need: Float) { if (y + need > h - m - 6) next() }
        fun write(s: String, x: Float, width: Float, p: TextPaint): Float {
            val l = StaticLayout.Builder.obtain(s, 0, s.length, p, width.toInt().coerceAtLeast(10)).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            val c = page!!.canvas; c.save(); c.translate(x, y); l.draw(c); c.restore(); return l.height.toFloat()
        }
        val wide = w - 2 * m
        val from = MedLogic.startOfDay(now - (days - 1) * MedLogic.DAY)
        val start = maxOf(from, first(meds, log)?.let { MedLogic.startOfDay(it) } ?: from)
        next()
        y += write(I18n.t("Medicine record"), m, wide, paint(24f, true)) + 4
        if (name.isNotEmpty()) y += write(name, m, wide, paint(13f, true)) + 2
        y += write("${date(start)} – ${date(now)}", m, wide, paint(11f, col = grey)) + 14
        for (x in meds) {
            val s = sum(x, log, days, now)
            room(46f)
            val count = if (x.pattern == Pattern.AS_NEEDED) I18n.fmt("%d taken", s.taken)
                else I18n.fmt("%1\$d of %2\$d taken", s.taken, s.due) + (if (s.skipped > 0) ", " + I18n.fmt("%d skipped", s.skipped) else "")
            val a = write(listOf(x.name, x.dose).filter { it.isNotEmpty() }.joinToString(", "), m, wide - 170, paint(12.5f, true))
            write(count, w - m - 160, 160f, paint(12f))
            y += a + 1
            y += write(MedLogic.summary(x), m, wide - 170, paint(10f, col = grey)) + 7
            page!!.canvas.drawRect(m, y - 3, m + wide, y - 2.4f, Paint().apply { color = Color.rgb(217, 217, 217) }); y += 4
        }
        y += 8; room(40f); y += write(I18n.t("Day by day"), m, wide, paint(15f, true)) + 6
        var d = MedLogic.startOfDay(now)
        while (d >= start) {
            val all = day(d, meds, log, now).filter { it.state != State.Ahead }
            if (all.isNotEmpty()) {
                room(34f); y += write(dayName(d), m, wide, paint(10.5f, true)) + 2
                for (x in all) {
                    room(15f)
                    val (said, col) = when (val st = x.state) {
                        is State.Taken -> (if (abs(st.at - x.at) < 300_000) I18n.t("taken") else I18n.f("taken at %@", time(st.at))) to ink
                        State.Skipped -> I18n.t("skipped") to grey
                        else -> I18n.t("not marked") to red
                    }
                    write(time(x.at), m + 8, 70f, paint(10f, col = grey)); write(said, w - m - 160, 160f, paint(10f, col = col))
                    y += write(x.med.name, m + 80, wide - 250, paint(10f)) + 2
                }
                y += 5
            }
            d = MedLogic.startOfDay(d - 12 * 3_600_000L)
        }
        page?.let { doc.finishPage(it) }
        return ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
    }
}

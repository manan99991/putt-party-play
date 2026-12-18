package com.handytools.app.tools.untangle

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.handytools.app.I18n
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The plan as a clean picture to send or save (the iPhone's UntanglePlanCard): the date, start → finish, the
 * timeline (up to 14 steps), the encouraging line and a small footer. Drawn on the phone at 3× a 390-wide card.
 */
object UntangleCard {
    private const val S = 3f
    private const val W = 390

    fun image(p: DayPlan.Plan): Bitmap {
        val shown = p.steps.filter { it.status != DayPlan.Status.SKIPPED }
        val list = shown.take(14)
        val inner = (W - 44) * S
        val tf = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

        fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size * S; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        fun layout(text: String, p: TextPaint, width: Float) = StaticLayout.Builder.obtain(text, 0, text.length, p, width.toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.1f).build()

        val timeW = 70 * S; val dotW = 24 * S
        val textW = inner - timeW - dotW - 12 * S
        val titleP = paint(15f, 0xFF16161D.toInt(), true); val restP = paint(15f, 0xFF16161D.toInt())
        val metaP = paint(12f, 0xFF6B6B78.toInt()); val itemP = paint(12f, 0xFF3A3A46.toInt())
        data class Row(val s: DayPlan.Step, val title: StaticLayout, val meta: StaticLayout, val items: StaticLayout?) {
            val h get() = title.height + meta.height + (items?.height ?: 0) + 3 * S * 2 + 12 * S
        }
        val rows = list.map { s ->
            val meta = DayPlan.cardDuration(s.totalMinutes) + if (s.tripMinutes > 0) " · ${I18n.t("incl.")} ${DayPlan.cardDuration(s.tripMinutes)} ${I18n.t("travel")}" else ""
            Row(s, layout(s.kind.icon + "  " + I18n.t(s.title), if (s.isRest) restP else titleP, textW), layout(meta, metaP, textW),
                if (s.items.isEmpty()) null else layout(s.items.take(8).joinToString(" · "), itemP, textW))
        }
        val encP = paint(15f, 0xFF3A3A46.toInt())
        val enc = layout(I18n.t(p.encouragement), encP, inner - 28 * S)
        val headH = 118 * S
        val moreH = if (shown.size > 14) 22 * S else 0f
        val h = 22 * S + headH + 14 * S + rows.sumOf { it.h.toDouble() }.toFloat() + moreH + 14 * S + enc.height + 28 * S + 14 * S + 20 * S + 22 * S

        val bmp = Bitmap.createBitmap((W * S).toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFFFFFFF.toInt())
        val x0 = 22 * S; var y = 22 * S

        // Header
        val head = RectF(x0, y, x0 + inner, y + headH)
        val g = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(head.left, head.top, head.right, head.bottom, 0xFF5B4BDB.toInt(), 0xFF8E6BF0.toInt(), Shader.TileMode.CLAMP) }
        c.drawRoundRect(head, 20 * S, 20 * S, g)
        val dayP = paint(12f, 0xCCFFFFFF.toInt(), true).apply { letterSpacing = 0.1f }
        c.drawText(DateTimeFormatter.ofPattern("EEEE d MMMM").format(p.startAt).uppercase(), x0 + 18 * S, y + 32 * S, dayP)
        c.drawText(I18n.t("My plan"), x0 + 18 * S, y + 70 * S, paint(30f, 0xFFFFFFFF.toInt(), true))
        c.drawText("${tf.format(p.startAt)} → ${tf.format(p.finishAt)} · ${DayPlan.cardDuration(p.totalMinutes)}", x0 + 18 * S, y + 98 * S, paint(15f, 0xE6FFFFFF.toInt(), true))
        y += headH + 14 * S

        // Timeline
        val timeP = paint(13f, 0xFF6B6B78.toInt(), true).apply { textAlign = Paint.Align.RIGHT }
        val line = Paint().apply { color = 0xFFE2E0EE.toInt(); strokeWidth = 2 * S }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        rows.forEachIndexed { i, r ->
            c.drawText(tf.format(r.s.start), x0 + timeW, y + 15 * S, timeP)
            val cx = x0 + timeW + 12 * S + 6 * S
            if (i < rows.size - 1) c.drawLine(cx, y + 15 * S, cx, y + r.h, line)
            dot.color = when { r.s.isRest -> 0xFF9AD3B0.toInt(); r.s.status == DayPlan.Status.DONE -> 0xFF2E7D32.toInt(); else -> 0xFF5B4BDB.toInt() }
            c.drawCircle(cx, y + 9 * S, 6 * S, dot)
            val tx = x0 + timeW + dotW + 12 * S
            c.save(); c.translate(tx, y); r.title.draw(c); c.restore()
            var yy = y + r.title.height + 3 * S
            c.save(); c.translate(tx, yy); r.meta.draw(c); c.restore()
            yy += r.meta.height + 3 * S
            r.items?.let { c.save(); c.translate(tx, yy); it.draw(c); c.restore() }
            y += r.h
        }
        if (shown.size > 14) { c.drawText("+ ${shown.size - 14} ${I18n.t("more steps")}", x0 + 82 * S, y + 14 * S, metaP); y += moreH }
        y += 14 * S

        // The encouraging line
        val box = RectF(x0, y, x0 + inner, y + enc.height + 28 * S)
        c.drawRoundRect(box, 14 * S, 14 * S, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF3F1FB.toInt() })
        c.save(); c.translate(x0 + 14 * S, y + 14 * S); enc.draw(c); c.restore()
        y = box.bottom + 14 * S + 14 * S
        val foot = paint(11f, 0xFF9A98A8.toInt(), true).apply { textAlign = Paint.Align.RIGHT }
        c.drawText(I18n.t("Planned with Tenzy · Plan My Day"), x0 + inner, y, foot)
        return bmp
    }
}

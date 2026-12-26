package com.handytools.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.OwnReminders

/**
 * Tenzy on the phone's Home screen (the iPhone's widgets): what's next, four quick jobs, and the person's own tools.
 * They read what's on the phone; nothing is fetched. Drawn again every half hour and each time Tenzy is left.
 */
object Widgets {
    data class Next(val title: String, val line: String)

    /** The reminder that comes first, or null when nothing is waiting. Pure. */
    fun next(all: List<OwnReminders.Reminder>, now: Long, uses24h: Boolean): Next? =
        all.mapNotNull { r -> r.next(now)?.let { it to r } }.minByOrNull { it.first }?.let { (_, r) -> Next(r.text, r.label(uses24h)) }

    fun refresh(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx) ?: return
        for (c in listOf(NextUpWidget::class.java, QuickToolsWidget::class.java, MyToolsWidget::class.java)) {
            val ids = m.getAppWidgetIds(ComponentName(ctx, c)); if (ids.isEmpty()) continue
            val v = when (c) { NextUpWidget::class.java -> nextView(ctx); QuickToolsWidget::class.java -> quickView(ctx); else -> mineView(ctx) }
            ids.forEach { m.updateAppWidget(it, v) }
        }
    }

    private fun open(ctx: Context, route: String, tool: String? = null): PendingIntent = PendingIntent.getActivity(ctx, ("widget-$route-$tool").hashCode(),
        Intent(ctx, MainActivity::class.java).setAction("widget-$route-$tool").putExtra("route", route).also { i -> tool?.let { i.putExtra("tool", it) } }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun nextView(ctx: Context): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_next).apply {
        val n = runCatching { next(OwnReminders.load(ctx), System.currentTimeMillis(), DateFormat.is24HourFormat(ctx)) }.getOrNull()
        setTextViewText(R.id.widget_head, I18n.t("Next up"))
        setTextViewText(R.id.widget_title, n?.title ?: I18n.t("Nothing waiting"))
        setTextViewText(R.id.widget_line, n?.line ?: I18n.t("Tap to set a reminder"))
        setOnClickPendingIntent(R.id.widget_root, open(ctx, "mystuff"))
    }

    private class Cell(val name: String, val art: Int, val intent: PendingIntent)
    private fun row(ctx: Context, cells: List<Cell>): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_tools).apply {
        val boxes = listOf(R.id.widget_cell1, R.id.widget_cell2, R.id.widget_cell3, R.id.widget_cell4)
        val arts = listOf(R.id.widget_art1, R.id.widget_art2, R.id.widget_art3, R.id.widget_art4)
        val names = listOf(R.id.widget_name1, R.id.widget_name2, R.id.widget_name3, R.id.widget_name4)
        for (i in 0..3) {
            val c = cells.getOrNull(i)
            setViewVisibility(boxes[i], if (c == null) View.GONE else View.VISIBLE)
            if (c != null) { setImageViewResource(arts[i], c.art); setTextViewText(names[i], c.name); setOnClickPendingIntent(boxes[i], c.intent) }
        }
    }

    fun quickView(ctx: Context): RemoteViews = row(ctx, IconShortcuts.routes.map { (route, art) -> Cell(IconShortcuts.name(route), art, open(ctx, route)) })

    fun mineView(ctx: Context): RemoteViews {
        val mine = runCatching { ChainStore.load(ctx) }.getOrDefault(emptyList()).take(4)
        return row(ctx, if (mine.isEmpty()) listOf(Cell(I18n.t("Build your own"), R.drawable.art_ui_build, open(ctx, "builder")))
            else mine.map { Cell(it.name, R.drawable.art_ui_build, open(ctx, "builder", it.id)) })
    }
}

class NextUpWidget : AppWidgetProvider() { override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) { runCatching { Widgets.refresh(ctx) } } }
class QuickToolsWidget : AppWidgetProvider() { override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) { runCatching { Widgets.refresh(ctx) } } }
class MyToolsWidget : AppWidgetProvider() { override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) { runCatching { Widgets.refresh(ctx) } } }

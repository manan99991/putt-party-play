package com.handytools.app

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.handytools.app.ui.HomeShelves

/** The jobs offered when Tenzy's icon is held down, each opening its own page. Named as on their tiles, in the app's language. */
object IconShortcuts {
    val routes = listOf("docs" to R.drawable.art_scan, "safety" to R.drawable.art_shield, "parked" to R.drawable.art_gpsdash, "builder" to R.drawable.art_ui_build)

    fun name(route: String): String = I18n.t(if (route == "builder") "Build your own" else HomeShelves.jobName(route) ?: route)

    fun set(ctx: Context) {
        val list = routes.mapIndexed { i, (route, art) ->
            ShortcutInfoCompat.Builder(ctx, "quick-$route").setShortLabel(name(route)).setLongLabel(name(route)).setRank(i)
                .setIcon(IconCompat.createWithResource(ctx, art))
                .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra("route", route)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)).build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(ctx, list)
    }
}

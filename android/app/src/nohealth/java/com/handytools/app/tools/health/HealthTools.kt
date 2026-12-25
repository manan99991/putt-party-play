package com.handytools.app.tools.health

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraphBuilder
import com.handytools.app.ui.ForYouAndroid
import com.handytools.app.ui.HTool
import com.handytools.app.ui.HomeShelves

/**
 * A build with no health tool of any kind (-PhealthTools=false), kept in case Google objects to them. The real ones live in
 * src/health. android/qa/health_check.py proves that none of them is in it.
 */
object HealthTools {
    const val ON = false
    /** Pages earlier versions had: an old alert, icon or saved route for one opens Home. */
    val gone: Set<String> = setOf("medreminder", "daydiary", "daydiary-month", "rest")

    val tools: List<HTool> = emptyList()
    val moreTools: List<HTool> = emptyList()
    fun worded(t: HTool): HTool = t
    fun worded(s: HomeShelves.Suggest): HomeShelves.Suggest = s
    const val summaryFrom = "It's built from what's already in Tenzy — Invoices, your contacts' birthdays, your parked car and free space. Add things there and they show up here."
    val summaryLink: Pair<String, String>? = null
    const val amplifierNote = "Start low and keep the volume comfortable: loud sound can harm your ears."
    const val dailyLife = "Everyday life"
    const val welcome = "Sign a PDF, shrink a video, find your car, find your phone. Nothing is uploaded."
    const val dayArt = "brief"
    @Suppress("UNUSED_PARAMETER") fun tint(route: String): Color? = null

    val jobNames: Map<String, String> = emptyMap()
    val tryNext: List<HomeShelves.Suggest> = emptyList()
    fun shelves(all: List<HomeShelves.Shelf>): List<HomeShelves.Shelf> = all
    @Suppress("UNUSED_PARAMETER") fun themedIcon(route: String, themeKey: String): Int? = null
    val art: Map<String, String> = emptyMap()
    @Suppress("UNUSED_PARAMETER") fun icon(route: String): ImageVector? = null
    @Suppress("UNUSED_PARAMETER") fun NavGraphBuilder.routes(back: () -> Unit) {}
    @Suppress("UNUSED_PARAMETER") fun boot(ctx: Context) {}

    @Suppress("UNUSED_PARAMETER") fun rearm(ctx: Context) {}
    @Suppress("UNUSED_PARAMETER") fun book(ctx: Context, gone: Boolean = false) {}

    data class Running(val title: String, val line: String, val route: String)
    @Suppress("UNUSED_PARAMETER") fun running(ctx: Context): Running? = null
    @Suppress("UNUSED_PARAMETER") fun kept(ctx: Context): List<Pair<String, String>> = emptyList()
    @Suppress("UNUSED_PARAMETER") fun summaryLines(ctx: Context, day: Long, is24: Boolean): List<String> = emptyList()

    val priceTabs: List<String> = emptyList()
    @Composable fun PriceTab() {}

    val cardLooks: Map<String, Pair<Color, ImageVector>> = emptyMap()
    @Suppress("UNUSED_PARAMETER") fun homeCard(ctx: Context): ForYouAndroid.Card? = null
    @Suppress("UNUSED_PARAMETER") @Composable
    fun HomeCard(tick: Int, modifier: Modifier, changed: () -> Unit, onOpen: (String) -> Unit) {}

    const val privacyKept = "Reminders and your settings"
    const val privacyMic = "Microphone: recording, dictation, the tuner, Sound Boost, the sound meter, and Find My Phone's whistle while it's on."
    val privacyNote: Pair<String, String>? = null
}

package com.handytools.app.tools.health

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.handytools.app.I18n
import com.handytools.app.R
import com.handytools.app.tools.TimeOfDay
import com.handytools.app.tools.meds.MedAlarms
import com.handytools.app.tools.meds.MedLogic
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.ui.ForYouAndroid
import com.handytools.app.ui.HTool
import com.handytools.app.ui.HomeShelves
import com.handytools.app.ui.TodayCard
import java.util.Calendar

/**
 * Medicine Reminders, Mood Diary and Sleep Sounds, joined to the rest of the app in one place. This folder is in the app
 * while healthTools is true (android/gradle.properties); with false, the empty twin in src/nohealth stands in for it.
 */
object HealthTools {
    const val ON = true
    /** Routes a build without these tools must send Home. */
    val gone: Set<String> = emptySet()

    val tools: List<HTool> = listOf(
    HTool("medreminder", "Medicine Reminders", "Dose alerts with a Taken button and refills", 0, 0,
        listOf("medicine","medication","pill","pills","tablet","dose","doses","reminder","remind","vitamin","refill","pharmacy","caregiver","parent","health","schedule"),
        about = "Add a medicine and when you take it — Tenzy reminds you, and you tap Taken right from the alert. Counts pills for a refill alert and can nudge someone who helps. Stays on this phone.",
        tint = Color(0xFF22C55E), vicon = Icons.Outlined.Medication),
    HTool("daydiary", "Mood Diary", "Good day or bad? One tap, plus a voice note", 0, 0,
        listOf("my day","diary","journal","mood","how was my day","log my day","daily log","good day","bad day","feelings","gratitude","evening","reflect","private diary"),
        about = "How did today go? One tap saves it — then say why if you like. Private and locked.",
        tint = Color(0xFF22C55E), vicon = Icons.Outlined.Mood),
    )
    val moreTools: List<HTool> = listOf(
    HTool("rest", "Rest", "Sleep sounds & timer", R.drawable.ic_rest, R.drawable.card_rest,
        listOf("sleep","rest","white noise","pink noise","brown noise","noise","rain","ocean","waves","fan","sound","focus","relax","calm","timer","night","baby","tinnitus"),
        about = "Soft, steady sleep and focus sound — noise (white, pink, brown) plus rain, ocean and a fan, generated on your phone so it never loops, with a sleep timer that stops it for you."),
    )

    /** Other tools that mention these: how they're described while these are here. */
    fun worded(t: HTool): HTool = when (t.route) {
        "brief" -> t.copy(blurb = "One note each morning: doses, birthdays, what's due", keywords = t.keywords + "doses",
            about = "One short note each morning with what matters today — your medicines, late invoices, birthdays, your parked car and a tidy-up nudge. Set it once and it just comes.")
        "more" -> t.copy(keywords = t.keywords + "rest")
        "hearing" -> t.copy(keywords = t.keywords + listOf("hearing", "ear", "hard of hearing", "assist"))
        "audiolab" -> t.copy(keywords = t.keywords + "hearing test")
        else -> t
    }
    fun worded(s: HomeShelves.Suggest) = if (s.route == "brief") s.copy(why = "Your day in one note: doses, bills, birthdays") else s
    const val summaryFrom = "It's built from what's already in Tenzy — Medicine Reminders, Invoices, your contacts' birthdays, your parked car and free space. Add things there and they show up here."
    val summaryLink: Pair<String, String>? = "Medicines" to "medreminder"
    const val amplifierNote = "A casual sound amplifier, not a hearing aid or medical device. Keep the volume comfortable to protect your ears, and see a hearing professional if you have trouble hearing."
    const val dailyLife = "Daily life and health"
    const val welcome = "Sign a PDF, shrink a video, find your car, remember your pills. Nothing is uploaded."
    const val dayArt = "medreminder"
    fun tint(route: String): Color? = if (route == "rest") Color(0xFF5B21B6) else null

    val jobNames: Map<String, String> = mapOf("medreminder" to "Medicine reminders", "daydiary" to "Mood diary", "rest" to "Sleep sounds")
    val tryNext: List<HomeShelves.Suggest> = listOf(HomeShelves.Suggest("rest", "Sleep sounds", "Rain, waves or a fan", "rest"))

    /** Each tool in its place on Home's shelves. */
    fun shelves(all: List<HomeShelves.Shelf>): List<HomeShelves.Shelf> = all.map { s ->
        fun with(after: String, route: String, line: String) = s.copy(line = line, tools = s.tools.flatMap { if (it == after) listOf(it, route) else listOf(it) })
        when (s.id) {
            "audio" -> with("voice", "rest", "Edit recordings, ringtones, voices, sounds to sleep to")
            "words" -> with("planner", "daydiary", "Translate, read aloud, check, plan and keep a diary")
            "day" -> with("billsplit", "medreminder", "Medicines, your morning, bills, receipts, prices and your car")
            else -> s
        }
    }
    fun themedIcon(route: String, themeKey: String): Int? = if (route != "rest") null else when (themeKey) {
        "daylight" -> R.drawable.ic_rest_daylight; "midnight" -> R.drawable.ic_rest_midnight; "mono" -> R.drawable.ic_rest_mono
        "neopop" -> R.drawable.ic_rest_neopop; "warmpaper" -> R.drawable.ic_rest_warmpaper; else -> null
    }
    val art: Map<String, String> = mapOf("rest" to "rest", "medreminder" to "medreminder", "daydiary" to "daydiary")
    fun icon(route: String): ImageVector? = when (route) { "rest" -> Icons.Outlined.Bedtime; "medreminder" -> Icons.Outlined.Medication; "daydiary" -> Icons.Outlined.Mood; else -> null }

    fun NavGraphBuilder.routes(back: () -> Unit) {
        composable("rest") { com.handytools.app.tools.power.RestToolScreen() }
        composable("medreminder") { com.handytools.app.tools.meds.MedRemindersScreen() }
        composable("daydiary") { com.handytools.app.tools.diary.DayDiaryScreen() }
        composable("daydiary-month") { com.handytools.app.tools.diary.MonthlyReviewScreen(back) }
    }

    /** After a restart. (The diary and the bedtime nudge have receivers of their own.) */
    fun boot(ctx: Context) = MedAlarms.sync(ctx, gone = true)

    /** Every alarm of theirs that's switched on, set again: after an update, and for anyone who had a build without them (which cancelled them). */
    fun rearm(ctx: Context) = book(ctx, gone = true)

    /** At every launch: what was lost (a force stop, a phone that cleared them, the alarm list full) is booked again. The diary and the
     *  bedtime nudge first (Booking.FIRST), each on its own so one refusal never stops the next, then the medicines in their share; and
     *  if the phone refused one of the first because the list was full, it's tried again once the medicines are within their share. */
    fun book(ctx: Context, gone: Boolean = false) {
        val first = listOf({ com.handytools.app.tools.diary.DiaryStore.arm(ctx) }, { com.handytools.app.tools.diary.DiaryStore.armMonth(ctx) }, { com.handytools.app.tools.power.Bedtime.arm(ctx) })
        val refused = first.filter { runCatching { it() }.isFailure }
        runCatching { MedAlarms.sync(ctx, gone = gone) }
        refused.forEach { runCatching { it() } }
    }

    data class Running(val title: String, val line: String, val route: String)
    fun running(ctx: Context): Running? = runCatching { MedStore.load(ctx).first }.getOrDefault(emptyList()).takeIf { it.isNotEmpty() }
        ?.let { m -> Running("Medicine reminders", m.joinToString(", ") { it.name }.take(80), "medreminder") }

    /** Their medicines by name, with the dose and note, for Ask your stuff. */
    fun kept(ctx: Context): List<Pair<String, String>> = MedStore.load(ctx).first.map { it.name to listOf(it.dose, it.note).filter { s -> s.isNotBlank() }.joinToString(" \u00B7 ") }

    fun summaryLines(ctx: Context, day: Long, is24: Boolean): List<String> =
        dosesLine(MedLogic.today(MedStore.load(ctx).first, day).map { it.first.name to it.second }, is24)
    fun dosesLine(doses: List<Pair<String, Long>>, is24: Boolean = false): List<String> {
        if (doses.isEmpty()) return emptyList()
        val times = doses.sortedBy { it.second }.map { (n, at) -> "$n ${clock(at, is24)}" }
        return listOf("💊 " + (if (doses.size == 1) "Medicine: " else "${doses.size} doses: ") + times.take(4).joinToString(", ") + if (times.size > 4) "…" else "")
    }
    private fun clock(at: Long, is24: Boolean) = Calendar.getInstance().apply { timeInMillis = at }.let { TimeOfDay(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)).label(is24) }

    val priceTabs: List<String> = listOf("Decode label")
    @Composable fun PriceTab() = com.handytools.app.tools.power.LabelPanel()

    // ---- Home ----

    val cardLooks: Map<String, Pair<Color, ImageVector>> = mapOf("dose" to (Color(0xFF22C55E) to Icons.Outlined.Medication))

    private fun doses(ctx: Context): List<Triple<String, Long, Boolean>> {
        val (meds, log) = MedStore.load(ctx)
        return MedLogic.today(meds, System.currentTimeMillis()).map { (m, at) -> Triple(m.name, at, MedStore.isTaken(log, m, at)) }
    }
    /** A dose due within the hour, or missed in the last 3 hours and not marked taken, comes first (as on iPhone). */
    fun homeCard(ctx: Context): ForYouAndroid.Card? = card(doses(ctx), System.currentTimeMillis())
    fun card(doses: List<Triple<String, Long, Boolean>>, now: Long): ForYouAndroid.Card? =
        doses.filter { (_, at, taken) -> !taken && at <= now + 3_600_000 && at >= now - 3 * 3_600_000 }.minByOrNull { it.second }?.let { (name, at, _) ->
            val t = clock(at, false)
            if (at < now) ForYouAndroid.Card("dose-$name-$at", com.handytools.app.I18n.f("%@: did you take it?", name), com.handytools.app.I18n.f("It was due at %@ and isn't marked taken", t), "Open", "medreminder", "dose")
            else ForYouAndroid.Card("dose-$name-$at", "$name at $t", "Your next dose is coming up", "Open", "medreminder", "dose")
        }

    @Composable
    fun HomeCard(tick: Int, modifier: Modifier, changed: () -> Unit, onOpen: (String) -> Unit) {
        val ctx = LocalContext.current
        val nextDose = remember(tick) { runCatching { doses(ctx) }.getOrDefault(emptyList()).firstOrNull { !it.third } }
        TodayCard(
            art = "fy_dose", tint = Color(0xFFF97316), modifier = modifier.testTag("today-dose"),
            title = nextDose?.first ?: I18n.t("Medicines"),
            line = nextDose?.let { java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(it.second)) + " · " + I18n.t("Taken?") } ?: I18n.t("Never miss a dose"),
            button = if (nextDose != null) "✓" else I18n.t("Add"), route = "medreminder",
        ) {
            if (nextDose != null) {
                MedStore.load(ctx).first.firstOrNull { it.name == nextDose.first }?.let { MedStore.setTaken(ctx, it.id, nextDose.second, true) }
                changed()
            } else onOpen("medreminder")
        }
    }

    // ---- Privacy page ----
    const val privacyKept = "Medicines, mood notes, reminders and your settings"
    const val privacyMic = "Microphone: recording, dictation, the tuner, Sound Boost, the sound meter, the Sleep Sounds night recorder, and Find My Phone's whistle while it's on."
    val privacyNote: Pair<String, String>? = "Not medical advice" to
        "Tenzy is not a medical device and does not diagnose, treat, cure or prevent any medical condition. Ask your doctor or pharmacist."
}

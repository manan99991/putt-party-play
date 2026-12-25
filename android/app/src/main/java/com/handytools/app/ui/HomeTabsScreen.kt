package com.handytools.app.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubble
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.runtime.collectAsState
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.VideoSettings
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SentimentVerySatisfied
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material.icons.outlined.Reorder
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PriceCheck
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.PhonelinkRing
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.MusicVideo
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LocalParking
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Gif
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FaceRetouchingOff
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CarCrash
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.tools.builder.OwnReminders
import com.handytools.app.tools.health.HealthTools
import com.handytools.app.tools.health.NotYet
import com.handytools.app.tools.health.NotYetCard
import com.handytools.app.tools.builder.ReminderSetCard
import com.handytools.app.tools.builder.ReminderWords
import androidx.compose.ui.text.input.ImeAction
import java.util.Calendar

/**
 * "For you now" on Android (UX audit decision 2): a card when the day needs Tenzy, built only from what the person
 * already set up. Android starts with the parked car (shown for two days); more kinds follow the iPhone's list.
 * Pure choosing, so it's unit-tested.
 */
object ForYouAndroid {
    data class Card(val id: String, val title: String, val why: String, val button: String, val route: String, val kind: String)

    fun cards(parkedAt: Long?, now: Long, hidden: Map<String, Long>,
              invoices: List<com.handytools.app.tools.invoice.InvoiceLogic.Doc> = emptyList(),
              first: Card? = null): List<Card> {
        val out = mutableListOf<Card>()
        first?.let { out += it }
        // The invoice a customer is most overdue on (Business, 23 Nov) comes before the car.
        invoices.filter { it.overdue(now) }.minByOrNull { it.due ?: now }?.let { d ->
            out += Card("invoice-${d.id}", if (d.who.isEmpty()) com.handytools.app.I18n.f("%@ isn't paid yet", d.number) else com.handytools.app.I18n.f("%@ hasn't paid yet", d.who),
                "${d.currency}${"%,.2f".format(d.total)} · ${d.number}", "See unpaid", "invoice", "invoice")
        }
        if (parkedAt != null && parkedAt > 0 && now - parkedAt < 48L * 3600_000) {
            val mins = ((now - parkedAt) / 60_000).toInt()
            val ago = when {
                mins < 1 -> "Parked just now"
                mins < 60 -> com.handytools.app.I18n.f("Parked %@ min ago", mins)
                mins < 24 * 60 -> com.handytools.app.I18n.f("Parked %@ h ago", mins / 60)
                else -> "Parked yesterday"
            }
            out += Card("car-$parkedAt", "Your car is saved", ago, "Find it", "parked", "car")
        }
        return out.filter { (hidden[it.id] ?: 0L) <= now }.take(1)
    }

    private const val PREFS = "foryou"
    fun hidden(ctx: Context): Map<String, Long> =
        ctx.getSharedPreferences(PREFS, 0).all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()
    /** Not now: this card stays away for a week. */
    fun notNow(ctx: Context, c: Card, now: Long = System.currentTimeMillis()) =
        ctx.getSharedPreferences(PREFS, 0).edit().putLong(c.id, now + 7L * 86_400_000).apply()
    fun parkedAt(ctx: Context): Long? = ctx.getSharedPreferences("parked_spot", 0).getLong("at", 0L).takeIf { it > 0 }
}

private fun tabIcon(id: String): ImageVector = when (id) {
    "camera" -> Icons.Outlined.CameraAlt
    "photos" -> Icons.Outlined.Image
    "video" -> Icons.Outlined.PlayCircle
    "pdf" -> Icons.Outlined.Folder
    "audio" -> Icons.Outlined.GraphicEq
    "words" -> Icons.Outlined.Translate
    "day" -> Icons.Outlined.Event
    "phone" -> Icons.Outlined.PhoneAndroid
    else -> Icons.Outlined.Work
}

/** Icons for routes that aren't in the tool catalog (they open their own screens). */
/** The 3D art for a tool, shared with the iPhone (ToolArt), when it has one. */
internal val ART = HealthTools.art + mapOf(
    "videofx" to "celebrate", "funny" to "funny", "beatreel" to "beatreel", "trailer" to "trailer", "animate" to "animate", "gifmaker" to "video",
    "post" to "post", "findphone" to "findphone", "cleanup" to "cleaner", "safety" to "shield", "fixit" to "fixit", "collage" to "collage",
    "meme" to "meme", "comicstrip" to "comicstrip", "faceemoji" to "faceemoji", "media" to "studio", "scrubber" to "scrub", "stitch" to "stitch",
    "docs" to "scan", "identify" to "identify", "procam" to "procam", "codes" to "qrwifi", "scancsv" to "datagrab", "colorvision" to "colorvision",
    "pdfpages" to "pdfpages", "pdfconvert" to "pdfconvert", "pdfprotect" to "pdfprotect", "zipmaker" to "zipmaker", "fileviewer" to "fileviewer",
    "converter" to "formatfix", "voice" to "voicenotes", "translate" to "translate", "lens" to "seeread", "texttools" to "textstudio",
    "thinking" to "thinking", "brief" to "brief", "sorted" to "sorted", "receipts" to "receipt", "pricecheck" to "pricecheck",
    "parked" to "gpsdash", "gpsdash" to "gpsdash", "memory" to "memory", "shrinkvideos" to "shrinkvideos", "shrinkphotos" to "shrinkphotos", "flashlight" to "light",
    "invoice" to "invoice", "cleanupspace" to "cleaner", "reclaim" to "shrinkvideos",
    "audioedit" to "audioedit", "ringtone" to "ringtone", "audiomix" to "audiomix", "audioclean" to "audioclean", "audiocompress" to "audiocompress",
    "audioconvert" to "audioconvert", "audiotags" to "audiotags", "soundboard" to "soundboard", "meetingnotes" to "meetingnotes",
    "audiostudio" to "audiostudio", "speechnotes" to "speechnotes",
    "fitit" to "fitit", "vault" to "vault", "scenes" to "scenes", "pricewatch" to "pricewatch", "mileage" to "mileage", "pricelist" to "pricelist", "pdfsign" to "pdfsign", "pdfform" to "pdfform", "pdfredact" to "pdfredact", "pdfannotate" to "pdfannotate", "pdfsearchable" to "pdfsearchable",
)

@Composable
internal fun artRes(key: String?): Int {
    val ctx = LocalContext.current
    return remember(key) { if (key == null) 0 else ctx.resources.getIdentifier("art_" + key.replace('-', '_'), "drawable", ctx.packageName) }
}

/** A tool's colour: the Home tab it lives in, so it matches its tile. */
private fun routeTint(route: String, fallback: Color): Color =
    HomeShelves.tabs(true).firstOrNull { route in it.tools }?.let { Color(HomeShelves.colors[it.id] ?: 0xFF7B5CFF) }
        ?: if (fallback != Color.Unspecified) fallback else Color(0xFF7B5CFF)

/** One icon set for every tile (12 Dec: Home mixed flat outlines, 3D pictures and a bare "P"). */
internal fun routeIcon(route: String): ImageVector? = when (route) {
    "fixit" -> Icons.Outlined.Build
    "parksign" -> Icons.Outlined.LocalParking
    "docs" -> Icons.Outlined.DocumentScanner
    "identify" -> Icons.Outlined.CenterFocusStrong
    "procam" -> Icons.Outlined.CameraAlt
    "codes" -> Icons.Outlined.QrCodeScanner
    "scancsv" -> Icons.Outlined.TableChart
    "colorvision" -> Icons.Outlined.Palette
    "media" -> Icons.Outlined.AutoFixHigh
    "scrubber" -> Icons.Outlined.FaceRetouchingOff
    "animate" -> Icons.Outlined.ViewInAr
    "gifmaker" -> Icons.Outlined.Gif
    "beatreel" -> Icons.Outlined.MusicVideo
    "trailer" -> Icons.Outlined.Movie
    "funny" -> Icons.Outlined.SentimentVerySatisfied
    "videofx" -> Icons.Outlined.AutoAwesome
    "post" -> Icons.Outlined.Share
    "pdfpages" -> Icons.Outlined.Reorder
    "pdfsign", "pdfform", "pdfredact", "pdfannotate", "pdfsearchable", "fitit", "vault", "scenes", "pricewatch", "mileage", "pricelist" -> ALL_TOOLS.firstOrNull { it.route == route }?.vicon
    "audioedit", "ringtone", "audiomix", "audioclean", "audiocompress", "audioconvert", "audiotags", "soundboard", "meetingnotes", "audiostudio", "speechnotes" -> ALL_TOOLS.firstOrNull { it.route == route }?.vicon
    "pdfconvert" -> Icons.Outlined.PictureAsPdf
    "pdfprotect" -> Icons.Outlined.Lock
    "zipmaker" -> Icons.Outlined.FolderZip
    "fileviewer" -> Icons.Outlined.FileOpen
    "converter" -> Icons.Outlined.Transform
    "share" -> Icons.Outlined.Wifi
    "stitch" -> Icons.Outlined.ViewAgenda
    "voice" -> Icons.Outlined.Mic
    "hearing" -> Icons.Outlined.Hearing
    "terms" -> Icons.Outlined.Gavel
    "translate" -> Icons.Outlined.Translate
    "lens" -> Icons.Outlined.RecordVoiceOver
    "safety" -> Icons.Outlined.Shield
    "texttools" -> Icons.Outlined.EditNote
    "thinking" -> Icons.Outlined.Psychology
    "inventory" -> Icons.Outlined.Inventory2
    "subfinder" -> Icons.Outlined.Subscriptions
    "billsplit" -> Icons.Outlined.CallSplit
    "collage" -> Icons.Outlined.Dashboard
    "meme" -> Icons.Outlined.EmojiEmotions
    "faceemoji" -> Icons.Outlined.Mood
    "comicstrip" -> Icons.Outlined.ChatBubble
    "brief" -> Icons.Outlined.WbSunny
    "sorted" -> Icons.Outlined.ReceiptLong
    "receipts" -> Icons.Outlined.Receipt
    "pricecheck" -> Icons.Outlined.PriceCheck
    "wallet" -> Icons.Outlined.CreditCard
    "parked" -> Icons.Outlined.DirectionsCar
    "gpsdash" -> Icons.Outlined.Speed
    "memory" -> Icons.Outlined.ImageSearch
    "accident" -> Icons.Outlined.CarCrash
    "findphone" -> Icons.Outlined.PhonelinkRing
    "cleanup" -> Icons.Outlined.CleaningServices
    "shrinkvideos" -> Icons.Outlined.VideoSettings
    "shrinkphotos" -> Icons.Outlined.PhotoSizeSelectLarge
    "storage" -> Icons.Outlined.Storage
    "myphone" -> Icons.Outlined.PhoneAndroid
    "network" -> Icons.Outlined.NetworkCheck
    "instruments" -> Icons.Outlined.Explore
    "flashlight" -> Icons.Outlined.FlashlightOn
    "quick" -> Icons.Outlined.TouchApp
    "invoice" -> Icons.Outlined.RequestQuote
    "reclaim" -> Icons.Outlined.CleaningServices
    "alarm" -> Icons.Outlined.Alarm
    "timer" -> Icons.Outlined.Timer
    else -> HealthTools.icon(route) ?: ALL_TOOLS.firstOrNull { it.route == route }?.vicon
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

/** Live "I run a small business" state: re-reads the pref the moment it changes (the Settings toggle writes the same
 *  prefs file) and again on resume, so the Business tab appears/disappears instantly with no app restart. */
@Composable
private fun rememberBusinessOn(ctx: Context): Boolean {
    val prefs = remember { ctx.getSharedPreferences(HomeShelves.PREFS, 0) }
    var on by remember { mutableStateOf(HomeShelves.businessOn(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val lis = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == HomeShelves.BUSINESS_KEY) on = HomeShelves.businessOn(ctx)
        }
        prefs.registerOnSharedPreferenceChangeListener(lis)
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) on = HomeShelves.businessOn(ctx)
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(lis)
            owner.lifecycle.removeObserver(obs)
        }
    }
    return on
}

/**
 * Home: a greeting, a search box (typing shows every tool that does it), at most one "For you" card, the tabs — all
 * on screen at once — and the chosen tab's tools as tiles named for the job. It fits one screen; nothing scrolls
 * sideways. The Business tab appears only for people who said they run one.
 */
@Composable
fun HomeTabsScreen(onOpen: (String) -> Unit, onBuild: (String) -> Unit = {}, onSeeAll: () -> Unit = {}) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(HomeShelves.PREFS, 0) }
    // Reactive: the Business tab appears the instant "I run a small business" is turned on, and goes the instant it's
    // turned off — no app restart (the old `remember` cached the pref at first composition).
    val business = rememberBusinessOn(ctx)
    val tabs = HomeShelves.tabs(business)
    var tabId by remember { mutableStateOf(prefs.getString(HomeShelves.TAB_KEY, null)?.takeIf { id -> tabs.any { it.id == id } } ?: tabs.first().id) }
    // If Business was the open tab and it's turned off, fall back so the page never shows an empty tab.
    LaunchedEffect(business) { if (tabs.none { it.id == tabId }) tabId = tabs.first().id }
    var query by remember { mutableStateOf("") }
    var cards by remember { mutableStateOf(ForYouAndroid.cards(ForYouAndroid.parkedAt(ctx), System.currentTimeMillis(), ForYouAndroid.hidden(ctx),
        com.handytools.app.tools.invoice.InvoiceStore.load(ctx), HealthTools.homeCard(ctx)).ifEmpty { habitOffer(ctx) }) }

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = HandyTokens.Gutter)) {
        Spacer(Modifier.height(HandyTokens.Space8))
        // Tenzy's mark and name (the Figma design, 12 Dec; no greeting — Manan, 12 Dec).
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF12180F)), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.handytools.app.R.drawable.tenzy_mark), null, Modifier.size(32.dp)) }
            Spacer(Modifier.width(8.dp))
            Column {
                Text("Tenzy", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onBackground, lineHeight = 18.sp)
                Text(I18n.t("The Everything App"), fontSize = 11.sp, color = Handy.palette.textSecondary, lineHeight = 12.sp)
            }
        }
        Spacer(Modifier.height(HandyTokens.Space8))
        // The ask box (the iPhone's): type or say what you want — the tools that do it show below, "Build it for me"
        // makes a tool of the whole sentence, and "remind me…" is set right here in one tap.
        var reminderSet by remember { mutableStateOf<OwnReminders.Reminder?>(null) }
        lateinit var voice: AskDictation
        fun build() {
            voice.stop()                                       // asked: done talking, so the microphone is let go
            val said = query.trim()
            if (said.isEmpty()) return
            if (NotYet.of(said) != null) return               // the card under the box already says it isn't here yet
            ReminderWords.asked(said)?.let { r ->
                OwnReminders.set(ctx, r) { reminderSet = it; query = "" }; return
            }
            onBuild(said)
        }
        voice = remember { AskDictation(ctx) { words -> query = words } }
        DisposableEffect(Unit) { onDispose { voice.stop() } }
        val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) { query = ""; voice.start() } }
        // The ask box (the design): one rounded box holding the words, a lime mic and a violet camera, and a hint line.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, Handy.palette.border, RoundedCornerShape(26.dp)).padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text(I18n.t("What do you need?"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, I18n.t("Clear")) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { build() }),
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f).testTag("home-search"),
                )
                // Speak it: a lime circle; while listening it turns into a stop button.
                val listening = voice.running
                if (voice.available || listening) Box(Modifier.size(44.dp).clip(CircleShape)
                    .background(if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    .clickable { if (listening) voice.stop() else mic.launch(android.Manifest.permission.RECORD_AUDIO) }.testTag("home-mic"),
                    contentAlignment = Alignment.Center) {
                    Icon(if (listening) Icons.Outlined.Stop else Icons.Outlined.Mic, I18n.t(if (listening) "Stop listening" else "Speak"), tint = HandyColors.OnAccent)
                }
                Spacer(Modifier.width(6.dp))
                // The camera, one tap: take a photo or video, then the tools that fit it.
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF7B5CFF)).clickable { onOpen("procam") }.testTag("home-camera"),
                    contentAlignment = Alignment.Center) { Icon(Icons.Outlined.CameraAlt, I18n.t("Camera"), tint = Color.White) }
            }
            if (query.isEmpty()) Text(I18n.t("Fix a problem, find a photo, explain a bill"), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(start = 16.dp, end = 8.dp))
        }
        Spacer(Modifier.height(HandyTokens.Space8))

        reminderSet?.let { r -> ReminderSetCard(r) { reminderSet = null }; Spacer(Modifier.height(HandyTokens.Space8)) }

        if (query.isNotBlank()) {
            val results = rememberSearch(query, androidx.compose.runtime.remember { com.handytools.app.tools.builder.ChainStore.load(ctx) })
            // Asked for something this version doesn't have: say so plainly, with a way to tell the developer.
            NotYet.of(query)?.let { NotYetCard(it, query); return@Column }
            val remind = ReminderWords.asked(query) != null
            // First, the whole sentence: set it as a reminder, or build a tool that does it.
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                    .clickable { build() }.padding(horizontal = 12.dp, vertical = 12.dp).testTag("home-build"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (remind) Icons.Outlined.Alarm else Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(I18n.t(if (remind) "Set this reminder" else "Build it for me"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
            }
            Spacer(Modifier.height(HandyTokens.Space8))
            if (results.isEmpty() && remind) Unit else if (results.isEmpty()) {
                Text(I18n.t("No tool does that yet."), color = Handy.palette.textSecondary, modifier = Modifier.padding(top = HandyTokens.Space12))
            } else {
                // The keyboard is open here: the list ends above it, so the last match can be reached.
                LazyColumn(Modifier.fillMaxSize().imePadding()) {
                    items(results, key = { it.key }) { h -> HitRow(h, onOpen) }
                }
            }
            return@Column
        }

        // ── The design from Figma (12 Dec, Manan: "looks perfect"): what you have, today, the most loved, then the rest.
        // Every tile takes ONE or MANY at once (owner's rule: pickers allow single + multiple). Photo/Video use the
        // multi photo picker; PDF/Audio/File use multi document open. One file still works exactly as before.
        val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { list -> if (list.isNotEmpty()) { HomeHandoff.give(list); onOpen("have") } }
        val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { list -> if (list.isNotEmpty()) { HomeHandoff.give(list); onOpen("have") } }
        // Home must fit one screen without scrolling (owner's standing rule). The tiles and spacing below are tightened
        // so the whole page lands inside a normal phone; verticalScroll stays only as the fallback for genuinely small
        // screens (iPhone parity — FitSteps scales to fit and falls back to scrolling only when it can't), so every tool
        // stays reachable and nothing is clipped.
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (roomy()) 12.dp else 6.dp)) {
            HomeSection("Start with what you have")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HaveTile("Photo", Icons.Outlined.Image, Color(0xFFD9F99D), Color(0xFF3F6212), Modifier.weight(1f)) { pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                HaveTile("Video", Icons.Outlined.PlayCircle, Color(0xFFDDD6FE), Color(0xFF5B21B6), Modifier.weight(1f)) { pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
                HaveTile("PDF", Icons.Outlined.PictureAsPdf, Color(0xFFFECACA), Color(0xFFB91C1C), Modifier.weight(1f)) { pickFiles.launch(arrayOf("application/pdf")) }
                HaveTile("Audio", Icons.Outlined.GraphicEq, Color(0xFFBFDBFE), Color(0xFF1D4ED8), Modifier.weight(1f)) { pickFiles.launch(arrayOf("audio/" + "*")) }
                HaveTile("File", Icons.Outlined.Folder, Color(0xFFFDE68A), Color(0xFFB45309), Modifier.weight(1f)) { pickFiles.launch(arrayOf("*" + "/" + "*")) }
            }

            // Today for you (the design): always there — your car when it's parked, and the day's plan. Any other card (an overdue invoice, an autorun offer) follows underneath.
            HomeSection("Today for you")
            var todayTick by remember { mutableStateOf(0) }
            val parkedAt = remember(todayTick) { ForYouAndroid.parkedAt(ctx) }
            // Side by side; one under the other once the text is large, so no word is ever broken.
            val car: @Composable (Modifier) -> Unit = { m ->
                TodayCard(
                    art = "gpsdash", tint = Color(0xFF3B82F6), modifier = m.testTag("today-car"),
                    title = if (parkedAt != null) I18n.t("Your car is parked") else I18n.t("Find my car"),
                    line = if (parkedAt != null) android.text.format.DateUtils.getRelativeTimeSpanString(parkedAt).toString() else I18n.t("Save where you parked"),
                    button = if (parkedAt != null) I18n.t("Show the way") else I18n.t("Save spot"),
                ) { onOpen("parked") }
            }
            val second: @Composable (Modifier) -> Unit = { m ->
                if (HealthTools.ON) HealthTools.HomeCard(todayTick, m, { todayTick++ }, onOpen)
                else TodayCard(
                    art = "untangle", tint = Color(0xFFF97316), modifier = m.testTag("today-plan"),
                    title = I18n.t("Plan my day"), line = I18n.t("Put today in order"), button = I18n.t("Start"), route = "untangle",
                ) { onOpen("untangle") }
            }
            if (largeWords()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { car(Modifier.fillMaxWidth()); second(Modifier.fillMaxWidth()) }
            else Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                car(Modifier.weight(1.25f)); second(Modifier.weight(1f))
            }
            // A job that finished while its page was closed: a small line, under what's always here.
            com.handytools.app.tools.ReadyLine { onOpen(it) }
            // One more card at most (iPhone parity): Home stays one screen without scrolling, so the extra "for you"
            // cards are capped to the single most useful one rather than stacking and pushing the grid off-screen.
            cards.filter { it.kind != "car" && it.kind !in HealthTools.cardLooks }.take(1).let { extra -> if (extra.isNotEmpty()) {
                extra.forEach { c ->
                    ForYouCard(c, onAct = { onOpen(c.route) }, onNotNow = {
                        // An autorun offer, put off, is never offered again (as on the iPhone).
                        if (c.kind == "autorun") com.handytools.app.tools.autoruns.SmartRuns.Kind.of(c.id.removePrefix("autorun-"))?.let { com.handytools.app.tools.autoruns.Autoruns.hide(ctx, it) }
                        else ForYouAndroid.notNow(ctx, c)
                        cards = cards - c
                    })
                }
            } }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(I18n.t("Most loved"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground, maxLines = 1)
                Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSeeAll).heightIn(min = 40.dp).padding(horizontal = 6.dp).testTag("home-browse"),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.t("All helpers"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 2)
                    Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
            }
            val premium = com.handytools.app.ToolsOpen.watch()
            val loved = remember(business) { HomeShelves.lovedFor(prefs.getString(HomeShelves.TAB_KEY, null)?.takeIf { it != "business" || business } ?: if (business) "business" else null) }
            // Three, one row (as on the iPhone since 21 Dec): Home stays on one screen. The rest are under All helpers.
            val across = if (largeWords()) 1 else 3
            loved.chunked(across).forEach { row ->
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { m ->
                        LovedTile(m, locked = !premium && ToolGate.isPro(m.route), modifier = Modifier.weight(1f)) { onOpen(m.route) }
                    }
                    repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            // Try something new (Manan, 12 Dec): a helpful tool they haven't opened yet, a different one each day.
            val tip = remember { HomeShelves.suggestion(com.handytools.app.tools.autoruns.ToolDays.all(ctx).keys, com.handytools.app.tools.autoruns.ToolDays.day(System.currentTimeMillis())) }
            tip?.let { t ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF7B5CFF).copy(alpha = 0.35f), MaterialTheme.colorScheme.surface)))
                    .border(1.dp, Color(0xFF7B5CFF).copy(alpha = 0.45f), RoundedCornerShape(18.dp)).clickable { onOpen(t.route) }
                    .padding(horizontal = 12.dp, vertical = if (roomy()) 14.dp else 8.dp).testTag("home-try"), verticalAlignment = Alignment.CenterVertically) {
                    val res = artRes(t.art)
                    if (res != 0) Image(painterResource(res), null, Modifier.size(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(I18n.t("Try something new"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 2)
                        Text(I18n.t(t.title), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text(I18n.t(t.why), fontSize = 12.sp, lineHeight = 15.sp, color = Handy.palette.textSecondary)
                    }
                    Text(I18n.t("Try it"), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = HandyColors.OnAccent, maxLines = 2,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            Spacer(Modifier.height(HandyTokens.Space8))
        }
    }
}

/**
 * Home › See all (the iPhone's "All helpers"): every helper on one page, by tab, each named for its job, with a search
 * box on top. Back returns Home.
 */
@Composable
fun AllHelpersScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    // Show Business here too when it's on (it was explicitly filtered out before, so its invoices/expenses/customers/QR
    // never appeared in All helpers), and keep it reactive so turning the toggle on/off updates this list live.
    val business = rememberBusinessOn(ctx)
    val tabs = HomeShelves.tabs(business)
    var query by remember { mutableStateOf("") }
    // 13 Dec, the Figma All helpers: the sections as cards first; a section's helpers show only once it is tapped.
    var reminder by remember { mutableStateOf<OwnReminders.Reminder?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    val count = remember(tabs) { tabs.flatMap { it.tools }.toSet().size }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = HandyTokens.Gutter)) {
        Spacer(Modifier.height(HandyTokens.Space8))
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = HandyColors.Accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Tenzy", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            }
            Box(Modifier.align(Alignment.CenterStart).size(40.dp).glass(20.dp)
                .clickable { if (open != null) open = null else onBack() }.testTag("allhelpers-back")
                .semantics { contentDescription = I18n.t("Back") }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Close, null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(HandyTokens.Space12))
        Text(I18n.t("All helpers"), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        Text(I18n.f("%d helpers, all on your phone", count), fontSize = 15.sp, color = Handy.palette.textSecondary)
        Spacer(Modifier.height(HandyTokens.Space12))
        TextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text(I18n.t("Find a helper"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Handy.palette.textSecondary) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, I18n.t("Clear")) } },
            singleLine = true, shape = RoundedCornerShape(50),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().glass(26.dp).testTag("allhelpers-search"),
        )
        Spacer(Modifier.height(HandyTokens.Space12))
        val shelf = tabs.firstOrNull { it.id == open }
        val mineAll = androidx.compose.runtime.remember { com.handytools.app.tools.builder.ChainStore.load(ctx) }
        val found = rememberSearch(query.ifBlank { " " }, mineAll).takeIf { query.isNotBlank() } ?: emptyList()
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            reminder?.let { r -> item { ReminderSetCard(r) { reminder = null } } }
            if (query.isNotBlank()) {
                val said = ReminderWords.asked(query)
                if (said != null) item { HPrimaryButton("Set this reminder", Modifier.testTag("allhelpers-remind")) { OwnReminders.set(ctx, said) { reminder = it; query = "" } } }
                else if (found.isEmpty()) item { Text(I18n.t("No tool does that yet."), color = Handy.palette.textSecondary, modifier = Modifier.padding(top = HandyTokens.Space12)) }
                items(found, key = { "q-" + it.key }) { h -> HitRow(h, onOpen) }
            } else if (shelf != null) {
                item(key = "h-" + shelf.id) {
                    Text(I18n.t(shelf.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        color = Color(HomeShelves.colors[shelf.id] ?: 0xFF7B5CFF))
                }
                items(shelf.tools.mapNotNull { id -> ALL_TOOLS.firstOrNull { it.route == id } }, key = { shelf.id + "-" + it.route }) { t -> ResultRow(t, HomeShelves.titleOn(shelf.id, t.route)) { onOpen(t.route) } }
            } else {
                items(tabs.chunked(2), key = { row -> row.joinToString { it.id } }) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { sh -> CategoryCard(sh, Modifier.weight(1f)) { open = sh.id } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            item { Spacer(Modifier.height(HandyTokens.Space16)) }
        }
    }
}

/** The concepts' section card: its 3D picture, its name, how many helpers, on glass in its colour. */
@Composable
private fun CategoryCard(sh: HomeShelves.Shelf, modifier: Modifier, onClick: () -> Unit) {
    val tint = Color(HomeShelves.colors[sh.id] ?: 0xFF7B5CFF)
    val art = artRes(categoryArt[sh.id])
    Column(modifier.heightIn(min = 118.dp).glass(20.dp, tint = tint).clickable(onClick = onClick).testTag("tab-${sh.id}")
        .semantics(mergeDescendants = true) { contentDescription = I18n.t(sh.title) + ", " + I18n.f("%d helpers", sh.tools.size) }
        .padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
        if (art != 0) Image(painterResource(art), null, Modifier.size(58.dp))
        else Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(tint), contentAlignment = Alignment.Center) {
            Icon(tabIcon(sh.id), null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                WholeWords(I18n.t(sh.title), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onBackground, maxLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(HandyColors.Accent))
                    Spacer(Modifier.width(4.dp))
                    Text("${sh.tools.size}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Handy.palette.textSecondary)
                }
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

/** The 3D picture each section wears (the iPhone's categoryArt). */
private val categoryArt = mapOf("camera" to "procam", "photos" to "collage", "video" to "video", "pdf" to "pdfconvert", "audio" to "audiolab",
    "words" to "translate", "day" to HealthTools.dayArt, "phone" to "shield", "business" to "invoice")

/** A tool used by hand on three or more days lately becomes one Home card offering the matching autorun (the iPhone's habit offer). */
private fun habitOffer(ctx: Context): List<ForYouAndroid.Card> {
    val (k, days) = com.handytools.app.tools.autoruns.Autoruns.offer(ctx) ?: return emptyList()
    return listOf(ForYouAndroid.Card("autorun-${k.id}", k.title, I18n.t("You did this by hand on %d days lately. Tenzy can do it for you.").format(days),
        "Set it up", "autoruns", "autorun"))
}

private fun askForMore(ctx: Context) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL?subject=" + Uri.encode("Tenzy for my business: an idea")))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** One Home tab: its icon in its own colour above a one-word name, the same as the iPhone (Manan, 23 Nov: "Contacts &
 *  phone" crammed onto two lines). The picked tab fills with its colour. */
@Composable
private fun TabChip(s: HomeShelves.Shelf, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = Color(HomeShelves.colors[s.id] ?: 0xFF2563EB)
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.heightIn(min = 58.dp).clip(shape)
            .background(if (selected) tint else MaterialTheme.colorScheme.surface)
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.25f) else Handy.palette.border, shape)
            .clickable(onClick = onClick).testTag("tab-${s.id}").semantics { contentDescription = I18n.t(s.title) + ". " + I18n.t(s.line) }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(30.dp).background(if (selected) Color.White.copy(alpha = 0.22f) else tint.copy(alpha = 0.16f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center) {
            Icon(tabIcon(s.id), null, tint = if (selected) Color.White else tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(I18n.t(s.title), fontSize = 12.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun JobTile(tag: String, title: String, route: String, height: Dp, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    // 12 Dec (Manan's phone): tiles were mostly empty with a small, mixed-style icon. Now every tile has the same badge —
    // the tab's colour with a white icon — on a soft wash of that colour, with the job's name underneath.
    val icon = if (route.isEmpty()) Icons.Outlined.Lightbulb else routeIcon(route) ?: Icons.Outlined.AutoAwesome
    Column(
        modifier.height(height).clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.22f), MaterialTheme.colorScheme.surface)))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).testTag(tag).semantics { contentDescription = I18n.t(title) }.padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.size(if (height < 96.dp) 36.dp else 44.dp).clip(RoundedCornerShape(12.dp)).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(if (height < 96.dp) 20.dp else 24.dp))
        }
        Text(I18n.t(title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ForYouCard(c: ForYouAndroid.Card, onAct: () -> Unit, onNotNow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, Handy.palette.border, RoundedCornerShape(16.dp)).testTag("foryou-${c.kind}")
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (hex, icon) = when (c.kind) {
            "invoice" -> Color(0xFF0D9488) to Icons.Outlined.ReceiptLong
            in HealthTools.cardLooks -> HealthTools.cardLooks.getValue(c.kind)
            else -> Color(0xFF2563EB) to Icons.Outlined.DirectionsCar
        }
        Box(Modifier.size(36.dp).background(hex, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(I18n.t(c.title), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface)
            Text(I18n.t(c.why), fontSize = 12.sp, color = Handy.palette.textSecondary, maxLines = 2)
        }
        Text(I18n.t(c.button), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = HandyColors.OnAccent, textAlign = TextAlign.Center,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary).clickable(onClick = onAct)
                .testTag("foryou-action").heightIn(min = 34.dp).padding(horizontal = 12.dp, vertical = 8.dp))
        IconButton(onClick = onNotNow, modifier = Modifier.testTag("foryou-notnow")) {
            Icon(Icons.Outlined.Close, I18n.t("Not now"), tint = Handy.palette.textSecondary, modifier = Modifier.size(16.dp))
        }
    }
}

/** One search match: a tool opens itself; a ready-made job opens ready to run. */
@Composable
private fun HitRow(h: HomeSearch.Hit, onOpen: (String) -> Unit) = when (h) {
    is HomeSearch.Hit.Tool -> ResultRow(h.tool) { onOpen(h.tool.route) }
    is HomeSearch.Hit.Flow -> Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
            com.handytools.app.tools.builder.ToolReminders.pending = h.chain.id; onOpen("builder")
        }.padding(vertical = 10.dp).testTag("flow-${h.chain.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(HandyColors.Accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = HandyColors.OnAccent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(I18n.t(h.chain.name), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Text(h.chain.steps.joinToString("  ›  ") { I18n.t(it.block.title) }, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
    }
}

@Composable
private fun ResultRow(t: HTool, title: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The same badge as Home's tiles, so a tool looks the same wherever it's listed.
        val art = artRes(ART[t.route])
        if (art != 0) Image(painterResource(art), null, Modifier.size(44.dp))
        else Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(routeTint(t.route, t.tint)), contentAlignment = Alignment.Center) {
            Icon(routeIcon(t.route) ?: t.vicon ?: Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(I18n.t(title ?: HomeShelves.jobName(t.route) ?: t.name), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Text(I18n.t(t.blurb), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        }
        if (ToolGate.isPro(t.route)) ProMark()
        Icon(Icons.Outlined.ChevronRight, null, tint = Handy.palette.textSecondary)
    }
}

/** Settings › "I run a small business": adds the Business tab to Home (off by default). */
@Composable
fun BusinessSwitchRow() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(HomeShelves.businessOn(ctx)) }
    fun set(v: Boolean) { on = v; HomeShelves.setBusiness(ctx, v) }
    // The same tile, indent and size as the rows above it.
    Row2(Icons.Outlined.Work, 0xFFF97316, I18n.t("I run a small business"), I18n.t("Invoices, expenses, customers"), modifier = Modifier.testTag("settings-business"),
        trailing = { androidx.compose.material3.Switch(checked = on, onCheckedChange = { set(it) }) }) { set(!on) }
}

/** A picked file waiting for "What would you like to do?" (Home › Start with what you have). */
object HomeHandoff {
    var uri: android.net.Uri? = null
    var mime: String? = null
    /** 14 Dec: what a Home tile picked goes to the file page (Open first, then every tool for it), like every way in. */
    fun give(u: android.net.Uri, m: String?) { uri = u; mime = m; com.handytools.app.tools.power.FileArrivals.give(listOf(u), m) }
    fun give(list: List<android.net.Uri>) { uri = list.firstOrNull(); mime = null; com.handytools.app.tools.power.FileArrivals.give(list) }
}

@Composable
private fun HomeSection(title: String) {
    Text(I18n.t(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, maxLines = 2)
}

/** One of the five "Start with what you have" tiles: a soft pastel square, its icon and a one-word name. */
@Composable
private fun HaveTile(label: String, icon: ImageVector, bg: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(bg).clickable(onClick = onClick)
        .testTag("home-have-${label.lowercase()}").semantics { contentDescription = I18n.t(label) },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(2.dp))
        WholeWords(I18n.t(label), Modifier.padding(horizontal = 2.dp), MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold), ink, maxLines = 1)
    }
}

/** A tall phone has room under Home's rows: they grow to use it. */
@Composable
private fun largeWords(): Boolean = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f

@Composable
private fun roomy(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenHeightDp >= 760 && it.fontScale < 1.2f }

/** A "Most loved" tile: a big colourful badge, the job in plain words, a one-line hint, and a lock for Pro. */
@Composable
private fun LovedTile(m: HomeShelves.Loved, locked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = Color(m.color)
    Box(modifier.heightIn(min = if (roomy()) 138.dp else 104.dp).fillMaxHeight().clip(RoundedCornerShape(18.dp))
        .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.28f), MaterialTheme.colorScheme.surface)))
        .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(18.dp)).clickable(onClick = onClick)
        .testTag("home-loved-${m.route}").semantics { contentDescription = I18n.t(m.title) }) {
        Column(Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val art = artRes(ART[m.route])
            if (art != 0) Image(painterResource(art), null, Modifier.size(if (roomy()) 58.dp else 42.dp))
            else Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.7f)))),
                contentAlignment = Alignment.Center) { Icon(routeIcon(m.route) ?: Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
            Column {
                Text(I18n.t(m.title), fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface)
                Text(I18n.t(m.hint), fontSize = 11.sp, lineHeight = 13.sp, color = Handy.palette.textSecondary)
            }
        }
        // The Pro badge sits on the corner, over the card, so it is always one short pill.
        if (locked) Row(Modifier.align(Alignment.TopEnd).padding(8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, tint = Color.White, modifier = Modifier.size(10.dp))
            Spacer(Modifier.width(2.dp)); Text("Pro", fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        }
    }
}

/** One "Today for you" card: the tool's 3D art, a title, one line and a lime action. */
@Composable
internal fun TodayCard(art: String, tint: Color, title: String, line: String, button: String, modifier: Modifier, /** The tool it opens, for its Pro mark. */ route: String? = null, onAct: () -> Unit) {
    Column(modifier.heightIn(min = if (roomy()) 118.dp else 96.dp).fillMaxHeight().clip(RoundedCornerShape(18.dp))
        .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.30f), MaterialTheme.colorScheme.surface)))
        .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(18.dp)).clickable(onClick = onAct).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val res = artRes(art)
            if (res != 0) Image(painterResource(res), null, Modifier.size(40.dp))
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                WholeWords(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp), color = MaterialTheme.colorScheme.onSurface)
                WholeWords(line, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = Handy.palette.textSecondary)
            }
        }
        // The Pro mark sits beside the button: beside the name it took its room, and "Medicines" broke in two.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(button, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = HandyColors.OnAccent, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 14.dp, vertical = 6.dp))
            Spacer(Modifier.weight(1f))
            if (route != null && ToolGate.isPro(route)) ProMark()
        }
    }
}

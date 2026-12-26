package com.handytools.app.tools.menu

import android.content.Context
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Remove
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.handytools.app.I18n.t
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.ai.OnDeviceAI
import com.handytools.app.tools.menu.MenuReader.Diet
import com.handytools.app.tools.menu.MenuReader.Flag
import com.handytools.app.tools.menu.MenuReader.Item
import com.handytools.app.tools.menu.MenuReader.Verdict
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.DoneNotice
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Currency
import java.util.Locale

/**
 * The menu being read, kept outside the page: reading a long menu carries on if the person leaves (a quiet notification
 * says when it's ready), and the dishes are still there when they come back.
 */
object MenuSession {
    var items by mutableStateOf<List<Item>>(emptyList())
    var currency by mutableStateOf<String?>(null)
    var reading by mutableStateOf(false)
    var readStarted by mutableLongStateOf(0L)
    var error by mutableStateOf<String?>(null)
    var translated by mutableStateOf<Map<Long, String>>(emptyMap())
    var sectionNames by mutableStateOf<Map<String, String>>(emptyMap())
    var translating by mutableStateOf(false)
    /** How many of each dish the person put on their order. */
    var order by mutableStateOf<Map<Long, Int>>(emptyMap())
    var lines: List<String> = emptyList()
    private var job: kotlinx.coroutines.Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun reader(): String = Locale.getDefault().language.ifEmpty { "en" }

    fun read(ctx: Context, pages: List<Bitmap>): Unit = read(ctx, pages.size) { pages[it] }
    /** [count] pages, each fetched when its turn comes, so a long menu fits. */
    fun read(ctx: Context, count: Int, page: (Int) -> Bitmap?) {
        if (reading || count == 0) return
        val app = ctx.applicationContext
        reading = true; readStarted = System.currentTimeMillis(); error = null
        items = emptyList(); translated = emptyMap(); sectionNames = emptyMap(); order = emptyMap()
        job = scope.launch {
            suspend fun dishes(got: List<String>): List<Item> {
                // The phone's dictionary keeps real words as they are, so misreads up to two letters off can be put right.
                val known = runCatching { PhoneDictionary.known(app, MenuReader.checkable(got)) }.getOrNull()
                return MenuReader.parse(got, known).filter { it.note || it.price != null || it.detail.isNotEmpty() || it.name.count { c -> c.isLetter() } > 3 }
            }
            fun priced(l: List<Item>) = l.count { !it.note && it.price != null }
            fun show(got: List<String>, kept: List<Item>) { lines = got; items = kept; currency = MenuReader.currency(got) }
            // One look at each page shows the dishes at once; then the small print is read closer up, half a minute a page at most, and
            // the list is only replaced when that found at least as many dishes. What was read is never thrown away.
            val some = ArrayList<String>(); var kept = emptyList<Item>(); var got = emptyList<String>()
            val end = System.currentTimeMillis() + minOf(90_000L, 40_000L * count)
            val all = withTimeoutOrNull(120_000L + 30_000L * count) {
                (0 until count).flatMap { i -> val p = page(i) ?: return@flatMap emptyList<String>()
                    MenuReader.lines(MenuOcr.read(p, until = end, ctx = app) { boxes ->
                        some += MenuReader.lines(boxes); val d = dishes(some)
                        if (priced(d) >= 2) { kept = d; got = some.toList(); withContext(Dispatchers.Main) { show(got, kept) } }
                    })
                }
            }
            if (all != null) dishes(all).let { d -> if (priced(d) >= priced(kept)) { kept = d; got = all } }
            withContext(Dispatchers.Main) {
                reading = false
                if (priced(kept) < 2) {
                    error = t(if (all == null) "Reading this menu is taking too long. Try one page or column at a time, in good light."
                        else "Tenzy couldn't read this menu clearly. Take the photo straight on, close enough to fill the screen, in good light — one page or column at a time works best.")
                    DoneNotice.finished(app, "menu", "Menu Assistant", "Didn't finish. Open it to see why.")
                    return@withContext
                }
                show(got, kept)
                DoneNotice.finished(app, "menu", "Menu Assistant", "Your menu is ready.")
                if (MenuReader.needsTranslation(got, reader())) translate()
            }
            usual()
        }
    }

    /** What each dish is usually made with (the phone's AI, where it has one) — it can only make a dish "ask". */
    private suspend fun usual() {
        if (!OnDeviceAI.isAvailable()) return
        val dishes = items.filter { !it.note }
        for (start in dishes.indices step 25) {
            val part = dishes.subList(start, minOf(start + 25, dishes.size))
            val list = part.mapIndexed { i, d -> "${i + 1}. " + (if (d.detail.isEmpty()) d.name else "${d.name} — ${d.detail}") }.joinToString("\n")
            val reply = OnDeviceAI.ask("For each numbered restaurant dish, list the ingredients it is usually made with that matter for diets and " +
                "allergies: pork, beef, chicken, other meat, fish or fish sauce, shellfish, milk or cheese or butter, egg, peanuts or tree nuts, " +
                "wheat or gluten, chilli. One line per dish as \"number: ingredients\", or \"number: none\" if you don't know the dish. No other text.", list, 25_000) ?: continue
            val f = MenuReader.parseUsual(reply, part.size)
            withContext(Dispatchers.Main) {
                for ((n, flags) in f) part.getOrNull(n - 1)?.usually = flags
                items = items.toList()
            }
        }
    }

    /** Dish names and sections in the phone's language: Google's on-device translator, then the phone's AI for any it
     *  missed. Until it lands, Chinese dishes show a plain name built from the menu words (MenuReader.gloss). */
    fun translate() {
        if (translating || items.isEmpty()) return
        translating = true; error = null
        scope.launch {
            val target = TranslateLanguage.fromLanguageTag(reader()) ?: TranslateLanguage.ENGLISH
            val sample = items.take(40).joinToString("\n") { it.name }
            val src = runCatching { LanguageIdentification.getClient().identifyLanguage(sample).await() }.getOrDefault("und")
            val source = TranslateLanguage.fromLanguageTag(if (src == "und") (if (MenuReader.cjkShare(sample) > 0.5) "zh" else "en") else src)
            val map = HashMap<Long, String>(); val names = HashMap<String, String>()
            if (source != null && source != target) {
                val client = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build())
                try {
                    val ready = withTimeoutOrNull(120_000) { runCatching { client.downloadModelIfNeeded().await(); true }.getOrDefault(false) } ?: false
                    if (ready) {
                        for (it in items) {
                            val text = if (it.detail.isEmpty()) it.name else "${it.name} — ${it.detail}"
                            withTimeoutOrNull(20_000) { runCatching { client.translate(text).await() }.getOrNull() }?.let { tr -> map[it.id] = tr }
                        }
                        for (sec in items.map { it.section }.filter { it.isNotEmpty() }.distinct()) {
                            withTimeoutOrNull(20_000) { runCatching { client.translate(sec).await() }.getOrNull() }?.let { tr -> names[sec] = tr }
                        }
                    }
                } finally { client.close() }
            }
            // Any dish still in a script the person can't read goes to the phone's AI, one short ask each.
            val lang = Locale.forLanguageTag(reader()).getDisplayLanguage(Locale.ENGLISH).ifEmpty { "English" }
            for (it in items.filter { d -> !d.note && map[d.id] == null && MenuReader.needsTranslation(listOf(d.name), reader()) }.take(200)) {
                val one = OnDeviceAI.ask("Translate this restaurant dish name into $lang: short and plain, what the dish is and its main ingredients. Reply with the name only.", it.name, 20_000)
                val tr = one?.lines()?.firstOrNull()?.trim(' ', '.', '"', '\'') ?: continue
                if (tr.isNotEmpty() && tr.length < 80 && !MenuReader.needsTranslation(listOf(tr), reader())) map[it.id] = tr
            }
            withContext(Dispatchers.Main) {
                translating = false
                translated = map; sectionNames = names
                // The translation names what's in a dish too ("…with shredded pork"): add what it says.
                for (it in items) if (!it.note) map[it.id]?.let { tr -> it.flags = it.flags + MenuReader.flags(tr) }
                items = items.toList()
                if (map.isEmpty() && MenuReader.needsTranslation(lines, reader()))
                    error = t("Showing quick English names. Full translations need a one-time language download — connect and tap Translate dishes again.")
            }
        }
    }

    fun clear() { job?.cancel(); job = null; reading = false; items = emptyList(); error = null; translated = emptyMap(); sectionNames = emptyMap(); order = emptyMap() }
}

/** How a dish name sounds in Latin letters (pinyin, romaji…), for pointing at a dish nobody could translate. */
private fun latin(s: String): String = runCatching {
    if (android.os.Build.VERSION.SDK_INT >= 29) android.icu.text.Transliterator.getInstance("Any-Latin").transliterate(s) else s
}.getOrDefault(s)

/**
 * Menu Assistant (the iPhone's MenuView, ported 14 Dec): photograph a menu abroad (or open its PDF) and get it back as a
 * clean list — each dish with its price (also in your money at a rate you set once), what's in it, whether it fits your
 * diet, the names translated on the phone, and a few picks. It can only know what the menu says, and says so.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MenuScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = MenuSession
    val prefs = remember { ctx.getSharedPreferences("menu", 0) }
    var choices by remember { mutableStateOf(false) }
    var diets by remember { mutableStateOf(prefs.getString("diets", "").orEmpty().split(',').mapNotNull { Diet.of(it) }.toSet()) }
    var onlyFits by remember { mutableStateOf(false) }
    val home = remember { runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrDefault("USD") }
    val cur = s.currency
    var rateText by remember(cur) { mutableStateOf(if (cur == null) "" else prefs.getString("rate.$cur.$home", "").orEmpty()) }
    val rate = com.handytools.app.tools.Amount.parse(rateText)?.takeIf { it > 0 }
    var picks by remember { mutableStateOf<List<String>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }

    fun load(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val pages = withContext(Dispatchers.IO) { uris.take(6).mapNotNull { SafeBitmap.decode(ctx, it, 4800) } }
            if (pages.isEmpty()) s.error = t("Couldn't open that photo.") else { picks = emptyList(); s.read(ctx, pages) }
        }
    }
    val picker = com.handytools.app.tools.rememberManyPhotos(6) { load(it) }
    val camera = rememberCamera { load(listOf(it)) }
    val pdf = com.handytools.app.tools.rememberLineFiles(setOf(com.handytools.app.tools.builder.Kind.PDF)) { u ->
        if (u != null) scope.launch {
            val f = withContext(Dispatchers.IO) { com.handytools.app.tools.pdf.PdfCore.copy(ctx, u) }; val n = f?.let { withContext(Dispatchers.IO) { com.handytools.app.tools.pdf.PdfCore.pageCount(it) } } ?: 0
            if (f == null || n == 0) s.error = t("Couldn't open that PDF.") else { picks = emptyList(); s.read(ctx, n) { i -> MenuOcr.pdfPages(ctx, Uri.fromFile(f), i).firstOrNull() } }
        }
    }

    fun named(d: Item): String = s.translated[d.id]?.let { tr -> tr.substringBefore(" — ") + " (" + d.name + ")" } ?: d.name
    fun suggest() {
        cur?.let { prefs.edit().putString("rate.$it.$home", rateText).apply() }
        val fitting = s.items.filter { !it.note && it.price != null && (diets.isEmpty() || MenuReader.verdict(it, diets) == Verdict.Fits) }
        if (fitting.isEmpty()) { picks = listOf(t("Nothing on this menu clearly fits — ask the staff what they can adapt.")); return }
        picking = true
        scope.launch {
            val list = fitting.take(120).joinToString("\n") { (s.translated[it.id]?.let { tr -> "$tr / " } ?: "") + it.name + (if (it.detail.isEmpty()) "" else " (${it.detail})") + " " + it.priceText }
            val dietText = if (diets.isEmpty()) "no restrictions" else diets.joinToString(", ") { it.title }
            val out = OnDeviceAI.ask("You help a traveller choose from a restaurant menu. Reply with exactly 3 lines, each 'Dish — one short reason'. " +
                "Name each dish by the words before the slash when there is one (the traveller's language). Only use dishes from the list. No preamble.",
                "Diet: $dietText\nMenu:\n$list", 30_000)
            val lines = out?.lines()?.map { it.trim('-', '•', '*', ' ') }?.filter { it.isNotEmpty() }.orEmpty()
            picking = false
            picks = if (lines.isEmpty()) MenuReader.fallbackPicks(fitting) { named(it) } else lines.take(3).map { l ->
                fitting.sortedByDescending { it.name.length }.firstOrNull { it.name.isNotEmpty() && l.contains(it.name) }?.let { d ->
                    val tr = s.translated[d.id]
                    if (tr == null || l.contains(tr)) l else l.replace(d.name, tr.substringBefore(" — ") + " (" + d.name + ")")
                } ?: l
            }
        }
    }

    PowerToolPage("menu", compactHeader = s.items.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // A menu that is read shows its dishes at once; what you eat and your money are one tap away.
            if (s.items.isEmpty() || choices) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t("Your diet"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Diet.values().forEach { d ->
                        HChip(d.title, diets.contains(d)) {
                            diets = if (diets.contains(d)) diets - d else diets + d
                            prefs.edit().putString("diets", diets.joinToString(",") { it.id }).apply()
                            picks = emptyList()
                        }
                    }
                }
            }

            if (choices && cur != null && cur != home) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1 $cur =", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                    OutlinedTextField(rateText, { v -> rateText = v; prefs.edit().putString("rate.$cur.$home", v).apply() }, Modifier.width(110.dp).testTag("menu-rate"),
                        singleLine = true, placeholder = { Text("0.00") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Text(home, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground)
                }
                Text(t("Type today's rate once (from your bank or a search) — prices then show in your money too."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
            if (s.items.isEmpty()) {
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("🍽️", fontSize = 44.sp)
                        Text(t("Take or choose a photo of the menu. Hold it flat and fill the frame."), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
                        if (s.reading) {
                            WorkProgress("Reading every line of the menu — small print takes a few seconds…", startedAt = s.readStarted)
                            TextButton({ s.clear() }, Modifier.testTag("menu-stop")) { Text(t("Stop"), color = HandyColors.Accent) }
                        }
                        else {
                            HPrimaryButton("Take a photo", Modifier.fillMaxWidth().testTag("tool-camera")) { camera() }
                            HSecondaryButton("Choose menu photos", Modifier.fillMaxWidth().testTag("menu-pick")) {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                            com.handytools.app.tools.power.SuggestedPhotos(com.handytools.app.tools.power.PhotoKinds.Kind.MENU) { load(listOf(it)) }
                            TextButton({ pdf.launch(arrayOf("application/pdf")) }, Modifier.testTag("menu-pdf")) { Text(t("Open a PDF menu"), color = HandyColors.Accent) }
                        }
                        s.error?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                }
                return@Column
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton(if (s.translated.isEmpty()) "Translate dishes" else "Translate again", Modifier.weight(1f).testTag("menu-translate"), enabled = !s.translating && !s.reading) { s.translate() }
                HSecondaryButton("What should I order?", Modifier.weight(1f).testTag("menu-picks"), enabled = !picking) { suggest() }
            }
            TextButton({ choices = !choices }, Modifier.testTag("menu-choices")) { Text(t(if (choices) "Close" else "Your diet and your money"), color = HandyColors.Accent) }
            if (s.reading) WorkProgress("Reading the small print for more dishes…", startedAt = s.readStarted)
            if (s.translating) WorkProgress("Translating the dishes on your phone…")
            if (picking) WorkProgress("Choosing for you…")
            if (picks.isNotEmpty()) HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("★ " + t("Picks for you"), fontWeight = FontWeight.SemiBold, color = HandyColors.Accent)
                    picks.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
                }
            }
            OrderCard(diets, rate, home, cur)
            if (diets.isNotEmpty()) BigToggle(t("Only show what fits my diet"), onlyFits) { onlyFits = it }
            s.error?.let { Text(com.handytools.app.I18n.t(it), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }

            val dishCount = s.items.count { !it.note }
            Text("$dishCount " + t(if (dishCount == 1) "dish" else "dishes") + (cur?.let { " · " + t("prices in") + " " + it } ?: ""), fontSize = 12.sp, color = Handy.palette.textSecondary)
            val shown = if (onlyFits && diets.isNotEmpty()) s.items.filter { it.note || MenuReader.verdict(it, diets) == Verdict.Fits } else s.items
            val sections = shown.map { it.section }.distinct()
            for (sec in sections) {
                if (sec.isNotEmpty()) {
                    val title = s.sectionNames[sec] ?: if (MenuReader.needsTranslation(listOf(sec), MenuSession.reader())) sec.split(" · ").joinToString(" · ") { MenuReader.gloss(it) ?: it } else sec
                    Column(Modifier.padding(top = 4.dp)) {
                        Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                        if (title != sec) Text(sec, fontSize = 12.sp, color = Handy.palette.textSecondary)
                    }
                }
                shown.filter { it.section == sec && it.note }.forEach { n ->
                    Text("ⓘ " + (s.translated[n.id] ?: MenuReader.gloss(n.name.replace("、", " "))?.let { "$it — ${n.name}" } ?: n.name), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                shown.filter { it.section == sec && !it.note }.forEach { DishRow(it, diets, rate, home, s.translating) }
            }
            Text(t("Read from the menu's own words — dishes can hide ingredients. With an allergy, always ask the staff."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            TextButton({ s.clear(); picks = emptyList() }, Modifier.fillMaxWidth().testTag("menu-another")) { Text(t("Another menu"), color = HandyColors.Accent) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DishRow(item: Item, diets: Set<Diet>, rate: Double?, home: String, translating: Boolean) {
    val s = MenuSession
    val clash = MenuReader.conflicts(item, diets)
    val verdict = MenuReader.verdict(item, diets)
    val foreign = MenuReader.needsTranslation(listOf(item.name), MenuSession.reader())
    val english = s.translated[item.id] ?: if (foreign) MenuReader.gloss(item.name) else null
    val title = english ?: if (translating && s.translated.isEmpty()) t("Translating…") else latin(item.name)
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(if (foreign) title else item.name, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    if (foreign) Text(item.name, fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (item.priceText.isNotEmpty()) Text(t(item.priceText), Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onSurface)
                    val p = item.price
                    if (p != null && rate != null) Text(runCatching {
                        java.text.NumberFormat.getCurrencyInstance().apply { currency = Currency.getInstance(home) }.format(p * rate)
                    }.getOrDefault(String.format(Locale.getDefault(), "%.2f %s", p * rate, home)), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            }
            if (!foreign) s.translated[item.id]?.let { Text(com.handytools.app.I18n.t(it), fontSize = 12.sp, color = HandyColors.Accent) }
            if (item.detail.isNotEmpty()) Text(item.detail, fontSize = 12.sp, color = Handy.palette.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (diets.isNotEmpty()) when (verdict) {
                    is Verdict.Fits -> Tag("✓ " + t("Fits you"), Color(0xFF16A34A))
                    is Verdict.Clash -> Tag("✕ " + t("Has") + " " + verdict.flags.joinToString(", ") { t(it.title).lowercase() }, MaterialTheme.colorScheme.error)
                    is Verdict.Ask -> Tag("? " + t("Ask first"), Color(0xFFD97706))
                }
                item.tags.forEach { Tag(t(it), Color(0xFF16A34A)) }
                Flag.values().filter { item.flags.contains(it) && !clash.contains(it) }.forEach { Tag(t(it.title), Handy.palette.textSecondary) }
            }
            val why = if (diets.isNotEmpty() && verdict is Verdict.Ask) verdict.why else item.caution
            why?.let { Text(t(it), fontSize = 11.sp, color = Handy.palette.textSecondary) }
            // + puts the dish on the order card for the waiter.
            val n = s.order[item.id] ?: 0
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (n > 0) {
                    androidx.compose.material3.IconButton({ s.order = if (n == 1) s.order - item.id else s.order + (item.id to n - 1) }) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Remove, t("One less"), tint = HandyColors.Accent)
                    }
                    Text("$n", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                androidx.compose.material3.IconButton({ s.order = s.order + (item.id to n + 1) }, Modifier.testTag("menu-add")) {
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.AddCircle, t("Add to my order"), tint = HandyColors.Accent)
                }
            }
        }
    }
}

/** What you picked, what it comes to, and the card for the waiter (twin of iOS orderCard). */
@Composable
private fun OrderCard(diets: Set<Diet>, rate: Double?, home: String, cur: String?) {
    val s = MenuSession
    var showCard by remember { mutableStateOf(false) }
    val mine = s.items.filter { (s.order[it.id] ?: 0) > 0 }
    val sum = mine.sumOf { (it.price ?: 0.0) * (s.order[it.id] ?: 0) }
    fun money(v: Double, code: String?) = code?.let { c -> runCatching { java.text.NumberFormat.getCurrencyInstance().apply { currency = Currency.getInstance(c) }.format(v) }.getOrNull() }
        ?: java.text.NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }.format(v)
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (mine.isNotEmpty()) {
                Text(t("Your order"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                mine.forEach { i ->
                    val k = s.order[i.id] ?: 0
                    Row { Text("$k × " + (s.translated[i.id]?.substringBefore(" — ") ?: i.name), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                        i.price?.let { Text(java.text.NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }.format(it * k), color = MaterialTheme.colorScheme.onSurface) } }
                }
                Row { Text(t("Total"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(money(sum, cur), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.testTag("menu-total")) }
                if (rate != null && cur != home) Text(money(sum * rate, home), Modifier.fillMaxWidth(), fontSize = 12.sp, color = Handy.palette.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                if (mine.any { it.price == null }) Text(t("Without the dishes that show no price."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
            if (mine.isEmpty() && diets.isEmpty()) Text(t("Tap + on a dish to put it on a card for the waiter, in their language."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            else HSecondaryButton("Card for the waiter", Modifier.fillMaxWidth().testTag("menu-waiter")) { showCard = true }
        }
    }
    if (showCard) WaiterCardDialog(mine.map { it.name to (s.order[it.id] ?: 1) }, diets, s.items.filter { !it.note }.map { it.name }) { showCard = false }
}

/** The card to hold out to the waiter: large, on white, in their language. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaiterCardDialog(order: List<Pair<String, Int>>, diets: Set<Diet>, names: List<String>, done: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("menu", 0) }
    var language by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf(prefs.getString("waiter.extra", "").orEmpty()) }
    val speaker = remember { com.handytools.app.tools.seeread.Speaker(ctx) }
    DisposableEffect(Unit) { onDispose { speaker.shutdown() } }
    LaunchedEffect(Unit) {
        if (language.isEmpty()) language = WaiterCard.language(runCatching {
            LanguageIdentification.getClient().identifyLanguage(names.take(40).joinToString(". ")).await()
        }.getOrNull()?.takeIf { it != "und" })
    }
    val text = WaiterCard.text(order, diets, extra, language.ifEmpty { "en" })
    androidx.compose.material3.AlertDialog(onDismissRequest = { speaker.stop(); done() }, title = { Text(t("For the waiter")) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.Black,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(16.dp).testTag("waiter-card"))
            Text(t("Their language"), fontSize = 12.sp, color = Handy.palette.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WaiterCard.languages.forEach { l -> HChip(Locale(l).getDisplayLanguage(Locale.getDefault()).replaceFirstChar { it.uppercase() }, language == l) { language = l } }
            }
            OutlinedTextField(extra, { extra = it; prefs.edit().putString("waiter.extra", it).apply() }, Modifier.fillMaxWidth(), label = { Text(t("Something else you can't eat, in their words")) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton(if (speaker.speaking) "Stop" else "Say it", Modifier.weight(1f)) { if (speaker.speaking) speaker.stop() else speaker.say(text, Locale(language.ifEmpty { "en" })) }
                HSecondaryButton("Share", Modifier.weight(1f)) { com.handytools.app.tools.Share.text(ctx, text) }
            }
            Text(t("With an allergy, wait for a clear answer before you eat."), fontSize = 12.sp, color = Handy.palette.textSecondary)
        } },
        confirmButton = { TextButton({ speaker.stop(); done() }) { Text(t("Done")) } })
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(text, fontSize = 11.sp, color = color, modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 2.dp))
}

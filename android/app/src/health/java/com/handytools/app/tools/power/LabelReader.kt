package com.handytools.app.tools.power

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.health.HealthTools
import com.handytools.app.tools.builder.PriceDeal
import com.handytools.app.ui.ChipRow
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import com.handytools.app.ui.rememberCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.abs

private fun t(s: String) = I18n.t(s)

/** Price Check's "Decode label": what the words on an ingredients list mean, and the serving-size sum. Food and allergy facts, so it's a health tool. */
object LabelReader {
    // Decode a label

    enum class Kind { CONTAINS, MAY_CONTAIN, ADDITIVE }
    /** [term]: the allergen, or the additive as printed. [said]: the label's own word for the allergen. */
    data class Flag(val term: String, val note: String, val kind: Kind = Kind.ADDITIVE, val said: String = "")
    data class Label(val flags: List<Flag>, val servingNote: String?, val rawText: String, val servings: Int = 0, val calories: Int = 0) {
        val allergens get() = flags.filter { it.kind == Kind.CONTAINS }.map { it.term }
        val traces get() = flags.filter { it.kind == Kind.MAY_CONTAIN }.map { it.term }
        /** The serving note in the phone's language. */
        fun servingLine(fmt: (String, Array<Any>) -> String): String? =
            if (servingNote == null) null else fmt(SERVING, arrayOf(servings, servings * calories, calories))
    }
    const val SERVING = "Heads up: %d servings per container. If you finish it, that's %d calories, not %d."
    const val SAYS = "The label says “%@”."
    const val MAY = "The label says it may contain “%@”."

    /*
     * The iPhone's LabelDecode, same words. They used to be looked for anywhere inside other words, so eggplant was "egg", buckwheat
     * was "wheat", coconut milk was dairy, and sesame, fish, mustard, celery, lupin and sulphites were never looked for.
     */
    private val additives: List<Pair<String, String>> = listOf(
        """high fructose corn syrup|hfcs|glucose-fructose syrup|glucose-fructose""" to "A liquid sweetener — a form of added sugar.",
        """aspartame?|e ?951""" to "Artificial sweetener. It contains phenylalanine.",
        """monosodium glutamate|msg|e ?621""" to "Flavour enhancer (umami).",
        """sodium nitrite|e ?250""" to "Preserves cured meats and keeps them pink.",
        """red 40|allura red|e ?129""" to "Synthetic food dye.",
        """partially hydrogenated""" to "A source of trans fat.",
        """palm oil|huile de palme|palmol|aceite de palma|olio di palma|oleo de palma""" to "A saturated fat from the oil palm.",
        """carrageenan|e ?407""" to "Thickener made from seaweed.",
        """xanthan gum|guar gum|e ?415|e ?412""" to "Common thickener.",
        """natural flavou?rs?|natural flavou?rings?""" to "A catch-all — the exact ingredients aren't named.",
        """maltodextrine?""" to "A starch-based filler or sweetener.",
    )
    private class Allergen(val name: String, words: String, other: String) { val pattern = Regex("\\b(?:$words)\\b|$other", RegexOption.IGNORE_CASE) }
    /** The allergens labels must name: whole words without accents, then Hindi, Japanese and Chinese. */
    private val allergens = listOf(
        Allergen("Gluten", """gluten|wheat|barley|rye|spelt|kamut|triticale|semolina|malt|ble|froment|orge|seigle|epeautre|weizen\w*|gersten?\w*|roggen\w*|dinkel\w*|trigo|cebada|centeno|espelta|frumento|grano|orzo|segale|farro|cevada|centeio""", """गेहूं|गेहूँ|जौ|小麦|大麦|ライ麦|黑麦|麸质|グルテン"""),
        Allergen("Milk", """milk|dairy|whey|caseinates?|caseins?|lactose|butter|cream|cheese|yogh?urt|ghee|lait|lactoserum|beurre|creme|fromage|\w*milch\w*|molke\w*|butter\w*fett|sahne\w*|kase\w*|leche|lactosa|mantequilla|nata|queso|latte|lattosio|burro|panna|formaggio|leite|manteiga|natas|queijo|soro de leite""", """दूध|(?<!豆)乳(?!化|酸)|牛奶|奶粉|黄油|バター|チーズ"""),
        Allergen("Egg", """eggs?|egg ?yolks?|albumen|albumin|(?:oe|œ)ufs?|huevos?|uov[oa]|ovos?|eier|ei|eigelb|vollei\w*|huhnerei\w*""", """अंडा|अंडे|अण्डा|卵|たまご|鸡蛋|蛋黄|蛋清|蛋粉|全蛋"""),
        Allergen("Peanuts", """peanuts?|groundnuts?|arachides?|cacahuetes?|erdnuss\w*|erdnusse\w*|cacahuates?|mani|arachidi|amendoins?|amendoim""", """मूंगफली|落花生|ピーナッツ|花生"""),
        Allergen("Tree nuts", """tree nuts?|nuts?|almonds?|cashews?|hazelnuts?|walnuts?|pecans?|pistachios?|macadamias?|brazil nuts?|amandes?|noisettes?|noix|pistaches?|mandel\w*|haselnuss\w*|haselnusse\w*|walnuss\w*|walnusse\w*|schalenfruchte|pistazien?\w*|almendras?|avellanas?|nueces|nuez|anacardos?|pistachos?|mandorle?|nocciol[ea]|noci|anacardi|pistacchi\w*|amendoas?|avelas?|nozes|noz|caju""", """बादाम|काजू|अखरोट|アーモンド|くるみ|カシュー|ヘーゼルナッツ|杏仁|腰果|核桃|榛子|坚果"""),
        Allergen("Soy", """soy|soya|soybeans?|soja\w*|soia""", """सोया|大豆|黄豆|豆乳|豆奶"""),
        Allergen("Fish", """fish|anchov(?:y|ies)|salmon|tuna|poissons?|fisch\w*|pescado|pesce|peixes?|merluza|thon|saumon""", """मछली|魚|さけ|さば|鱼"""),
        Allergen("Shellfish", """shellfish|crustaceans?|shrimps?|prawns?|crabs?|lobsters?|crayfish|crustaces?|crevettes?|krebstiere?\w*|garnelen?\w*|crustaceos?|gambas?|camaron(?:es)?|crostacei|gamber(?:i|etti)|camarao|camaroes|marisco""", """झींगा|केकड़ा|えび|エビ|かに|カニ|虾|蟹"""),
        Allergen("Molluscs", """mollus[ck]s?|mussels?|oysters?|clams?|scallops?|squid|octopus|mollusques?|moules?|huitres?|weichtiere?\w*|moluscos?|mejillon(?:es)?|calamares|molluschi|cozze|vongole""", """いか|イカ|あわび|软体动物"""),
        Allergen("Sesame", """sesame|tahini|sesam\w*|sesamo|gergelim""", """तिल|ごま|ゴマ|芝麻"""),
        Allergen("Mustard", """mustard|moutarde|senf\w*|mostaza|senape|mostarda""", """सरसों|芥末|マスタード"""),
        Allergen("Celery", """celery|celeriac|celeri|sellerie\w*|apio|sedano|aipo""", """अजवाइन|セロリ|芹菜"""),
        Allergen("Lupin", """lupins?|lupinen?\w*|altramuz|altramuces|lupini|tremocos?""", """羽扇豆"""),
        Allergen("Sulphites", """sul(?:ph|f)ites?|sul(?:ph|f)ur dioxide|metabisul(?:ph|f)ites?|e ?22[0-8]|sulfiten?|schwefeldioxid|anhydride sulfureux|sulfitos?|dioxido de azufre|solfiti|anidride solforosa|dioxido de enxofre""", """亜硫酸|二氧化硫|亚硫酸"""),
    )
    /** Words that hold an allergen's name but aren't it, taken out before looking. */
    private val lookalikes = listOf(
        Regex("""\b(?:coconut|almond|oat|rice|soy|soya|hemp|cashew|hazelnut|plant)[ -]+(?:milk|cream|butter|yogh?urt)\b""", RegexOption.IGNORE_CASE) to "plantdrink",
        Regex("""\b(?:lait|creme) (?:de|d'|d’) ?(?:coco|amandes?|soja|riz|avoine)\b|\b(?:kokos|mandel|hafer|soja|reis)milch\b|\bleche de (?:coco|almendras?|soja|arroz|avena)\b|\blatte di (?:cocco|mandorla|soia|riso|avena)\b|\bleite de (?:coco|amendoas?|soja|arroz|aveia)\b""", RegexOption.IGNORE_CASE) to "plantdrink",
        Regex("""\b(?:cocoa|cacao|shea|peanut|nut|apple|body) butter\b|\bbeurre de (?:cacao|karite)\b|\bmanteca de cacao\b|\bburro di cacao\b|\bmanteiga de cacau\b|\bkakaobutter\b""", RegexOption.IGNORE_CASE) to "plantfat",
        Regex("""\bcream of tartar\b|\bmilk thistle\b|\bmilchsaure\w*\b""", RegexOption.IGNORE_CASE) to "additive",
        Regex("""\bbuck ?wheat\b|\bble noir\b|\bbuchweizen\w*\b|\btrigo sarraceno\b|\bgrano saraceno\b""", RegexOption.IGNORE_CASE) to "buckgrain",
        Regex("""\boyster mushrooms?\b|\bwater chestnuts?\b|\bnoix de (?:coco|muscade)\b|\bnoce moscata\b|\bnuez moscada\b|\bnoz[- ]moscada\b""", RegexOption.IGNORE_CASE) to "plant",
    )
    /** What a plant drink or a nut butter still is: the nut or bean is kept, the "milk" isn't. */
    private val kept = Regex("""\b(almond|soya?|cashew|hazelnut|peanut|amandes?|mandel|soja|almendras?|mandorla|soia|amendoas?|nut)\b|(mandel|soja)milch""", RegexOption.IGNORE_CASE)
    /** "Gluten-free", "sans gluten", "ohne Milch": a promise that it's not in it. */
    private val without = Regex("""\b(\w+)[- ]free\b|\b(?:free from|free of|without|no|sans|ohne|sin|senza|sem) (?:added |lactose et )?(\w+)\b|\b(\w+)frei\b|(?:不含|无)[^,，。;；\s]{1,3}|[^,、。\s]{1,3}(?:不使用|フリー)""", RegexOption.IGNORE_CASE)
    private val mayContain = Regex("""(?:may (?:also )?contain|traces? of|(?:made|produced|packed) (?:in|on) (?:a|an|the same)|peut contenir|traces? (?:de|d'|d’|eventuelles)|kann (?:spuren|auch)|spuren von|puede contener|trazas|puo contenere|tracce|pode conter|vestigios|可能含有|可能含|本品製造工場|同じ工場|含まれる可能性)(?:(?!\b(?:contains|contient|enthalt|contiene|contem|ingredients)\b)[^.。;‖]){0,160}""", RegexOption.IGNORE_CASE)

    private fun fold(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKD).replace(Regex("\\p{Mn}+"), "").lowercase().replace("ß", "ss").replace("œ", "oe")

    /** The text split into what's in it and what it only may contain. */
    private fun split(text: String): Pair<String, String> {
        // A line break is not a space here: "SOY" over "MILK" is two allergens, not soy milk. Hindi, Japanese and Chinese are read as printed.
        var main = fold(text).replace("\n", " ¶ ") + " ‖ " + text.lowercase().filter { it.code > 127 || it == ',' || it == '.' || it == ' ' }
        for ((p, with) in lookalikes) main = p.replace(main) { hit -> (listOf(with) + kept.findAll(hit.value).map { it.value }).joinToString(" ").replace("milch", "") }
        main = without.replace(main, " ")
        return mayContain.replace(main, " ") to mayContain.findAll(main).joinToString(" ") { it.value }
    }

    fun decodeLabel(text: String): Label {
        val low = text.lowercase(); val (main, may) = split(text); val flat = fold(text).replace("\n", " ")
        val sure = ArrayList<Flag>(); val maybe = ArrayList<Flag>()
        for (a in allergens) {
            val hit = a.pattern.find(main)?.value?.trim()
            if (hit != null) sure += Flag(a.name, SAYS, Kind.CONTAINS, hit) else a.pattern.find(may)?.value?.trim()?.let { maybe += Flag(a.name, MAY, Kind.MAY_CONTAIN, it) }
        }
        val other = additives.mapNotNull { (terms, note) -> Regex("\\b(?:$terms)\\b").find(flat)?.let { Flag(it.value, note) } }
        val sv = servingNumbers(low)
        return Label(sure + maybe + other, sv?.let { String.format(java.util.Locale.US, SERVING, it.first, it.first * it.second, it.second) }, text, sv?.first ?: 0, sv?.second ?: 0)
    }

    /** "6 servings per container" + "150 calories per serving" → the number people actually eat. */
    private fun servingNumbers(low: String): Pair<Int, Int>? {
        fun num(p: String) = Regex(p).find(low)?.groupValues?.get(1)?.toDoubleOrNull()
        val s = num("""(\d+(?:\.\d+)?)\s*servings?\s*per\s*container""") ?: return null
        val c = num("""(\d+(?:\.\d+)?)\s*(?:cal|calories)""") ?: return null
        if (s <= 1) return null
        return s.toInt() to c.toInt()
    }
}

@Composable
internal fun LabelPanel() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<LabelReader.Label?>(null) }
    var showText by remember { mutableStateOf(false) }
    fun decode(uri: Uri?) {
        if (uri == null) return
        busy = true; result = null
        scope.launch { result = LabelReader.decodeLabel(readPhoto(ctx, uri) ?: ""); busy = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { decode(it) }
    val camera = rememberCamera { decode(it) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Take a photo", Modifier.weight(1f).testTag("label-camera"), enabled = !busy) { camera() }
            HSecondaryButton("From Photos", Modifier.weight(1f), enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        if (busy) WorkProgress("Reading the label…")
        val r = result
        if (r != null) {
            r.servingLine { f, a -> I18n.fmt(f, *a) }?.let { n -> HCard(Modifier.fillMaxWidth()) { Text("⚠️ " + n, Modifier.padding(12.dp).testTag("label-serving"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface) } }
            if (r.flags.isEmpty()) Text(t(if (r.rawText.isBlank()) "Couldn't read that — try a straight, well-lit shot of the ingredients list." else "Nothing on our watch-list stood out. Here's what we read below."),
                fontSize = 13.sp, color = Handy.palette.textSecondary)
            else {
                Text(t("On this label"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                r.flags.forEach { f ->
                    HCard(Modifier.fillMaxWidth().testTag("label-flag")) {
                        Column(Modifier.padding(10.dp)) {
                            Text(when (f.kind) {
                                LabelReader.Kind.CONTAINS -> t("Contains") + ": " + t(f.term); LabelReader.Kind.MAY_CONTAIN -> t("May contain") + ": " + t(f.term)
                                else -> f.term.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                            }, color = MaterialTheme.colorScheme.onSurface)
                            Text(if (f.said.isEmpty()) t(f.note) else I18n.fmt(f.note, f.said), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                }
            }
            Text(t("Guidance, not medical advice. Always check the label itself for allergens."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            if (r.rawText.isNotBlank()) {
                TextButton({ showText = !showText }) { Text(t("Text we read") + if (showText) " ▲" else " ▼", color = HandyColors.Accent) }
                if (showText) Text(r.rawText, fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
        } else if (!busy) Text(t("Confused by an ingredients list? Snap it and get a plain-language read of the additives, allergens and the serving-size math."),
            fontSize = 13.sp, color = Handy.palette.textSecondary)
    }
}

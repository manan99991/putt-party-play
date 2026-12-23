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

    data class Flag(val term: String, val note: String)
    data class Label(val flags: List<Flag>, val servingNote: String?, val rawText: String, val servings: Int = 0, val calories: Int = 0) {
        /** The serving note in the phone's language. */
        fun servingLine(fmt: (String, Array<Any>) -> String): String? =
            if (servingNote == null) null else fmt(SERVING, arrayOf(servings, servings * calories, calories))
    }
    const val SERVING = "Heads up: %d servings per container. If you finish it, that's %d calories, not %d."

    /** A small, plain-language dictionary of things people actually wonder about on a label. */
    private val dictionary: List<Pair<List<String>, String>> = listOf(
        listOf("high fructose corn syrup", "hfcs") to "A cheap liquid sweetener — a form of added sugar.",
        listOf("aspartame") to "Artificial sweetener; avoid if you have PKU.",
        listOf("monosodium glutamate", "msg", "e621") to "Flavour enhancer (umami). Safe for most people.",
        listOf("sodium nitrite", "e250") to "Preserves cured meats and keeps them pink; limit for heart health.",
        listOf("red 40", "allura red", "e129") to "Synthetic food dye; some parents limit it for kids.",
        listOf("partially hydrogenated") to "Source of trans fat — the kind to avoid.",
        listOf("palm oil") to "Saturated fat; also an environmental concern for some shoppers.",
        listOf("carrageenan") to "Thickener from seaweed; a few people find it hard on digestion.",
        listOf("xanthan gum", "guar gum") to "Common thickener; generally well tolerated.",
        listOf("natural flavors", "natural flavours") to "A catch-all — the exact ingredients aren't disclosed.",
        listOf("maltodextrin") to "A starch-based filler/sweetener with a high glycaemic index.",
        listOf("soy", "soya") to "Common allergen.",
        listOf("milk", "whey", "casein", "lactose") to "Contains dairy — an allergen and not vegan.",
        listOf("wheat", "gluten", "barley", "rye") to "Contains gluten.",
        listOf("peanut", "tree nut", "almond", "cashew", "hazelnut") to "Nut allergen.",
        listOf("egg", "albumen") to "Contains egg — an allergen.",
        listOf("shellfish", "crustacean", "shrimp", "crab") to "Shellfish allergen.",
    )

    fun decodeLabel(text: String): Label {
        val low = text.lowercase()
        val flags = dictionary.mapNotNull { (terms, note) -> terms.firstOrNull { low.contains(it) }?.let { Flag(it, note) } }
        val sv = servingNumbers(low)
        return Label(flags, sv?.let { String.format(java.util.Locale.US, SERVING, it.first, it.first * it.second, it.second) }, text, sv?.first ?: 0, sv?.second ?: 0)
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
                            Text(f.term.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }, color = MaterialTheme.colorScheme.onSurface)
                            Text(t(f.note), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        }
                    }
                }
                Text(t("Guidance, not medical advice. Always check the label itself for allergens."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
            if (r.rawText.isNotBlank()) {
                TextButton({ showText = !showText }) { Text(t("Text we read") + if (showText) " ▲" else " ▼", color = HandyColors.Accent) }
                if (showText) Text(r.rawText, fontSize = 12.sp, color = Handy.palette.textSecondary)
            }
        } else if (!busy) Text(t("Confused by an ingredients list? Snap it and get a plain-language read of the additives, allergens and the serving-size math."),
            fontSize = 13.sp, color = Handy.palette.textSecondary)
    }
}

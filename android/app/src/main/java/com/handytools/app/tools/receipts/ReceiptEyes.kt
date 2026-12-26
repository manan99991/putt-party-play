package com.handytools.app.tools.receipts

import android.graphics.Bitmap
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text as Words
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n

/**
 * One way to read a receipt's photo, for every tool that does. The usual reader only knows Latin letters: "合計 ¥2,937" and "कुल राशि" came out
 * as nothing. When it finds amounts and no word for their sum, the readers for Hindi, Japanese and Chinese get a look, the app's own language first.
 */
object ReceiptEyes {
    /** The pure part: whether what was read has amounts that no word explains. */
    fun unfinished(t: String): Boolean = ReceiptMoney.unnamed(t)

    /** Waits for the reader: never on the main thread. */
    fun read(b: Bitmap): Words {
        val own = I18n.lang.takeIf { it in setOf("hi", "ja", "zh") }
        val first = look(b, own ?: "")
        val said = ReceiptRows.text(first)
        if (!unfinished(said) && !(own != null && said.isBlank())) return first
        val india = PaperPlace.of(said).currency == "INR"
        for (s in (if (india) listOf("hi", "ja", "zh") else listOf("ja", "zh", "hi")).filter { it != own }) {
            val t = runCatching { look(b, s) }.getOrNull() ?: continue; val w = ReceiptRows.text(t)
            if (!ReceiptMoney.totalWord(w)) continue
            // Chinese read by the Japanese reader keeps the sums and spoils the words: without kana it's the Chinese one's to read.
            if (s == "ja" && w.none { it in '\u3041'..'\u30FF' }) runCatching { look(b, "zh") }.getOrNull()?.takeIf { ReceiptMoney.totalWord(ReceiptRows.text(it)) }?.let { return it }
            return t
        }
        return if (own != null) runCatching { look(b, "") }.getOrDefault(first) else first
    }
    /** The usual reader, started once for the whole app: starting it costs as much as reading a photo. */
    private val latin by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    /** Waits until it has started. */
    fun wake() { look(Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888), "") }
    private fun look(b: Bitmap, script: String): Words {
        if (script.isEmpty()) return Tasks.await(latin.process(InputImage.fromBitmap(b, 0)))
        val r = TextRecognition.getClient(when (script) { "ja" -> JapaneseTextRecognizerOptions.Builder().build(); "zh" -> ChineseTextRecognizerOptions.Builder().build(); else -> DevanagariTextRecognizerOptions.Builder().build() })
        return try { Tasks.await(r.process(InputImage.fromBitmap(b, 0))) } finally { r.close() }
    }
}

/** In place of a day that couldn't be read. Today's is never put in for it. [onDay] opens the calendar to choose it. */
@Composable
fun CheckDate(show: Boolean, onDay: ((java.time.LocalDate) -> Unit)? = null) {
    if (!show) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("⚠ " + I18n.t("Check the date"), Modifier.weight(1f, fill = false).padding(vertical = 2.dp).testTag("check-date"), color = Color(0xFFF5A623), fontSize = 13.sp)
        onDay?.let { put -> com.handytools.app.ui.HTextButton(I18n.t("Choose the date"), Modifier.testTag("choose-date")) { pickDay(ctx, null, put) } }
    }
}
fun pickDay(ctx: android.content.Context, from: java.time.LocalDate?, put: (java.time.LocalDate) -> Unit) {
    val d = from ?: java.time.LocalDate.now()
    android.app.DatePickerDialog(ctx, { _, y, m, day -> put(java.time.LocalDate.of(y, m + 1, day)) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
}

/** Beside a total nothing else on the receipt agrees with. With [onRight] it's held back until the person says it's right, or changes it. */
@Composable
fun CheckTotal(show: Boolean, right: Boolean = false, onRight: ((Boolean) -> Unit)? = null) {
    if (show) Row(verticalAlignment = Alignment.CenterVertically) {
        Text("⚠ " + I18n.t("Check this total"), Modifier.weight(1f, fill = false).padding(vertical = 2.dp).testTag("check-total"), color = Color(0xFFF5A623), fontSize = 13.sp)
        onRight?.let { Checkbox(right, it, Modifier.testTag("check-right")); Text(I18n.t("It's right"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface) }
    }
}

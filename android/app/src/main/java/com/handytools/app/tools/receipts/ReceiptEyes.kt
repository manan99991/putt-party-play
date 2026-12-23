package com.handytools.app.tools.receipts

import android.graphics.Bitmap
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
    fun unfinished(t: String): Boolean = ReceiptRules.amounts(ReceiptMoney.plain(t)) >= 2 && !ReceiptMoney.totalWord(t)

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
    private fun look(b: Bitmap, script: String): Words {
        val r = TextRecognition.getClient(when (script) { "hi" -> DevanagariTextRecognizerOptions.Builder().build(); "ja" -> JapaneseTextRecognizerOptions.Builder().build(); "zh" -> ChineseTextRecognizerOptions.Builder().build(); else -> TextRecognizerOptions.DEFAULT_OPTIONS })
        return try { Tasks.await(r.process(InputImage.fromBitmap(b, 0))) } finally { r.close() }
    }
}

/** Beside a total nothing else on the receipt agrees with. */
@Composable
fun CheckTotal(show: Boolean) { if (show) Text("⚠ " + I18n.t("Check this total"), Modifier.padding(vertical = 2.dp).testTag("check-total"), color = Color(0xFFF5A623), fontSize = 13.sp) }

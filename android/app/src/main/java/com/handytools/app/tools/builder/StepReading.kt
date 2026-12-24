package com.handytools.app.tools.builder

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.handytools.app.tools.receipts.ReceiptEyes
import com.handytools.app.tools.receipts.ReceiptRows
import com.handytools.app.tools.receipts.ReceiptRules
import com.handytools.app.tools.scancsv.DataGrab
import com.handytools.app.tools.scancsv.photoText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A step reads the way the tool for that job reads (24 Dec: "photo of a table to a spreadsheet" put prices under Qty while Copy a table had it right,
 * because the step read the photo as a receipt). What the words are for is known from the steps after it, so it's settled before the run.
 */
object StepReading {
    private const val FOR = "for"
    private val READS = setOf(Block.READ_TEXT, Block.PDF_TEXT)

    /** Step [i] as it runs in its tool: a reading step knows what its words are for. Pure. */
    fun ready(steps: List<Step>, i: Int): Step {
        val s = steps[i]; if (s.block !in READS) return s
        val after = steps.drop(i + 1).map { it.block }
        val use = when {
            Block.MAKE_TABLE in after || Block.ADD_TO_LIST in after && Block.EXPENSE_ROW !in after && Block.PULL_RECEIPT !in after -> "table"
            Block.PRICE_COMPARE in after -> "prices"
            Block.BUSINESS_CARD in after || Block.CONTACT_QR in after -> "card"
            else -> return s
        }
        return s.copy(settings = s.settings + (FOR to use))
    }

    /** The words of a photo, read by the tool whose job it is. */
    suspend fun photo(step: Step, bmp: Bitmap): String = withContext(Dispatchers.IO) {
        val clear = ReceiptRows.readable(bmp)
        when (step.settings[FOR]) {
            "table" -> photoText(bmp)
            "prices" -> com.handytools.app.tools.ReadingOrder.of(clear)
            "card" -> com.handytools.app.tools.cards.cardsIn(clear).firstOrNull()?.second.orEmpty()
            // A paper's amounts belong to the line they stand on; two receipts in one photo come one after the other.
            else -> ReceiptRows.papers(ReceiptEyes.read(clear)).joinToString("\n")
        }.trim().let { if (thin(it)) other(clear, it) else it }
    }

    /** Next to nothing came out: it may be in letters the usual reader doesn't know, which Translate and the menu reader try as well. */
    fun thin(t: String) = t.count { it.isLetterOrDigit() } < 20 || t.any { it.code > 0x2E80 }
    private suspend fun other(b: Bitmap, had: String): String {
        var best = had
        for (o in listOf(DevanagariTextRecognizerOptions.Builder().build(), ChineseTextRecognizerOptions.Builder().build(), JapaneseTextRecognizerOptions.Builder().build(), KoreanTextRecognizerOptions.Builder().build())) {
            val r = TextRecognition.getClient(o)
            val t = try { com.handytools.app.tools.ReadingOrder.of(r.process(InputImage.fromBitmap(b, 0)).await()).trim() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { "" } finally { r.close() }
            if (t.count { it.isLetterOrDigit() } > best.count { it.isLetterOrDigit() } * 1.15) best = t
        }
        return best
    }

    /** The words of a PDF as PDF to photos or text gives them: a page with typed words as they are, a scanned one read; its tables by their columns. */
    suspend fun pdf(ctx: Context, step: Step, src: File): String {
        if (step.settings[FOR] == "table") com.handytools.app.tools.pdf.PdfConvert.tables(src, pages(src)).let { if (it.isNotEmpty()) return DataGrab.tabs(it) }
        return com.handytools.app.tools.pdf.PdfConvert.text(ctx, src, pages(src)).trim()
    }
    private fun pages(src: File) = (0 until com.handytools.app.tools.pdf.PdfCore.pageCount(src).coerceAtMost(150)).toList()

    /** The sheet Copy a table makes of these words: a receipt's rows, a table's own, or typed lines split where they split. */
    fun sheet(text: String): String {
        if ('\t' in text) return DataGrab.tableCSV(DataGrab.tableRows(text).first)
        if (DataGrab.detect(text) == DataGrab.Kind.RECEIPT) ReceiptRules.read(text).let { r -> if (r.items.isNotEmpty()) return DataGrab.tableCSV(DataGrab.receiptRows(r.items, r.subtotal, r.tax, r.tip, r.total)) }
        return TextTidy.tableCsv(text)
    }
}

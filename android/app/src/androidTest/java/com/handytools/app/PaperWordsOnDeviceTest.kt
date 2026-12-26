package com.handytools.app

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.receipts.ReceiptRows
import org.junit.Test
import org.junit.runner.RunWith

/** What the phone's reader makes of the receipts in assets/receipts, written to the log: the rules are worked out on these words. */
@RunWith(AndroidJUnit4::class)
class PaperWordsOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    @Test fun words() {
        fun say(n: String, how: String, t: String) = android.util.Log.i("NEWWORK", "NEWWORK| WORDS $n $how: " + t.replace("\n", "⏎"))
        val eyes = listOf<Pair<String, TextRecognizerOptionsInterface>>("latin" to TextRecognizerOptions.DEFAULT_OPTIONS, "hi" to DevanagariTextRecognizerOptions.Builder().build(), "ja" to JapaneseTextRecognizerOptions.Builder().build(), "zh" to ChineseTextRecognizerOptions.Builder().build())
            .map { it.first to TextRecognition.getClient(it.second) }
        for (n in inst.context.assets.list("receipts")!!.filter { it.contains('_') || it == "blurry.jpg" }.sorted()) {
            val b = inst.context.assets.open("receipts/$n").use { BitmapFactory.decodeStream(it) }
            for ((name, r) in eyes) if (name == "latin" || n.startsWith("in_h") || n.startsWith("jp") || n.startsWith("cn")) {
                val t0 = System.currentTimeMillis(); val t = Tasks.await(r.process(InputImage.fromBitmap(b, 0))); val ms = System.currentTimeMillis() - t0
                val lines = t.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null && it.text.isNotBlank() }
                say(n, "$name plain ${ms}ms", t.text)
                say(n, "$name bits", ReceiptRows.bits(lines).joinToString("¦") { "%.0f,%.0f,%.0f,%s".format(java.util.Locale.US, it.x, it.y, it.height, it.text) })
                say(n, "$name sure", lines.joinToString("¦") { "%.2f/%.2f %s".format(java.util.Locale.US, it.confidence, it.elements.flatMap { e -> e.symbols }.minOfOrNull { s -> s.confidence } ?: -1f, it.text) })
                Thread.sleep(150)
            }
        }
    }
}

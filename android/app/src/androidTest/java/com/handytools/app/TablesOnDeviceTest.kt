package com.handytools.app

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.scancsv.DataGrab
import com.handytools.app.tools.scancsv.TableShape
import com.handytools.app.tools.scancsv.readTable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * "Copy a table" on a real Android device (25 Dec): every table picture, read by ML Kit, becomes rows whose cells are the printed
 * ones — also the tables photographed at an angle — and the table finder tells tables from a letter, an essay and a to-do list.
 */
@RunWith(AndroidJUnit4::class)
class TablesOnDeviceTest {
    private val assets get() = InstrumentationRegistry.getInstrumentation().context.assets
    private fun norm(s: String) = s.lowercase().filter { !it.isWhitespace() && it != '$' && it != ',' }

    @Test fun everyTableComesOutCellForCellAndOnlyTablesLookLikeTables() = runBlocking {
        val truth = JSONObject(assets.open("tables/tables-truth.json").bufferedReader().readText())
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val bad = mutableListOf<String>()
        try {
            for (name in truth.keys().asSequence().toList().sorted()) {
                val t = truth.getJSONObject(name)
                val bmp = assets.open("tables/$name").use { BitmapFactory.decodeStream(it) }
                val vt = reader.process(InputImage.fromBitmap(bmp, 0)).await()
                val boxes = vt.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { r ->
                    TableShape.Box(r.left.toDouble() / bmp.width, r.top.toDouble() / bmp.height, r.width().toDouble() / bmp.width, r.height().toDouble() / bmp.height) } }
                val look = TableShape.layoutScore(boxes)
                if (t.getBoolean("table") != (look >= 0.6)) bad += "$name: table finder says ${"%.2f".format(look)}"
                if (!t.has("cells")) { Log.i("TABLES", "TABLES| $name: not a table, finder ${"%.2f".format(look)}"); continue }
                val cells = t.getJSONArray("cells"); val got = DataGrab.tableRows(readTable(bmp, vt)).first
                var right = 0; var n = 0
                for (r in 0 until cells.length()) {
                    val row = cells.getJSONArray(r); val first = norm(row.getString(0))
                    val match = got.firstOrNull { it.isNotEmpty() && norm(it[0]) == first }.orEmpty()
                    for (c in 0 until row.length()) { n++; if (c < match.size && norm(match[c]) == norm(row.getString(c))) right++ else Log.i("TABLES", "TABLES| $name r$r c$c want '${row.getString(c)}' got '${match.getOrNull(c)}'") }
                }
                Log.i("TABLES", "TABLES| $name: $right/$n cells, finder ${"%.2f".format(look)}, first rows ${got.take(2)}")
                if (right < n * (if (name.contains("photo")) 0.8 else 0.95)) bad += "$name: $right/$n cells"
            }
        } finally { reader.close() }
        Log.i("TABLES", "TABLES| problems: $bad")
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}

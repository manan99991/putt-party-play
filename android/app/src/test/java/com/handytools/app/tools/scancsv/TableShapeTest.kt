package com.handytools.app.tools.scancsv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin

/** The table finder (25 Dec): the same cases as the iPhone's MomentTableRuleTests, on the same rule. */
class TableShapeTest {
    private fun box(x: Double, y: Double, w: Double = 0.12, h: Double = 0.025) = TableShape.Box(x, y, w, h)

    @Test fun rowsAndColumnsAreATableAndALetterOrAReceiptIsNot() {
        val grid = (0 until 6).flatMap { r -> listOf(0.08, 0.32, 0.55, 0.78).map { box(it, 0.1 + r * 0.06) } }
        assertEquals(1.0, TableShape.layoutScore(grid), 0.01)
        assertEquals(0.0, TableShape.layoutScore((0 until 14).map { box(0.08, 0.1 + it * 0.05, 0.8) }), 0.0)
        val receipt = (0 until 8).flatMap { r -> listOf(box(0.1, 0.1 + r * 0.05, 0.3), box(0.7, 0.1 + r * 0.05, 0.1)) }
        assertTrue(TableShape.layoutScore(receipt) < 0.6)
        val a = atan(0.06)
        val leaning = grid.map { r -> val cx = r.midX - 0.5; val cy = r.midY - 0.5
            TableShape.Box(cx * cos(a) - cy * sin(a) + 0.5 - r.w / 2, cx * sin(a) + cy * cos(a) + 0.5 - r.h / 2, r.w, r.h) }
        assertEquals(0.06, TableShape.lean(leaning), 0.012)
        assertEquals(1.0, TableShape.layoutScore(leaning), 0.01)
    }

    @Test fun ruledLinesAreFoundButAnEdgeIsNot() {
        val w = 120; val h = 90
        val px = IntArray(w * h) { 240 }
        for (y in listOf(10, 30, 50, 70)) for (x in 5 until 115) px[y * w + x] = 60
        for (x in listOf(5, 60, 114)) for (y in 10..70) px[y * w + x] = 60
        assertEquals(TableShape.Lines(4, 3), TableShape.ruledLines(px, w, h))
        assertEquals(1.0, TableShape.gridScore(TableShape.ruledLines(px, w, h)), 0.0)
        assertEquals(TableShape.Lines(0, 0), TableShape.ruledLines(IntArray(w * h) { if (it / w < 45) 220 else 70 }, w, h))
        assertEquals(0.0, TableShape.score(emptyList(), TableShape.Lines(6, 6)), 0.0)
    }

    @Test fun aCellNotReadStaysInItsPlaceAndIsAskedForAgain() {
        fun w(t: String, x: Double, y: Double) = TableShape.Word(t, x, y, 60.0, 30.0)
        val words = listOf("Team" to 40.0, "P" to 300.0, "W" to 400.0, "D" to 500.0, "Pts" to 700.0).map { w(it.first, it.second, 100.0) } +
            (1..5).flatMap { r -> listOf("T$r" to 40.0, "10" to 300.0, "$r" to 400.0, "2" to 500.0, "1" to 600.0, "${r * 3}" to 700.0).map { w(it.first, it.second, 100.0 + r * 60) } }
        val g = TableShape.layout(words)
        assertEquals(listOf("Team", "P", "W", "D", "", "Pts"), g.rows[0])
        assertEquals(listOf(0 to 4), TableShape.missed(g))
    }
}

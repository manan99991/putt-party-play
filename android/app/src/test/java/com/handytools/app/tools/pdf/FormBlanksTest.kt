package com.handytools.app.tools.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which printed lines ask for an answer, and where it goes. */
class FormBlanksTest {
    private fun line(t: String, x: Float, y: Float, r: Float) = OcrLine(t, NRect(x, y, r, y + 0.02f))
    @Test fun labelsWithALineOrNothingAfterThemAreBlanks() {
        val b = FormBlanks.find(listOf(line("First name: ______________", 0.1f, 0.1f, 0.6f), line("Last name:", 0.1f, 0.2f, 0.22f), line("Email: _______ Phone: ______", 0.1f, 0.3f, 0.8f),
            line("City ........", 0.1f, 0.4f, 0.5f), line("Fee: 20 dollars", 0.1f, 0.5f, 0.3f), line("Signature: ________", 0.1f, 0.6f, 0.5f), line("Please fill in every line and return it to the office.", 0.1f, 0.7f, 0.8f)))
        assertEquals(listOf("First name", "Last name", "Email", "Phone", "City"), b.map { it.label })
        assertEquals("up to the margin", 0.94f, b[1].box.r, 0.001f); assertTrue(b[2].box.r < b[3].box.l)
    }
    @Test fun aDrawnLineSaysWhereItIs() {
        // The reader saw only the words; the lines were measured.
        val b = FormBlanks.find(listOf(line("Name:", 0.1f, 0.1f, 0.17f), line("Date:", 0.6f, 0.1f, 0.66f)), rules = listOf(NRect(0.2f, 0.118f, 0.5f, 0.12f), NRect(0.7f, 0.118f, 0.9f, 0.12f)))
        assertEquals(listOf(0.204f, 0.704f), b.map { it.box.l }); assertEquals(listOf(0.5f, 0.9f), b.map { it.box.r })
    }
    @Test fun blanksAreAskedInTheOrderTheyStand() {
        fun b(n: String, x: Float, y: Float) = FormBlanks.Blank(n, 0, NRect(x, y, x + 0.2f, y + 0.02f))
        assertEquals(listOf("Name", "Email", "Phone", "City"), FormBlanks.inOrder(listOf(b("Name", 0.1f, 0.1f), b("City", 0.1f, 0.3f), b("Phone", 0.6f, 0.199f), b("Email", 0.1f, 0.201f))).map { it.label })
    }
    @Test fun thinLinesAreFoundAndPicturesAreNot() {
        val w = 400; val h = 200; val g = IntArray(w * h) { 255 }
        for (x in 50..300) { g[80 * w + x] = 0; g[81 * w + x] = 20 }          // a line
        for (y in 120..170) for (x in 50..300) g[y * w + x] = 0                // a black box
        for (x in 10..20) g[30 * w + x] = 0                                    // a letter's foot
        val r = FormBlanks.drawnLines(g, w, h).single(); assertEquals(50f / w, r.l, 0.001f); assertEquals(300f / w, r.r, 0.001f); assertEquals(0.4f, r.t, 0.001f)
    }
}

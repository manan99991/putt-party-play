package com.handytools.app.tools.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Protect a PDF's rules (the iPhone's PDFProtectView plan, ready and strong password). */
class PdfSecureRulesTest {
    private val P = PdfSecureRules

    @Test fun thePlanSaysExactlyWhatTheFileWillDo() {
        val all = P.current(PdfSecureRules.Protection(watermark = "DRAFT", recipient = "Priya", allowPrinting = false, allowCopying = false, burnIn = true), useMark = true, useLock = true, password = "pass1")
        assertEquals(listOf("Watermark burned in", "Password to open", "No printing", "No copying", "Hidden details removed"), P.plan(all))
        val off = P.current(PdfSecureRules.Protection(watermark = "DRAFT"), useMark = false, useLock = false, password = "x")
        assertTrue("nothing on: nothing to do", P.plan(off).isEmpty())
        assertEquals("", off.openPassword); assertEquals("", off.watermark)
        assertEquals(listOf("Watermark on every page", "Hidden details removed"), P.plan(PdfSecureRules.Protection(watermark = "", recipient = "Sam")))
    }

    @Test fun aLockNeedsTwoMatchingPasswords() {
        val p = PdfSecureRules.Protection()
        assertFalse(P.ready(P.current(p, true, true, "abc"), true, "abc", "abc"))
        assertFalse(P.ready(P.current(p, true, true, "abcd"), true, "abcd", "abce"))
        assertTrue(P.ready(P.current(p, true, true, "abcd"), true, "abcd", "abcd"))
        assertTrue("watermark alone is enough", P.ready(P.current(p, true, false, ""), false, "", ""))
        val restrictOnly = PdfSecureRules.Protection(watermark = "", allowPrinting = false)
        assertTrue(restrictOnly.encrypts && restrictOnly.restricts)
        assertTrue(P.ready(P.current(restrictOnly, false, false, ""), false, "", ""))
    }

    @Test fun aStrongPasswordIsFourWordsAndFourDigits() {
        val seen = mutableSetOf<String>()
        repeat(200) {
            val pw = P.strongPassword()
            assertTrue(pw, Regex("""([A-Z][a-z]+-){4}\d{4}""").matches(pw))
            seen += pw
        }
        assertTrue("no repeats in 200", seen.size == 200)
        assertEquals(64, P.words.toSet().size)
        assertEquals("Strong", P.strength(P.strongPassword()))
    }

    @Test fun theTraceLineNamesWhoseCopyItIs() {
        val d = java.time.LocalDate.of(2026, 11, 20)
        assertEquals("For Priya · Nov 20, 2026", P.traceLine("  Priya ", d, "For", java.util.Locale.US))
        assertEquals("", P.traceLine("   ", d))
    }
}

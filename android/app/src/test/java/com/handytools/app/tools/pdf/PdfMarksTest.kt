package com.handytools.app.tools.pdf

import com.handytools.app.ui.WorkClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sign, Redact, Fill a Form, Mark up and Make Searchable on Android: the same reading rules as the iPhone's tests. */
class PdfMarksTest {
    private fun line(t: String, l: Float, top: Float, r: Float, b: Float) = OcrLine(t, NRect(l, top, r, b))

    @Test fun marksLandWhereTheyWereSeenOnATurnedPage() {
        // A Letter page (612 x 792) shown upright: the shown top-left corner is the page's top-left.
        val m0 = PageMath.shownToUser(0f, 0f, 612f, 792f, 0)
        assertEquals(0f to 792f, PageMath.apply(m0, 0f, 792f))
        // Turned a quarter (shown 792 wide, 612 tall): the shown bottom-left is the page's own bottom-left (0,0)…
        val m90 = PageMath.shownToUser(0f, 0f, 612f, 792f, 90)
        assertEquals(612f to 0f, PageMath.apply(m90, 0f, 0f))
        // …and the shown top-left is the page's own bottom-left after the turn.
        assertEquals(0f to 0f, PageMath.apply(m90, 0f, 612f))
        assertEquals(792f to 612f, PageMath.shownSize(612f, 792f, 90))
        assertEquals(612f to 792f, PageMath.shownSize(612f, 792f, -360))
        val m180 = PageMath.shownToUser(0f, 0f, 612f, 792f, 180)
        assertEquals(612f to 792f, PageMath.apply(m180, 0f, 0f))
        val m270 = PageMath.shownToUser(10f, 20f, 622f, 812f, 270)
        assertEquals(10f to 812f, PageMath.apply(m270, 0f, 0f))
        // A box at the top of the shown page sits at the top in shown points (origin bottom-left).
        val p = PageMath.toShownPoints(NRect(0.1f, 0f, 0.5f, 0.1f), 600f, 800f)
        assertEquals(60f, p[0], 0.01f); assertEquals(720f, p[1], 0.01f); assertEquals(240f, p[2], 0.01f); assertEquals(80f, p[3], 0.01f)
    }

    @Test fun signatureAndDateLinesAreFound() {
        val spots = SignSpots.find(listOf(
            line("Tenancy agreement", 0.1f, 0.05f, 0.5f, 0.08f),
            line("Signature:", 0.1f, 0.80f, 0.25f, 0.83f),
            line("Date:", 0.1f, 0.86f, 0.17f, 0.89f),
            line("Sign here", 0.7f, 0.9f, 0.95f, 0.93f),
        ))
        assertEquals(3, spots.size)
        val sig = spots.first { it.kind == SignSpots.Kind.SIGNATURE && it.cy < 0.85f }
        assertTrue("written after the label", sig.cx > 0.25f)
        assertEquals(0.28f, sig.width, 0.001f)
        assertTrue(spots.any { it.kind == SignSpots.Kind.DATE })
        // "Sign here" at the right edge has no room after it: the signature goes just above the label.
        val right = spots.first { it.kind == SignSpots.Kind.SIGNATURE && it.cy > 0.85f || it.cy < 0.9f && it.cx > 0.7f }
        assertTrue(right.cy < 0.9f)
        // A heading that only mentions signing isn't a place to sign.
        assertTrue(SignSpots.find(listOf(line("Date of signature and date of birth are both required here", 0f, 0f, 1f, 0.03f))).none { it.kind == SignSpots.Kind.SIGNATURE })
    }

    @Test fun personalDetailsAreBoxedAndOrdinaryWordsAreNot() {
        assertTrue(RedactFinder.looksPersonal("Card 4111 1111 1111 1111"))
        assertTrue(RedactFinder.looksPersonal("alex@example.com"))
        assertTrue(RedactFinder.looksPersonal("Call 0207 946 0958"))
        assertTrue(RedactFinder.looksPersonal("AB12 CDE"))
        assertFalse(RedactFinder.looksPersonal("Thank you for your order"))
        assertFalse(RedactFinder.looksPersonal("Page 2"))
        val boxes = RedactFinder.find(listOf(
            line("Dear Jordan,", 0.1f, 0.1f, 0.3f, 0.12f),
            line("Account number: GB29NWBK60161331926819", 0.1f, 0.2f, 0.8f, 0.22f),
            line("14 Maple Avenue", 0.1f, 0.3f, 0.4f, 0.32f),
            line("Thanks for banking with us", 0.1f, 0.4f, 0.6f, 0.42f),
        ))
        assertEquals(2, boxes.size)
        assertTrue("a touch bigger than the words", boxes[0].l < 0.1f && boxes[0].r > 0.8f)
    }

    /** 23 Dec: the rent clause went black and the tenant's name stayed. */
    @Test fun onlyTheDetailIsBoxedNotTheSentence() {
        fun worded(t: String, y: Float): OcrLine { var x = 0.1f; val ws = t.split(' ').map { w -> val b = NRect(x, y, x + w.length * 0.01f, y + 0.02f); x += (w.length + 1) * 0.01f; w to b }; return OcrLine(t, NRect(0.1f, y, x, y + 0.02f), ws) }
        val page = listOf(worded("This agreement is made on December 1, 2026 between Sam Taylor (tenant) and Lakeview Homes LLC", 0.1f), worded("The monthly rent is $1201.00, payable on the first day of each month of 2026 and 2027", 0.2f),
            worded("Tenant phone: (630) 555-0188 at any time", 0.3f), worded("Social security number 123-45-6789 is held on file", 0.4f), worded("Signed by Sam Taylor", 0.5f), worded("The policy applies within 30 days", 0.6f))
        val b = RedactFinder.find(page); fun at(y: Float) = b.filter { kotlin.math.abs(it.cy - y - 0.01f) < 0.02f }
        assertEquals("the name", 1, at(0.1f).size); assertTrue("not the sentence", at(0.1f)[0].width < 0.2f); assertEquals("the rent stays", 0, at(0.2f).size)
        assertTrue(at(0.3f).single().width < 0.2f); assertTrue(at(0.4f).single().width < 0.2f); assertEquals("and wherever the name comes again", 1, at(0.5f).size); assertEquals(0, at(0.6f).size)
        assertEquals(listOf("sam", "taylor"), RedactFinder.hiddenWords(page.take(1), b))
    }

    @Test fun redactionIsProvedByTheFilesOwnWords() {
        val lines = listOf(line("Card 4111 1111 1111 1111", 0.1f, 0.2f, 0.6f, 0.22f), line("Visible footer", 0.1f, 0.9f, 0.4f, 0.92f))
        val hidden = RedactFinder.hiddenWords(lines, listOf(NRect(0.09f, 0.19f, 0.61f, 0.23f)))
        assertEquals(listOf("1111", "4111", "card"), hidden)
        assertEquals(emptyList<String>(), RedactFinder.stillFound(hidden, "Visible footer"))
        assertEquals(listOf("4111"), RedactFinder.stillFound(hidden, "ref 4111"))
        assertEquals(1f, RedactFinder.covered(NRect(0.2f, 0.2f, 0.3f, 0.3f), NRect(0f, 0f, 1f, 1f)), 0.001f)
        assertEquals(0f, RedactFinder.covered(NRect(0.2f, 0.2f, 0.3f, 0.3f), NRect(0.5f, 0.5f, 1f, 1f)), 0.001f)
    }

    @Test fun myDetailsFillTheRightBoxes() {
        val me = MyDetails(first = "Alex", last = "Sample", email = "alex@example.com", phone = "555 0100", postcode = "60585", birth = "1 Jan 1990")
        val today = "14/12/2026"
        assertEquals("Alex", me.value("First Name", today))
        assertEquals("Sample", me.value("surname", today))
        assertEquals("alex@example.com", me.value("E-mail address", today))
        assertEquals("1 Jan 1990", me.value("Date of birth", today))
        assertEquals("60585", me.value("ZIP code", today))
        assertEquals("Alex Sample", me.value("Name", today))
        assertEquals(today, me.value("Date", today))
        assertNull("expiry dates are never today's date", me.value("Expiry date", today))
        assertNull("nothing typed for the city", me.value("City", today))
        assertTrue(MyDetails().isEmpty)
    }

    @Test fun formFieldsReadTopToBottom() {
        val f = listOf(
            FormField("b", 0, "Email", FormField.Kind.TEXT, "", top = 500f, left = 50f),
            FormField("c", 1, "Agree", FormField.Kind.CHECKBOX, "", top = 700f, left = 50f),
            FormField("a2", 0, "Last", FormField.Kind.TEXT, "", top = 702f, left = 300f),
            FormField("a1", 0, "First", FormField.Kind.TEXT, "", top = 700f, left = 50f),
        )
        assertEquals(listOf("a1", "a2", "b", "c"), FormField.ordered(f).map { it.id })
        assertEquals("Checkbox 3", FormField.fallbackName(FormField.Kind.CHECKBOX, 3))
    }

    @Test fun highlightsListTheLinesUnderThem() {
        val pages = listOf(listOf(line("Second line", 0.1f, 0.3f, 0.8f, 0.33f), line("First line", 0.1f, 0.1f, 0.8f, 0.13f), line("Not marked", 0.1f, 0.6f, 0.8f, 0.63f)))
        val got = Highlights.lines(pages, listOf(listOf(NRect(0.08f, 0.09f, 0.82f, 0.34f))))
        assertEquals(listOf(1 to "First line", 1 to "Second line"), got)
        assertTrue(Searchable.hasText("This page already has plenty of words"))
        assertFalse(Searchable.hasText("  p. 3 "))
        assertEquals(4, Searchable.words(" one two\nthree  four "))
    }

    @Test fun progressSaysTimeLeftOnlyOnceItCanTell() {
        assertNull(WorkClock.secondsLeft(0, 10, 5000))
        assertEquals(45L, WorkClock.secondsLeft(1, 10, 5000))
        assertNull(WorkClock.secondsLeft(10, 10, 5000))
        assertEquals("1:05", WorkClock.clock(65))
        assertEquals(7L, WorkClock.counted(10, 3_400)); assertNull("a guess that ran out", WorkClock.counted(10, 11_000))
        assertNull("too early to say", WorkClock.soonLeft(50, 10_000, 9_000)); assertEquals(990L, WorkClock.soonLeft(100, 10_000, 10_000)); assertEquals(45L, WorkClock.soonLeft(1, 10, 5000))
    }

    /** A film looked through for [look] s and written for [write] s: what is shown as left, against what is. */
    private fun shown(look: Double, write: Double, film: Double, pace: Float): Pair<List<Pair<Long, Long>>, Float?> {
        var now = 1_000L; val c = com.handytools.app.ui.TwoParts(film, pace) { now }; val out = ArrayList<Pair<Long, Long>>(); val all = look + write
        fun note(t: Double, p: Float) { WorkClock.soonLeft((p * 10_000).toInt(), 10_000, (t * 1000).toLong())?.let { out += it to (all - t).toLong() } }
        for (i in 1..200) { val t = look * i / 200; now = 1_000 + (t * 1000).toLong(); note(t, c.looked(i / 200f)) }
        // The ending stands still.
        val moving = (write - 20).coerceAtLeast(write * 0.6); for (i in 0..99) { val t = look + moving * i / 100; now = 1_000 + (t * 1000).toLong(); note(t, c.written(i / 100f)) }
        now = 1_000 + (all * 1000).toLong(); return out to c.learned()
    }
    @Test fun theTimeLeftForHidingFacesIsCloseAndNotTooShort() {
        for ((n, x) in listOf("the emulator" to shown(1531.0, 130.0, 90.0, com.handytools.app.ui.TwoParts.UNKNOWN), "a quick phone" to shown(60.0, 50.0, 90.0, com.handytools.app.ui.TwoParts.UNKNOWN), "a quick phone, second time" to shown(60.0, 50.0, 90.0, 0.56f))) {
            assertTrue(n, x.first.size > 250); assertTrue("$n: too short ${x.first.filter { it.first < it.second - 1 }.take(5)}", x.first.all { it.first >= it.second - 1 })
        }
        assertTrue("the emulator: near from the start", shown(1531.0, 130.0, 90.0, com.handytools.app.ui.TwoParts.UNKNOWN).first.take(200).all { it.first <= it.second * 1.2 })
        // A phone slower than any tried is known after one film.
        val slow = shown(300.0, 400.0, 90.0, com.handytools.app.ui.TwoParts.UNKNOWN); assertTrue(shown(300.0, 400.0, 90.0, slow.second!!).first.all { it.first >= it.second - 1 })
    }
    @Test fun damagedStretchesAreToldInAFewWords() {
        assertEquals(listOf(0L to 3_000L), com.handytools.app.tools.Hollow.few(listOf(0L to 1_000L, 1_500L to 3_000L)))
        val many = com.handytools.app.tools.Hollow.few((0 until 9).map { it * 10_000L to it * 10_000L + 2_000 }); assertEquals(4, many.size); assertEquals(0L, many[0].first); assertEquals(82_000L, many.last().second)
    }

    @Test fun aLongTextIsSplitAndNothingIsLeftOut() {
        val text = (1..900).joinToString(" ") { "Sentence number $it is here." } + " " + "x".repeat(9_000)
        val p = com.handytools.app.tools.LongSpeech.parts(text, 3_900); assertTrue(p.all { it.length <= 3_900 }); assertEquals(text.filter { !it.isWhitespace() }, p.joinToString("").filter { !it.isWhitespace() })
        assertTrue("between sentences", p.first().endsWith(".")); assertEquals(listOf("Hello there."), com.handytools.app.tools.LongSpeech.parts("  Hello there. ", 3_900)); assertTrue(com.handytools.app.tools.LongSpeech.parts("  ", 3_900).isEmpty())
    }
    @Test fun aLongMeetingKeepsAllItsToDos() {
        val said = "I'll call the supplier about the scratched doors. I'll send the budget to Priya. Sam will order twelve chairs. I'll book the hotel in Boston. We need to test the new website. Maria will pay the electrician. I'll write the press release. " +
            "Tom will fix the garden gate. I'll invite the neighbours. Lena will sign the lease. We need to move the piano upstairs. I'll review the insurance papers."
        val r = com.handytools.app.tools.audio.MeetingDigest.builtIn(said); assertTrue("${r.actions.size}: ${r.actions}", r.actions.size >= 10)
        assertTrue(com.handytools.app.tools.audio.MeetingDigest.email(r, emptyList(), "x").second.lines().count { it.startsWith("• ") } >= r.actions.size)
    }
}

/** Redact writes back only what can still be seen, and counts a word as hidden when a fifth of it is black (the iPhone's 25 Dec rules). */
class RedactWriteBackTest {
    private val box = listOf(NRect(0.30f, 0.20f, 0.50f, 0.23f))

    @Test fun aWordBesideOrTouchingTheBlackIsNotWrittenBack() {
        org.junit.Assert.assertFalse("touching", RedactFinder.mayWriteBack("Taylor", NRect(0.50f, 0.20f, 0.58f, 0.23f), box, emptyList()))
        org.junit.Assert.assertFalse("within half its height", RedactFinder.mayWriteBack("Taylor", NRect(0.51f, 0.20f, 0.59f, 0.23f), box, emptyList()))
        org.junit.Assert.assertTrue("well clear", RedactFinder.mayWriteBack("Footer", NRect(0.10f, 0.80f, 0.30f, 0.83f), box, emptyList()))
        org.junit.Assert.assertFalse("a hidden word the reader made up", RedactFinder.mayWriteBack("Sam,", NRect(0.10f, 0.80f, 0.30f, 0.83f), box, listOf("sam")))
    }

    @Test fun aFifthUnderBlackHidesTheWholeWordAndShortWordsCountWhole() {
        val w = OcrLine("Ann Annual", NRect(0.1f, 0.2f, 0.5f, 0.23f), listOf("Ann" to NRect(0.25f, 0.2f, 0.33f, 0.23f), "Annual" to NRect(0.6f, 0.2f, 0.8f, 0.23f)))
        org.junit.Assert.assertEquals(listOf("ann"), RedactFinder.hiddenWords(listOf(w), box))
        org.junit.Assert.assertTrue(RedactFinder.stillFound(listOf("ann"), "Annual report").isEmpty())
        org.junit.Assert.assertEquals(listOf("ann"), RedactFinder.stillFound(listOf("ann"), "Dear Ann,"))
        // Two boxes that each cover half of a word cover all of it.
        org.junit.Assert.assertEquals(1f, RedactFinder.under(NRect(0f, 0f, 1f, 1f), listOf(NRect(0f, 0f, 0.5f, 1f), NRect(0.5f, 0f, 1f, 1f))), 1e-4f)
    }
}

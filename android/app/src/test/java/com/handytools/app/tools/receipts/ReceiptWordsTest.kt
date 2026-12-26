package com.handytools.app.tools.receipts

import com.handytools.app.tools.power.CaptureClassifier
import com.handytools.app.tools.power.CaptureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Twenty-two receipts from fifteen countries, crooked, dark and on faded thermal paper, as this phone's own reader spelled them on 23 Dec
 * (PaperWordsOnDeviceTest writes these words down): the shop, the day, the money and the total, each exactly.
 */
class ReceiptWordsTest {
    private val today = LocalDate.of(2026, 12, 23)
    private class Paper(val file: String, val want: List<String>, val text: String)
    private fun papers() = javaClass.getResourceAsStream("/receipts/words.txt")!!.bufferedReader().readLines().filter { it.isNotBlank() }.map { l ->
        val c = l.split('\t'); val bits = c[7].split('¦').map { b -> b.split(',', limit = 4).let { ReceiptRows.Bit(it[3], it[0].toFloat(), it[1].toFloat(), it[2].toFloat()) } }
        Paper(c[0], c.subList(1, 6), ReceiptRules.best(c[6].replace('⏎', '\n'), ReceiptRows.rows(bits)))
    }
    /** The name, but for a letter the reader itself takes for another ("CO0GEE", "अन्रपूर्णा"). */
    private fun sameShop(a: String, b: String): Boolean { val x = ExpenseCheck.plain(a); val y = ExpenseCheck.plain(b); return y.isNotEmpty() && ReceiptVault.levenshtein(x, y) <= 1 }
    @Test fun everyReceiptIsReadExactly() {
        val wrong = ArrayList<String>()
        for (p in papers()) {
            val c = CaptureClassifier.classify(p.text); val r = ReceiptRules.read(p.text); val x = PaperPlace.of(p.text)
            val got = listOf(c.merchant, c.purchaseMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString() }.orEmpty(), x.currency, r.total?.let { "%.2f".format(java.util.Locale.US, it) }.orEmpty(), r.tax?.let { "%.2f".format(java.util.Locale.US, it) }.orEmpty())
            val kind = if (c.kind == CaptureKind.RECEIPT && !ReceiptRules.notReceipt(p.text)) "" else " NOT A RECEIPT (${c.kind})"
            if (got.mapIndexed { i, g -> i to g }.any { (i, g) -> if (i == 0) !sameShop(g, p.want[0]) else g != p.want[i] } || kind.isNotEmpty() || r.check || c.total != p.want[3] || ReceiptVault.guessDate(p.text, today).toString() != p.want[1])
                wrong += "${p.file}$kind check=${r.check}\n   want ${p.want}\n   got  $got file ${ReceiptVault.guessDate(p.text, today)}\n   ${r.items}\n   ${ReceiptMoney.plain(p.text).replace("\n", " / ")}"
        }
        assertTrue("\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    private fun total(t: String) = ReceiptRules.read(t).total
    @Test fun aLeadingDigitIsNeverLost() {
        for (m in listOf("₹", "F", "F ", "?", "E", "{", "*", "T", "R", "र", "Rs. ", "Rs ", "")) for (a in listOf("1,065.76", "1, 065.76", "1 ,065.76", "1,065. 76", "1,065 . 76")) assertEquals("$m$a", 1065.76, total("ANNAPURNA SWEETS\nGSTIN 29ABCDE1234F1Z5\nGRAND TOTAL  $m$a")!!, 0.001)
        for ((a, v) in listOf("1,06,576.00" to 106576.0, "12,45,06,576.50" to 124506576.5, "1.065,76" to 1065.76, "1 065,76" to 1065.76, "1\u202F065,76" to 1065.76, "1'065.76" to 1065.76, "1’065.76" to 1065.76, "12.345,60 €" to 12345.6, "€ 1.234.567,89" to 1234567.89, "10,658.00" to 10658.0, "0,95" to 0.95, "16,55" to 16.55))
            assertEquals(a, v, total("Shop\nTotal  $a")!!, 0.001)
        assertEquals(1280.0, total("さくら食堂\n合計  ¥1,280")!!, 0.001); assertEquals(980.0, total("さくら食堂\n合計  980円")!!, 0.001)
    }
    @Test fun theSignIsTakenOffOnlyWhenTheSumsSaySo() {
        val head = "ANNAPURNA SWEETS\nGSTIN 29ABCDE1234F1Z5\n"
        val r = ReceiptRules.read(head + "Kaju Katli 500g  7640.00\nMasala Dosa x2  7240.00\nFilter Coffee x3  135.00\nCGST 2.5%  F25.38\nSGST 2.5%  25.38\nGRAND TOTAL  F1,065.76\nUPI Paid  F1,065.76")
        assertEquals(listOf("Kaju Katli 500g" to 640.0, "Masala Dosa x2" to 240.0, "Filter Coffee x3" to 135.0), r.items); assertEquals(50.76, r.tax!!, 0.001); assertEquals(1065.76, r.total!!, 0.001); assertFalse(r.check)
        // Really seven thousand: nothing is taken off.
        val real = ReceiptRules.read(head + "Silk saree  7,640.00\nBlouse  240.00\nTotal  7,880.00"); assertEquals(7880.0, real.total!!, 0.001); assertEquals(7640.0, real.items[0].second, 0.001); assertFalse(real.check)
        // A lone rupee total that begins like a misread sign: as read, and to be checked.
        assertTrue(ReceiptRules.read(head + "Total  7640.00").check)
    }
    @Test fun aTotalThatAgreesWithNothingIsToBeChecked() {
        assertTrue(ReceiptRules.read("Harbour Cafe\nFlat white  4.50\nAlmond bun  3.75\nTotal  89.30").check)
        assertFalse(ReceiptRules.read("Harbour Cafe\nFlat white  4.50\nAlmond bun  3.75\nTotal  8.25").check)
        assertFalse(ReceiptRules.read("Harbour Cafe\nTotal  8.25\nVISA  8.25").check)
        assertFalse("nothing to compare it with", ReceiptRules.read("Harbour Cafe\nTotal  8.25").check)
    }
    @Test fun thousandsOfReceipts() {
        val rnd = java.util.Random(5); var restored = 0; var damaged = 0; var silent = 0; var missingSilent = 0; var missing = 0; var flagged = 0
        fun money(v: Long, how: Int) = when (how) { 0 -> "%,d.%02d".format(java.util.Locale.US, v / 100, v % 100); 1 -> "%d,%02d".format(v / 100, v % 100); else -> "%,d.%02d".format(java.util.Locale.US, v / 100, v % 100) }
        repeat(1500) {
            val n = 1 + rnd.nextInt(9); val items = List(n) { 100L + rnd.nextInt(if (rnd.nextInt(3) == 0) 900_000 else 30_000) }; val tax = if (rnd.nextBoolean()) items.sum() / 20 else 0L; val total = items.sum() + tax
            fun paper(bad: Boolean, skip: Int = -1): String { fun m(v: Long) = (if (bad) listOf("7", "F", "", "2", "T", "7")[rnd.nextInt(6)] else "") + money(v, 0)
                return "SHREE STORES\nGSTIN 27AAACS1234A1Z7\n" + items.withIndex().filter { it.index != skip }.joinToString("\n") { "Thing ${'a' + it.index}  ${m(it.value)}" } + (if (tax > 0) "\nCGST  ${m(tax)}" else "") + "\nGrand Total  ${m(total)}" }
            // Read as printed: nothing may change.
            ReceiptRules.read(paper(false)).let { r -> if (Math.round(r.total!! * 100) != total) damaged++; if (r.check) flagged++ }
            // Signs read as digits: right, or it says so.
            paper(true).let { q -> ReceiptRules.read(q) }.let { r -> if (Math.round(r.total!! * 100) == total) restored++ else if (!r.check) silent++ }
            // A line that wasn't read at all: the total stays as printed, or it says so.
            if (n > 2) { missing++; ReceiptRules.read(paper(false, rnd.nextInt(n))).let { r -> if (Math.round(r.total!! * 100) != total && !r.check) missingSilent++ } }
        }
        println("restored $restored of 1500, wrong without a word $silent; damaged $damaged, asked about for nothing $flagged; a line missing $missing, wrong without a word $missingSilent")
        assertEquals("a receipt that was read right", 0, damaged); assertTrue("asked for nothing: $flagged", flagged < 60); assertTrue("restored $restored", restored > 1400); assertTrue("silently wrong: $silent", silent == 0); assertTrue("$missingSilent", missingSilent == 0)
    }
    @Test fun daysByWhereThePaperIsFrom() {
        fun d(t: String) = PaperPlace.days(t, today).first().toString()
        assertEquals("2026-12-05", d("GSTIN 29ABCDE1234F1Z5\n05/12/2026")); assertEquals("2026-12-05", d("₹640.00\n05-12-26")); assertEquals("2026-12-05", d("Tel +44 1904 555014\n05/12/2026")); assertEquals("2026-12-05", d("SUMME EUR 16,55\n05.12.2026"))
        assertEquals("2026-05-12", d("48 Main St, Dayton OH 45402\nSales tax\n05/12/2026")); assertEquals("2026-12-14", d("12/14/2026")); assertEquals("2026-12-14", d("14/12/2026"))
        assertEquals("the other way would still be to come", "2026-03-12", d("$ 5.00 Dayton OH 45402\n12/03/2026".replace("12/03", "03/12")))
        for ((t, w) in listOf("3. Dezember 2026" to "2026-12-03", "3 décembre 2026" to "2026-12-03", "3 de diciembre de 2026" to "2026-12-03", "3 dicembre 2026" to "2026-12-03", "3 de dezembro de 2026" to "2026-12-03", "2026年12月3日" to "2026-12-03", "3 दिसंबर 2026" to "2026-12-03", "Dec 3, 2026" to "2026-12-03", "०३/१२/२०२६ जयपुर ₹" to "2026-12-03", "03 août 2026" to "2026-08-03", "3 mars 2026" to "2026-03-03")) assertEquals(t, w, d(t))
        assertEquals(false, PaperPlace.dayFirstHere(java.util.Locale.US)); assertEquals(true, PaperPlace.dayFirstHere(java.util.Locale.UK)); assertEquals(true, PaperPlace.dayFirstHere(java.util.Locale("en", "IN")))
    }
    @Test fun aSumNobodyNamedIsntMadeUp() {
        val r = ReceiptRules.read("GREENFIELD\n2 X PAINT TRAY 3.25\nVISA"); assertEquals(null, r.total); assertTrue(r.check); assertEquals("", CaptureClassifier.classify("Receipt\nGREENFIELD\n2 X PAINT TRAY 3.25\nCASH VISA").total)
        val g = ReceiptRules.read("Bäckerei\nBrezel 4 x 0,95  3,80 A\nKäsekuchen Stück  3,60 A\nSUMME EUR  7,40\ndavon MwSt 7%  0,48"); assertEquals(listOf("Brezel" to 3.8, "Käsekuchen Stück" to 3.6), g.items); assertTrue(g.taxInside); assertEquals(7.4, g.total!!, 0.001)
        assertFalse(ReceiptRules.read("Cafe\nLatte  4.50\nTax  0.36\nTotal  4.86").taxInside)
        assertTrue("letters this reader doesn't know", ReceiptMoney.unnamed("AAXL12-3\n¥980\n¥1,240\n10%  ¥267\n¥2,937")); assertFalse("a price list in plain words", ReceiptMoney.unnamed("Flat white  4.50\nAlmond bun  3.75\nSoup  6.00"))
        // The three papers in other letters still ask for their own reader, as the usual one spelled them.
        for (t in listOf("AAXL12-3\nRAS T1234567890123\n20264F1295A 12:41\n¥980\n4450\n4e-L 2  ¥1,240\n¥2,670\n10%  ¥267\n¥2,937\n¥3,000\n¥63", "EAtiXAE88\nA: 2026-12-04 16:20\n68.00\n32.00\n¥ 28.50\nAit  ¥128.50\n¥ 128.50",
            "HR IIR, GR 302001\nHÌ. +91 98290 00142\nfts: 07/12/2026\nZd Basmati 5kg  T625.00\n3ATCI Atta 10kg  T410.00\nfft Sugar 2kg  T92.00\n1,127.00\nch GST  756.35\nT1,183.35\nT1,200.00\nT16.65")) assertTrue(t, ReceiptMoney.unnamed(t))
    }
    /** The blurred 186.38, as it was read once: both sums had lost the same digit and agreed with each other. */
    @Test fun aBlurredPhotoIsAlwaysToBeChecked() {
        assertTrue(ReceiptMoney.tooBlurred(listOf(0.8f, 0.48f, 0.41f, 0.48f, 0.42f, 0.55f))); assertFalse(ReceiptMoney.tooBlurred(listOf(0.9f, 0.63f, 0.71f, 0.76f)))
        val t = "GREENFIELD MARDWARE\nTOTAL  86.38\nVISA  86.38"; assertFalse(ReceiptRules.read(t).check); assertTrue(ReceiptRules.read(t + "\n" + ReceiptMoney.BLURRED).check); assertTrue(CaptureClassifier.classify("Receipt\n" + t + "\n" + ReceiptMoney.BLURRED).check)
    }
    /** No day on the paper: never today's in its place, and nothing is counted from today. */
    @Test fun aDayThatCouldntBeReadStaysEmpty() {
        val t = "Harbour Cafe\nFlat white  4.50\nAlmond bun  3.75\nTotal  8.25\nVISA  8.25"; assertEquals(null, CaptureClassifier.classify(t).purchaseMs); assertEquals(null, ReceiptVault.guessDate(t, today))
        assertEquals("a day still to come was read wrong", null, ReceiptVault.guessDate("$t\n03/22/2027", today))
        val r = Receipt(1, "Harbour Cafe", "8.25", 0L, 12, "", returnDays = 30); assertFalse(r.dated); assertEquals(null, r.warrantyEnds()); assertEquals(null, r.returnBy()); assertEquals(emptyList<ReceiptVault.Alert>(), ReceiptVault.alertsFor(r, today, 7, true, true))
        assertEquals("Check the date", ExpenseCheck.dateCell("")); assertEquals("2026-12-03", ExpenseCheck.dateCell("2026-12-03"))
        val head = "Date,Merchant,Total,Tax,Currency"; val names = head.split(','); assertEquals("the words are no date", "", ExpenseCheck.row(listOf("Check the date", "Cafe", "Check this total", "", ""), names).date); assertEquals(null, ExpenseCheck.row(listOf("Check the date", "Cafe", "Check this total", "", ""), names).total)
        assertEquals("$head\nCheck the date,Cafe,45.00,,", ExpenseCheck.merged("", "$head\n,Cafe,45.00,,")); assertEquals("the same receipt again isn't added", "$head\nCheck the date,Cafe,45.00,,", ExpenseCheck.merged("$head\nCheck the date,Cafe,45.00,,", "$head\n,Cafe,45.00,,"))
    }
}

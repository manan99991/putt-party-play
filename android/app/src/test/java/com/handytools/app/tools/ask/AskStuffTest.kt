package com.handytools.app.tools.ask

import com.handytools.app.tools.ask.AskStuff.Item
import com.handytools.app.tools.ask.AskStuff.Source.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** "Ask your stuff" answers with the person's own items or says nothing matches; never with something else (the iPhone's AskStuffTests). */
class AskStuffTest {
    init { java.util.Locale.setDefault(java.util.Locale.US) }
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)
    private val now = day(2026, 12, 22)
    private val all = listOf(
        Item("r1", RECEIPT, "Home Depot", "Ryobi cordless drill, screws", day(2026, 11, 9), "$129.99", "HOME DEPOT 18V DRILL KIT TOTAL 129.99"),
        Item("r2", RECEIPT, "Blue Bottle Coffee", "Cappuccino", day(2026, 11, 20), "$10.00", "BLUE BOTTLE COFFEE"),
        Item("r3", RECEIPT, "Blue Bottle Coffee", "Croissant", day(2026, 12, 21), "$5.25", "BLUE BOTTLE COFFEE"),
        Item("r4", RECEIPT, "Monoprix", "Vin", day(2025, 7, 2), "12,50 \u20AC"),
        Item("h1", INVENTORY, "Sony camera", "Office \u00B7 SN 88213", day(2026, 3, 3), "900"),
        Item("p1", PLANNER, "Pay the rent", "Home", day(2027, 1, 1)),
        Item("p2", PLANNER, "Book the venue", "Work \u00B7 Jo", day(2026, 12, 23)),
        Item("i1", INVOICE, "INV-7 Northwind", "Logo design", day(2026, 12, 1), "$1,250.00", "Northwind unpaid"),
        Item("i2", INVOICE, "INV-6 Fabrikam", "Website", day(2026, 10, 1), "$400.00", "Fabrikam paid"),
        Item("t1", TRIP, "Home \u2192 Airport", "Client visit", day(2026, 12, 3), "31.4 mi", miles = 31.4),
        Item("t2", TRIP, "Office \u2192 Northwind", "Meeting", day(2026, 12, 9), "12 mi", miles = 12.0),
        Item("t3", TRIP, "Office \u2192 Bank", "", day(2026, 11, 9), "4 mi", miles = 4.0),
        Item("m1", MEDICINE, "Lisinopril", "1 tablet \u00B7 with food"),
        Item("k1", RESULT, "Meeting email", "We agreed to move the launch to March", day(2026, 12, 18), more = "We agreed to move the launch to March. Sam will tell the printer."),
    )
    private fun ask(q: String) = AskStuff.answer(q, all, now, "en")
    private fun ids(a: AskStuff.Answer) = a.items.map { it.id }

    @Test fun eachQuestionFindsItsOwnItems() = listOf(
        "What did the drill cost?" to "r1", "drills" to "r1", "When did I buy the camera?" to "h1", "receipts from last month" to "r2 r1",
        "what did I buy yesterday" to "r3", "Blue Bottle receipts" to "r3 r2", "unpaid invoices" to "i1", "when is the rent due" to "p1", "what do I have to do tomorrow" to "p2",
        "how many miles did I drive this month" to "t2 t1", "trips in November" to "t3", "receipts in July 2025" to "r4", "receipts 2025" to "r4", "lisinopril" to "m1",
        "serial number of the Sony camera" to "h1", "when does the launch move" to "k1", "Northwind" to "t2 i1",
    ).forEach { (q, want) -> assertEquals(q, want, ids(ask(q)).joinToString(" ")) }

    @Test fun saysNothingWhenNothingMatches() {
        for (q in listOf("what did the lawnmower cost", "receipts from last year in Paris for the bicycle", "helicopter", "invoices for Contoso", "what did I buy today", "", "   ", "what is the", "how much")) {
            val a = ask(q); assertTrue("$q: ${a.items.map { it.title }}", a.items.isEmpty()); assertNull(q, a.line)
        }
        assertTrue(AskStuff.answer("drill", emptyList(), now, "en").items.isEmpty())
    }

    @Test fun theLineSaysOnlyWhatTheItemsSay() {
        assertTrue(ask("What did the drill cost?").line!!.contains("$129.99"))
        assertTrue(ask("how much did I spend at Blue Bottle").line!!.contains("$15.25"))
        assertTrue(ask("how many miles did I drive this month").line!!.contains("43.4"))
        assertTrue(ask("when is the rent due").line!!.contains("2027"))
        assertNull("Dollars and euros don't add up", ask("how much did I spend").line)
        assertNull("Nobody asked for a sum", ask("Blue Bottle receipts").line)
    }

    @Test fun otherLanguagesFindTheirOwnWords() {
        val own = listOf(Item("1", RECEIPT, "Ferreter\u00EDa L\u00F3pez", "Taladro", now, "80 \u20AC"))
        assertEquals("1", ids(AskStuff.answer("taladro", own, now, "es")).joinToString()); assertEquals("1", ids(AskStuff.answer("ferreteria lopez", own, now, "es")).joinToString())
    }

    /** The questions offered on the page, as each language shows them, find what the English ones do. */
    @Test fun theOfferedQuestionsWorkInEveryLanguage() {
        val texts = org.json.JSONObject(listOf("src", "app/src", "android/app/src").map { File(it, "main/assets/translations.json") }.first { it.exists() }.readText())
        for (code in listOf("es", "fr", "de", "it", "pt", "hi", "ja", "zh")) for (q in AskStuff.TRIES) {
            val said = texts.getJSONObject(q).getString(code)
            assertEquals("$code: $said became ${AskStuff.inEnglish(said, code)}", ids(ask(q)), ids(AskStuff.answer(said, all, now, code)))
            assertFalse(q, ask(q).items.isEmpty())
        }
    }

    @Test fun staysQuickWithALotOfStuff() {
        val many = (0 until 2_000).map { Item("$it", RECEIPT, "Shop $it", "Item ${it % 97}, bread, milk", now, "$1.00", "line of text ".repeat(40)) } + all
        val at = System.currentTimeMillis()
        assertEquals("r1", ids(AskStuff.answer("drill", many, now, "en")).joinToString()); assertTrue(System.currentTimeMillis() - at < 6_000)
    }

    /** What's locked stays out: neither the Vault nor the diary is a source. */
    @Test fun theVaultAndTheDiaryAreNotSources() = assertFalse(AskStuff.Source.values().any { it.page == "vault" || it.page == "daydiary" })
}

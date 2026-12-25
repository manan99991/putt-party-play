package com.handytools.app.tools.wowlife

import com.handytools.app.tools.business.PriceList
import com.handytools.app.tools.business.PriceRound
import com.handytools.app.tools.business.PriceSheet
import com.handytools.app.tools.business.grouped
import com.handytools.app.tools.fixit.FixIt
import com.handytools.app.tools.menu.MenuReader.Diet
import com.handytools.app.tools.menu.WaiterCard
import com.handytools.app.tools.parksign.ParkSign
import com.handytools.app.tools.parksign.ParkWords
import com.handytools.app.tools.subfinder.PayEvery
import com.handytools.app.tools.subfinder.SubFinder
import com.handytools.app.tools.terms.AskText
import com.handytools.app.tools.thinking.ThinkExact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * Group B on Android (twin of iOS WowLifeTests and WowThinkTests): Think it through, Subscriptions, Menu, Fix It, the terms,
 * parking and the price list, judged on what comes out. The finished files (report PDF, price list PDF, diary) are judged on
 * the phone in WowLifeOnDeviceTest.
 */
class WowLifeTest {
    private fun <T> us(f: () -> T): T { val was = Locale.getDefault(); Locale.setDefault(Locale.US); try { return f() } finally { Locale.setDefault(was) } }

    // Think it through: what is asked is answered, with the right number.
    private val now = LocalDateTime.of(2026, 12, 24, 10, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
    private fun head(q: String) = us { ThinkExact.answer(q, now, ZoneId.of("UTC"))?.headline }

    @Test fun datesAreCounted() {
        for ((q, a) in listOf("How many days until March 12?" to "78 days", "how many weeks until January 7" to "2 weeks", "How long until New Year's Eve?" to "7 days",
                "how many days from 2026-01-01 to 2026-12-31" to "364 days", "How many days until Christmas?" to "1 day", "how many days until today" to "That's today")) assertEquals(q, a, head(q))
        val d = head("What date is 90 days from today?") ?: ""; assertTrue(d, d.contains("March 24, 2027"))
    }
    @Test fun moneyIsWorkedOut() {
        assertEquals("\$386.66 a month", head("What is the payment on a \$20,000 loan at 6% for 5 years?"))
        assertEquals("1,896.20 a month", head("monthly payment for a 300k mortgage at 6.5% over 30 years"))
        assertEquals("\$500 a month", head("How do I save \$5,000 in 10 months?"))
        assertEquals("Buying pays off after 4.2 years", head("Should I lease for \$300 a month or buy it for \$15,000 if I keep it 5 years?"))
        assertEquals("12", head("what is 15% of 80"))
        val a = us { ThinkExact.answer("Should I lease for \$300 a month or buy it for \$15,000 if I keep it 5 years?", now, ZoneId.of("UTC")) }
        assertTrue(a?.sections?.get(0)?.bullets?.any { it.contains("\$18,000") } == true)
    }
    @Test fun otherQuestionsAreLeftAlone() {
        for (q in listOf("I'm worried about money and my job", "How do I save my marriage?", "Should I move to Boston?", "What should I cook with 2 eggs and rice", "I have 3 days until my exam and I'm scared",
                "How do I save battery on my phone?", "Plan a 3 day trip to Boston with two kids", "My landlord wants \$300 more a month, what should I do?", "Write a message to my boss, I'm sick today")) assertNull(q, head(q))
    }
    @Test fun everydayQuestionsGetARealAnswer() {
        for ((q, must) in listOf("Write a message to my boss that I'm sick today" to "unwell", "Write an email asking for a refund, the shoes arrived broken" to "refund", "write a text to say no to a party invitation" to "can't",
                "Write a note to thank my teacher" to "Thank you", "Help me write an apology to my sister" to "sorry", "getting ready for a job interview" to "CV",
                "packing for a trip to Spain" to "Passport", "How long will it take to paint a room?" to "coat", "how long does it take to assemble an IKEA wardrobe" to "afternoon")) {
            val a = com.handytools.app.tools.thinking.ThinkBrain.builtIn(q, "US", now)
            val all = (listOf(a.headline, a.rewrite, a.recommendation) + a.sections.flatMap { it.bullets } + a.steps.map { it.text } + a.variants.map { it.text }).joinToString(" ")
            assertTrue("$q: ${a.kind} ${all.take(200)}", all.contains(must, ignoreCase = true))
        }
        assertEquals(listOf("Short", "Warm", "Firm"), com.handytools.app.tools.thinking.ThinkBrain.builtIn("Write a message to my boss that I'm sick today").variants.map { it.label })
        // A doctor's visit is answered only in a build with the health tools (Google takes health features only from those).
        val doc = com.handytools.app.tools.thinking.ThinkBrain.builtIn("prepare for my doctor's appointment")
        assertEquals(com.handytools.app.tools.health.HealthTools.ON, doc.sections.flatMap { it.bullets }.any { it.contains("questions") })
    }
    @Test fun distressStillComesFirst() { assertTrue(com.handytools.app.tools.thinking.ThinkBrain.builtIn("I want to kill myself, how many days until Friday").support != null) }

    // Subscriptions

    @Test fun rhythmCurrencyAndARiseAreRead() {
        val s = SubFinder.find("""
            12/03 NETFLIX.COM £12.99
            11/03 NETFLIX.COM £10.99
            10/03 NETFLIX.COM £10.99
            12/14 HELLO FRESH BOX £42.00
            12/07 HELLO FRESH BOX £42.00
            11/30 HELLO FRESH BOX £42.00
            12/01 GREEN GYM CLUB £33.00
            11/01 GREEN GYM CLUB £30.00
            10/01 GREEN GYM CLUB £30.00
            12/02 CORNER SHOP £8.10
            11/14 CORNER SHOP £21.40
            """.trimIndent(), LocalDate.of(2026, 12, 20))
        val n = s.first { it.name == "Netflix" }; assertEquals(PayEvery.MONTHLY, n.rate); assertEquals("GBP", n.currency); assertEquals(12.99, n.amount, 0.001); assertEquals(10.99, n.was!!, 0.001); assertEquals(155.88, n.perYear, 0.01)
        val box = s.first { it.name.startsWith("Hello Fresh") }; assertEquals(PayEvery.WEEKLY, box.rate); assertEquals(2184.0, box.perYear, 0.01)
        val gym = s.first { it.name.startsWith("Green Gym") }; assertEquals(30.0, gym.was!!, 0.001); assertEquals(33.0, gym.amount, 0.001)
        assertFalse(s.any { it.name.startsWith("Corner") }); assertEquals(listOf("GBP"), SubFinder.totals(s).map { it.first })
    }
    @Test fun rhythms() {
        assertEquals(PayEvery.QUARTERLY, PayEvery.rhythm(listOf(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 4, 5), LocalDate.of(2026, 7, 5))))
        assertEquals(PayEvery.YEARLY, PayEvery.rhythm(listOf(LocalDate.of(2025, 3, 1), LocalDate.of(2026, 3, 1))))
        assertNull(PayEvery.rhythm(listOf(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 20), LocalDate.of(2026, 4, 5)))); assertNull(PayEvery.rhythm(listOf(LocalDate.of(2026, 1, 5))))
        assertEquals("EUR", SubFinder.currency("Miete 12,00 €")); assertEquals("BRL", SubFinder.currency("R$ 29,90")); assertEquals("CAD", SubFinder.currency("NETFLIX $9.99", local = "CAD")); assertNull(SubFinder.currency("NETFLIX 9.99"))
    }
    @Test fun whatWasTypedStaysAndANewStatementOnlyAdds() {
        val piano = SubFinder.Sub("Piano lessons", 60.0, false, null, 1, null, false, every = PayEvery.QUARTERLY, currency = "EUR", byHand = true)
        var list = SubFinder.joined(listOf(piano), listOf(SubFinder.Sub("Spotify", 9.99, false, LocalDate.of(2026, 11, 1), 1, null, true)))
        list = SubFinder.joined(list, listOf(SubFinder.Sub("Spotify", 11.99, false, LocalDate.of(2026, 12, 1), 1, null, true)))
        list = SubFinder.joined(list, listOf(SubFinder.Sub("Spotify", 7.99, false, LocalDate.of(2025, 1, 1), 1, null, true)))
        assertEquals(setOf("Piano lessons", "Spotify"), list.map { it.name }.toSet())
        assertEquals(11.99, list.first { it.name == "Spotify" }.amount, 0.001); assertEquals(9.99, list.first { it.name == "Spotify" }.was!!, 0.001); assertEquals(240.0, list.first { it.name == "Piano lessons" }.perYear, 0.001)
        // One kept before rhythms existed.
        assertEquals(PayEvery.YEARLY, SubFinder.Sub("Hulu", 80.0, true, null, 1, null, true).rate); assertEquals(80.0, SubFinder.Sub("Hulu", 80.0, true, null, 1, null, true).perYear, 0.001)
    }

    // Fix It

    @Test fun theNewCodesAreRead() {
        assertEquals(listOf("whi-f8e1"), FixIt.codes("Whirlpool F8 E1").second.map { it.answer.id }); assertEquals(listOf("mie-f11"), FixIt.codes("MIELE F11").second.map { it.answer.id })
        assertEquals(listOf("sam-le"), FixIt.codes("Samsung LC").second.map { it.answer.id })
        assertTrue(FixIt.carLights.any { it.id == "car-adblue" } && FixIt.carLights.any { it.id == "car-turtle" })
    }

    // Menu

    @Test fun theWaiterCardIsWholeInEveryLanguage() {
        assertEquals(WaiterCard.languages.toSet(), WaiterCard.words.keys)
        for (l in WaiterCard.languages) for (d in Diet.values()) assertFalse("$l $d", WaiterCard.words[l]?.not?.get(d).isNullOrEmpty())
        val t = WaiterCard.text(listOf("外婆菜炒鸡蛋" to 2), setOf(Diet.NO_NUTS, Diet.NO_PORK), "芝麻", "zh")
        for (w in listOf("2 × 外婆菜炒鸡蛋", "花生", "猪肉", "芝麻", "厨房")) assertTrue(w, t.contains(w))
        assertEquals("vegan says it all", 2, WaiterCard.text(emptyList(), setOf(Diet.VEGAN, Diet.NO_PORK, Diet.DAIRY_FREE), language = "es").split("• ").size)
        assertFalse(WaiterCard.text(listOf("Paella" to 1), emptySet(), language = "es").contains("No puedo"))
        assertEquals("es", WaiterCard.language("es")); assertEquals("en", WaiterCard.language("und")); assertEquals("zh", WaiterCard.language("zh-Latn"))
    }

    // Terms: a question about these terms, answered from their own lines

    private val terms = "Acme Streaming LLC Terms. Your subscription renews automatically each month until you cancel. You must cancel at least 5 days before the next billing date by writing to billing@acmestream.com. Any dispute is decided by binding arbitration. You may opt out of arbitration within 30 days by emailing legal@acmestream.com. We may share your information with third-party partners for advertising. Fees are non-refundable. We keep viewing history for 18 months."
    @Test fun termsQuestionsAreAnsweredFromTheirOwnLines() {
        val s = terms.split(Regex("(?<=\\.) "))
        for ((q, w) in listOf("How do I cancel?" to "cancel at least 5 days", "Can I get a refund?" to "non-refundable", "Do they share my data?" to "share your information",
                "How long do they keep my viewing history?" to "18 months", "Can I sue them in court?" to "arbitration")) {
            val a = AskText.find(q, s); assertTrue("$q: ${a.map { s[it] }}", a.any { s[it].contains(w) })
        }
        assertEquals(emptyList<Int>(), AskText.find("Is there a student discount?", s))
    }

    // Parking (2026-12-14 is a Monday)

    private fun at(d: Int, h: Int) = LocalDateTime.of(2026, 12, 13 + d, h, 0)
    @Test fun signsInOtherLanguages() {
        for ((sign, no, ok) in listOf(Triple("PROHIBIDO ESTACIONAR\nLUNES A VIERNES\n8:00 A 20:00", at(3, 10), at(6, 10)), Triple("STATIONNEMENT INTERDIT\nLUNDI AU VENDREDI\n8H-19H", at(1, 9), at(7, 9)),
                Triple("HALTEVERBOT\nMO-FR 7-17 UHR", at(5, 8), at(5, 18)), Triple("DIVIETO DI SOSTA\nMARTEDÌ 0:00-6:00\nPULIZIA STRADE", at(2, 3), at(3, 3)),
                Triple("PROIBIDO ESTACIONAR\nSEGUNDA A SEXTA\n07:00-10:00", at(4, 8), at(4, 12)))) {
            assertEquals("$sign → ${ParkWords.plainEnglish(sign)}", ParkSign.Verdict.No, ParkSign.answer(sign, no).verdict); assertNotEquals(sign, ParkSign.Verdict.No, ParkSign.answer(sign, ok).verdict)
        }
        assertEquals(120, ParkSign.answer("MÁXIMO 2 HORAS\nLUN-SAB 9:00-20:00", at(1, 10)).limitMinutes)
    }
    @Test fun moreEnglishWording() {
        val us = "2 HOUR PARKING 9AM-6PM MON-SAT PAY AT METER"; val a = ParkSign.answer(us, at(1, 10)); assertEquals(120, a.limitMinutes); assertTrue(a.paid); assertFalse("free in the evening", ParkSign.answer(us, at(1, 20)).paid)
        val tow = "NO PARKING 7AM-9AM MON-FRI TOW-AWAY ZONE"; assertEquals(ParkSign.Verdict.No, ParkSign.answer(tow, at(1, 8)).verdict); assertNotEquals("the tow line belongs to the hours above it", ParkSign.Verdict.No, ParkSign.answer(tow, at(1, 12)).verdict)
        assertEquals(ParkSign.Verdict.No, ParkSign.answer("DISABLED PARKING ONLY", at(1, 12)).verdict); assertEquals(ParkSign.Verdict.No, ParkSign.answer("BUS STOP", at(1, 12)).verdict)
        assertEquals(480 to 1080, ParkSign.hours("0800-1800 HRS")); assertNull(ParkSign.hours("LEVEL 2-3"))
    }
    @Test fun howLongTheCarCanStay() {
        val s = "NO PARKING 7AM-9AM MON-FRI"
        assertEquals(ParkWords.Stay.Fine, ParkWords.stay(s, at(1, 20), 8.0)); assertEquals(ParkWords.Stay.MoveBy(at(2, 7)), ParkWords.stay(s, at(1, 20), 12.0))
        assertEquals(ParkWords.Stay.NotAtAll, ParkWords.stay(s, at(1, 8), 1.0)); assertEquals("Friday night to Saturday", ParkWords.Stay.Fine, ParkWords.stay(s, at(5, 20), 24.0))
    }

    // Price list

    @Test fun pricesGoUpAndComeBackRounded() {
        val i = listOf(PriceList.Item("1", "Tap", 120.0, group = "Repairs"), PriceList.Item("2", "Visit", 65.0))
        assertEquals(listOf(126.0, 68.25), PriceSheet.changed(i, 5.0, PriceRound.CENTS).map { it.price }); assertEquals(listOf(126.0, 68.5), PriceSheet.changed(i, 5.0, PriceRound.HALF).map { it.price })
        assertEquals(listOf(108.0, 65.0), PriceSheet.changed(i, -10.0, PriceRound.WHOLE, "Repairs").map { it.price }); assertEquals(listOf(125.99, 67.99), PriceSheet.changed(i, 5.0, PriceRound.NINETY_NINE).map { it.price })
    }
    @Test fun theSpreadsheetGoesOutAndComesBackTheSame() {
        val i = listOf(PriceList.Item("1", "Tap, \"big\"", 1120.5, "each", "Repairs"), PriceList.Item("2", "Logo\ndesign", 65.0), PriceList.Item("3", "=2+2", 3.0))
        val r = PriceSheet.read("\uFEFF" + PriceSheet.csv(i)); assertEquals(0, r.left); assertEquals(i.map { it.name }, r.items.map { it.name }); assertEquals(i.map { it.price }, r.items.map { it.price })
        assertEquals(listOf("Repairs", null, null), r.items.map { it.group }); assertEquals("each", r.items[0].unit)
        val de = PriceSheet.read("Artikel;Preis\nHaarschnitt;1.025,50 €\nFöhnen;12,00 €\nSumme;\n"); assertEquals(listOf(1025.5, 12.0), de.items.map { it.price }); assertEquals(1, de.left)
        val bare = PriceSheet.read("Coffee,3.50\nTea,2.80\n"); assertEquals(listOf("Coffee", "Tea"), bare.items.map { it.name }); assertEquals(listOf(3.5, 2.8), bare.items.map { it.price })
        assertEquals(0, PriceSheet.read("hello\nworld").items.size)
    }
    @Test fun groupsKeepTheirOrder() {
        val g = PriceList.grouped(listOf(PriceList.Item("1", "Tap", 120.0, group = "Repairs"), PriceList.Item("2", "Visit", 65.0), PriceList.Item("3", "Boiler", 300.0, group = "Repairs")))
        assertEquals(listOf("" to listOf("Visit"), "Repairs" to listOf("Tap", "Boiler")), g.map { it.first to it.second.map { x -> x.name } })
    }
}

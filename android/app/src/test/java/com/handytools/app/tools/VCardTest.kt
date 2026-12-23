package com.handytools.app.tools

import com.handytools.app.tools.cards.CardReader
import com.handytools.app.tools.power.CodesEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VCardTest {
    /** What a reader sees: split at the marks that aren't escaped, then undone. */
    private fun value(card: String, key: String) = card.lines().first { it.startsWith(key) }.substringAfter(':').split(Regex("(?<!\\\\)[;]")).map { it.replace("\\,", ",").replace("\\;", ";").replace("\\n", "\n").replace("\\\\", "\\") }
    @Test fun marksInANameOrCompanyComeBackWhole() {
        val c = CardReader.vcard(CardReader.Card(name = "Ana Ruiz", company = "Smith, Jones; Sons", title = "VP, Sales", phones = listOf("+1 555 010 0199"), address = "5 Elm St, Suite 2; Austin"), "Met at lunch, table 4")
        assertEquals(listOf("Smith, Jones; Sons"), value(c, "ORG")); assertEquals(listOf("VP, Sales"), value(c, "TITLE")); assertEquals("5 Elm St, Suite 2; Austin", value(c, "ADR")[2])
        assertEquals(listOf("Ruiz", "Ana", "", "", ""), value(c, "N:")); assertEquals(listOf("Met at lunch, table 4"), value(c, "NOTE"))
    }
    @Test fun aQrCardHasNamePartsAndNoEmptyLines() {
        val c = CodesEngine.vcardPayload("Jane R. Doe", "+15551234567", "", ""); assertEquals("BEGIN:VCARD\nVERSION:3.0\nN:Doe;Jane R.;;;\nFN:Jane R. Doe\nTEL:+15551234567\nEND:VCARD", c)
        assertEquals(CodesEngine.Kind.CONTACT, CodesEngine.classify(c, true).kind); assertTrue(CodesEngine.vcardPayload("", "", "", "Acme").contains("FN:Acme"))
    }
}

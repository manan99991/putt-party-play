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

    /** 24 Dec: "Dr. Lena Okafor-Smith, DDS" was saved with the family name DDS. */
    @Test fun lettersAfterANameAreNotTheFamily() {
        fun n(s: String) = VCard.name(s).let { listOf(it.family, it.given, it.before, it.after) }
        for ((s, w) in listOf("Dr. Lena Okafor-Smith, DDS" to listOf("Okafor-Smith", "Lena", "Dr.", "DDS"), "Jane R. Doe" to listOf("Doe", "Jane R.", "", ""), "Anna Lee MD" to listOf("Lee", "Anna", "", "MD"), "Pony H. Ma" to listOf("Ma", "Pony H.", "", ""), "Sam Hill Jr." to listOf("Hill", "Sam", "", "Jr."),
            "Prof. Dr. Karl Weber, Ph.D., MBA" to listOf("Weber", "Karl", "Prof. Dr.", "Ph.D., MBA"), "Okafor-Smith, Lena" to listOf("Okafor-Smith", "Lena", "", ""), "Kim Do" to listOf("Do", "Kim", "", ""), "Madonna" to listOf("Madonna", "", "", ""), "" to listOf("", "", "", ""))) assertEquals(s, w, n(s))
        assertTrue("N:Okafor-Smith;Lena;;Dr.;DDS" in VCard.of("Dr. Lena Okafor-Smith, DDS", phones = listOf("630 555 0188")))
    }
}

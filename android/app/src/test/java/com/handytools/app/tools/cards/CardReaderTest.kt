package com.handytools.app.tools.cards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The iPhone's business-card tests (CardReadingTests, EngineTests), on Android's port of the reader. */
class CardReaderTest {
    private fun check(text: String, name: String, title: String, company: String) {
        val c = CardReader.card(text)
        assertEquals(text, name, c.name); assertEquals(text, title, c.title); assertEquals(text, company, c.company)
    }

    @Test fun nameTitleCompany() {
        check("JOHN SMITH\nSenior Account Executive\nACME CORPORATION\n123 Market Street, Suite 400\nSan Francisco, CA 94105\nT 415.555.0132  M 415.555.0199\njohn.smith@acme.com\nwww.acme.com", "JOHN SMITH", "Senior Account Executive", "ACME CORPORATION")
        check("Priya Raman, PhD\nDirector of Research\nNorthwind Labs\npriya@northwindlabs.io | +1 (646) 555-0144\nnorthwindlabs.io", "Priya Raman, PhD", "Director of Research", "Northwind Labs")
        check("Dr. Maria Garcia\nPediatric Dentist\nSmile Bright Dental Clinic\n4500 Oak Ave, Austin, TX 78701\n(512) 555-0170\nmaria@smilebright.com", "Dr. Maria Garcia", "Pediatric Dentist", "Smile Bright Dental Clinic")
        check("BLUE OCEAN\nREALTY\nTom Becker\nRealtor®\nCell: 305-555-0123\ntom@blueoceanrealty.com", "Tom Becker", "Realtor®", "BLUE OCEAN REALTY")
        check("Kenji Watanabe\nwatanabe@tanaka-design.jp\nTanaka Design Studio\nCreative Director\n+81 3-5555-0101", "Kenji Watanabe", "Creative Director", "Tanaka Design Studio")
        check("Sarah O'Connor\nFounder & CEO\nBrightPath\nsarah@brightpath.co\nlinkedin.com/in/sarahoconnor", "Sarah O'Connor", "Founder & CEO", "BrightPath")
        check("Henrietta Mitchell\nCreative Director\nStudio\nSalford\n12 Chapel Street\nSalford M3 5JZ\n+44 161 496 0732\nhenrietta@studiosalford.co.uk\nwww.studiosalford.co.uk", "Henrietta Mitchell", "Creative Director", "Studio Salford")
        check("Rajesh Kumar\nSenior Sales Manager\nBrightline Logistics Pvt Ltd\n4th Floor, Nirlon Park\nMumbai 400063\n+91 98201 45678\nrajesh.kumar@brightline.in\nbrightline.in", "Rajesh Kumar", "Senior Sales Manager", "Brightline Logistics Pvt Ltd")
        check("Ana Lucía Ortega\nAttorney at Law\nOrtega & Vidal Abogados\nCalle de Serrano 41\n28001 Madrid\n+34 912 345 678\naortega@ortegavidal.es\nortegavidal.es", "Ana Lucía Ortega", "Attorney at Law", "Ortega & Vidal Abogados")
        check("Wei Zhang\nLead Engineer\nNorthwind Robotics Inc.\n500 Howard Street, Suite 300\nSan Francisco, CA 94105\n(415) 555-0199\nwei@northwindrobotics.com\nnorthwindrobotics.com", "Wei Zhang", "Lead Engineer", "Northwind Robotics Inc.")
        check("Olivia Brennan\nRealtor\nPrairie Home Realty\n1520 Ogden Ave\nNaperville, IL 60540\n630-555-0142\nolivia@prairiehome.com\nwww.prairiehome.com", "Olivia Brennan", "Realtor", "Prairie Home Realty")
        check("Dr. Samuel Okafor\nDental Surgeon\nBright Smile Clinic\n12 Admiralty Way\nLekki, Lagos\n+234 803 555 0101\ns.okafor@brightsmile.ng\nbrightsmile.ng", "Dr. Samuel Okafor", "Dental Surgeon", "Bright Smile Clinic")
        check("Priya Natarajan\nSenior Product Designer\nLumen Studio Inc.\n+1 (415) 555-0142\npriya@lumenstudio.com\nwww.lumenstudio.com", "Priya Natarajan", "Senior Product Designer", "Lumen Studio Inc.")
        check("JANE R. DOE\nSenior Product Manager\nACME ROBOTICS INC\n+1 (312) 555-0147\njane.doe@acme.io", "JANE R. DOE", "Senior Product Manager", "ACME ROBOTICS INC")
        check("Jane Doe\nPhotographer\njane@janedoe.com\nwww.janedoe.com", "Jane Doe", "Photographer", "")
        assertEquals("the company site before a LinkedIn profile", "brightpath.co",
            CardReader.card("Sarah O'Connor\nFounder & CEO\nBrightPath\nsarah@brightpath.co\nlinkedin.com/in/sarahoconnor\nbrightpath.co").website)
    }

    @Test fun companyAboveTheName() {
        val a = CardReader.card("STUDIO SALFORD\nHenrietta Mitchell\nCreative Director\n+44 161 496 0732\nhenrietta@studiosalford.co.uk\nwww.studiosalford.co.uk\n12 Chapel Street\nSalford M3 5JZ")
        assertEquals("Henrietta Mitchell", a.name); assertEquals("STUDIO SALFORD", a.company); assertEquals("www.studiosalford.co.uk", a.website)
        assertEquals("12 Chapel Street Salford M3 5JZ", a.address)
        val b = CardReader.card("BRIGHTLINE LOGISTICS PVT LTD\nRajesh Kumar\nSenior Sales Manager\n+91 98201 45678\nrajesh.kumar@brightline.in\nbrightline.in\n4th Floor, Nirlon Park\nMumbai 400063")
        assertEquals("Rajesh Kumar", b.name); assertEquals("BRIGHTLINE LOGISTICS PVT LTD", b.company); assertEquals("Senior Sales Manager", b.title)
        assertEquals("4th Floor, Nirlon Park Mumbai 400063", b.address)
    }

    @Test fun phonesAreFoundAsPrinted() {
        assertEquals(listOf("415.555.0132", "415.555.0199"), CardReader.phoneNumbers("T 415.555.0132  M 415.555.0199"))
        assertEquals(listOf("+1 (646) 555-0144"), CardReader.phoneNumbers("priya@northwindlabs.io | +1 (646) 555-0144"))
        assertEquals(emptyList<String>(), CardReader.phoneNumbers("San Francisco, CA 94105\n123 Market Street, Suite 400\n11/02/2019"))
    }

    @Test fun cardsReadMergeAndNeverMistakeAChat() {
        val front = "JANE R. DOE\nSenior Product Manager\nACME ROBOTICS INC\n+1 (312) 555-0147\njane.doe@acme.io"
        val back = "www.acme.io\n200 Main Street, Chicago\nMobile 312 555 0199\njane.doe@acme.io"
        assertTrue(CardReader.looksLikeCard(front))
        val chat = "Bechara, Bernard\nthanks Manan, can we actually remove\nthe other attendees for Friday? I worry\nthat people will still call in even the\nmeeting is optional to them.\nUpdated.\nToday 10:09 AM\nHi Manan, I can't attend the meeting on Friday, can you move it to next week please"
        assertFalse(CardReader.looksLikeCard(chat))
        val m = CardReader.merge(CardReader.card(front), CardReader.card(back))
        assertEquals("same email on both sides is kept once", 1, m.emails.size)
        assertEquals("the back's mobile is added", 2, m.phones.size)
        assertTrue(m.website.isNotEmpty())
        assertTrue(CardReader.linkedIn(m)!!.startsWith("https://www.linkedin.com/search/results/people/?keywords="))
        assertTrue(CardReader.metNote("HIMSS, Chicago").startsWith("Met at HIMSS, Chicago"))
        assertTrue(CardReader.metNote("").startsWith("Met "))
        assertEquals("ACME ROBOTICS INC", m.company)
        assertEquals("JANE R. DOE", m.name); assertEquals("JANE R." to "DOE", CardReader.nameParts(m.name))
        assertNull(CardReader.linkedIn(CardReader.Card()))
        val v = CardReader.vcard(m, "Met at HIMSS")
        assertTrue(v.startsWith("BEGIN:VCARD") && v.contains("ORG:ACME ROBOTICS INC") && v.contains("NOTE:Met at HIMSS") && v.endsWith("END:VCARD"))
    }
}

/** Several cards in one photo (23 Dec: three became one person, "Brightwave Solar, Head of Sales, at Studio Nair"). */
class CardsTogetherTest {
    private fun card(x: Int, y: Int, vararg l: String) = l.mapIndexed { i, s -> com.handytools.app.tools.receipts.ReceiptRows.Spot(s, x, y + 60 * i, x + 20 * s.length, y + 60 * i + 36) }
    private val a = card(300, 100, "Brightwave Solar", "Maria Lopez", "Head of Sales", "+1 (312) 555-0147", "maria.lopez@brightwave.example", "www.brightwave.example")
    private val b = card(300, 700, "Okafor & Lind", "James Okafor", "Architect", "+1 (773) 555-0110", "james@okaforlind.example")
    private val c = card(1300, 120, "Studio Nair", "Priya Nair", "Photographer", "(630) 555-0172", "hello@studionair.example", "@studionair")
    @Test fun eachCardIsItsOwnPerson() {
        assertEquals(setOf(a.toSet(), b.toSet(), c.toSet()), CardReader.apart(a + b + c).map { it.toSet() }.toSet())
        assertEquals(1, CardReader.apart(a).size)
    }
    @Test fun oneCardInTwoColumnsStaysWhole() {
        val one = card(100, 100, "Maria Lopez", "Head of Sales", "Brightwave Solar") + card(900, 100, "+1 (312) 555-0147", "maria.lopez@brightwave.example", "200 Main Street, Chicago")
        assertEquals(1, CardReader.apart(one).size)
    }

    /** An e-mail signature typed or pasted: title and company from one line, no sign-off, and every number. */
    @Test fun aSignatureGivesTheCompanyAndEveryNumber() {
        val c = com.handytools.app.tools.power.CaptureClassifier.contact("Priya Shah\nDesign Lead, Studio Nine\n\n+1 415 555 0134\n(312) 555-0142\npriya@studio.example\nSent from my phone")
        org.junit.Assert.assertEquals("Priya Shah", c.name); org.junit.Assert.assertEquals("Design Lead", c.title); org.junit.Assert.assertEquals("Studio Nine", c.company); org.junit.Assert.assertEquals(2, c.phones.size); org.junit.Assert.assertEquals(listOf("priya@studio.example"), c.emails)
    }
    /** A line to call somebody is no place, and a to-do list gives the line with the day, not one line's day with another's words. */
    @Test fun aPhoneCallIsNoPlace() {
        val c = com.handytools.app.tools.power.CaptureClassifier
        val list = c.asEvent("To do\n- call Dr. Marlow's office (630) 555-0142\n- return the boots by 28 November 2027\n- buy milk"); org.junit.Assert.assertEquals("", list.venue); org.junit.Assert.assertTrue(list.event, "boots" in list.event && "2027" !in list.event)
        val two = c.asEvent("- return the boots by 28 November 2027\n- parents' evening 3 December 2027 at 6:30 PM\n- call the bank"); org.junit.Assert.assertTrue(two.event, "parents" in two.event); org.junit.Assert.assertEquals(java.time.LocalDateTime.of(2027, 12, 3, 18, 30), java.time.Instant.ofEpochMilli(two.startMs!!).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime())
        val flyer = c.asEvent("Autumn Craft Fair\nSaturday, October 9, 2027\n10 AM - 4 PM\nRiverside Community Hall\nCall (630) 555-0170 for a table"); org.junit.Assert.assertEquals("Riverside Community Hall", flyer.venue); org.junit.Assert.assertEquals("Autumn Craft Fair", flyer.event)
        org.junit.Assert.assertEquals("", c.asEvent("Dentist\nApril 6, 2027 at 3:15 PM\nCall Dr. Park's office on 630 555 0188").venue)
    }
}

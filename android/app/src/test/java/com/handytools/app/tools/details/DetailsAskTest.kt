package com.handytools.app.tools.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Twin of iOS DetailsAskTests: the link format the web page reads, and replies in every form they arrive. */
class DetailsAskTest {
    private fun pack(json: String) = DetailsAsk.b64url(json.toByteArray())

    @Test fun theAskLinkCarriesTheRequestAfterTheHash() {
        val a = DetailsAsk.Ask("ab12", "Manan", "Priya", false, listOf("birthday", "phone"))
        val link = DetailsAsk.askLink(a)
        assertTrue(link.startsWith(DetailsAsk.PAGE + "#a="))
        val json = String(DetailsAsk.unb64url(link.substringAfter("#a="))!!)
        assertEquals("""{"v":1,"id":"ab12","from":"Manan","to":"Priya","k":"personal","f":["birthday","phone"]}""", json)
        val m = DetailsAsk.parseFlat(json)!!
        assertEquals("Manan", m["from"]); assertEquals("1", m["v"])
        assertTrue(DetailsAsk.message(a, link).contains("birthday and phone"))
    }

    @Test fun aReplyFromThePageOrTheAppLink() {
        val p = pack("""{"v":1,"id":"ab12","k":"personal","name":"Priya Shah","birthday":"-03-14","phone":"+1 415 555 0100","email":"priya@example.com","note":"Text, don't call"}""")
        for (text in listOf("tenzy://details?d=$p", "Here are my details, Priya. Tap to save them: https://manan99991.github.io/tenzy/d.html#r=$p")) {
            val r = DetailsAsk.reply(text)!!
            assertEquals("Priya Shah", r.name)
            assertEquals(Triple(null, 3, 14), r.birthdayParts)
            assertEquals("+1 415 555 0100", r.phone)
            assertEquals("ab12", r.id)
            assertEquals("Text, don't call", r.note)
        }
    }

    @Test fun unicodeAndEscapesSurvive() {
        val r = DetailsAsk.reply("tenzy://details?d=" + pack("""{"name":"Zoë \"Z\" Müller","address":"1 Rue de l’Église\nParis","birthday":"1990-02-30"}"""))!!
        assertEquals("Zoë \"Z\" Müller", r.name)
        assertEquals("1 Rue de l’Église Paris", r.address)
        assertEquals(Triple(1990, 2, 30), r.birthdayParts)
    }

    @Test fun junkIsRefused() {
        assertNull(DetailsAsk.reply("tenzy://details?d=!!!"))
        assertNull(DetailsAsk.reply("tenzy://details?d=" + pack("""{"birthday":"13/45"}""")))
        assertNull(DetailsAsk.reply("tenzy://details?d=" + pack("not json")))
        assertNull(DetailsAsk.reply("just a message"))
        val bad = DetailsAsk.reply("tenzy://details?d=" + pack("""{"name":"A B","birthday":"2000-13-01"}""")) !!
        assertNull(bad.birthday)
    }

    @Test fun longFieldsAreClipped() {
        val r = DetailsAsk.reply("tenzy://details?d=" + pack("""{"name":"${"x".repeat(300)}"}"""))!!
        assertEquals(80, r.name!!.length)
    }
}

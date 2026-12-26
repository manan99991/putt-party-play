package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** formats-100: each small reader on a hand-made file, and every reader on junk (null, never a throw). */
class FormatReadersTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun namesKindsByTheirBytes() {
        assertEquals("psd", FormatReaders.extOf("8BPS".toByteArray() + b(0, 1, 0, 0)))
        assertEquals("ttf", FormatReaders.extOf(b(0, 1, 0, 0, 0, 10)))
        assertEquals("otf", FormatReaders.extOf("OTTO".toByteArray() + b(0, 9)))
        assertEquals("woff", FormatReaders.extOf("wOFF".toByteArray()))
        assertEquals("ico", FormatReaders.extOf(b(0, 0, 1, 0, 2, 0)))
        assertEquals("mid", FormatReaders.extOf("MThd".toByteArray() + b(0, 0, 0, 6)))
        assertEquals("rar", FormatReaders.extOf("Rar!".toByteArray() + b(0x1A, 7, 1, 0)))
        assertEquals("jxl", FormatReaders.extOf(b(0xFF, 0x0A, 0, 0)))
        assertEquals("mobi", FormatReaders.extOf(ByteArray(60) + "BOOKMOBI".toByteArray()))
        assertNull(FormatReaders.extOf(b(0x89, 0x50, 0x4E, 0x47)))   // PNG is FileSniff's
        assertNull(FormatReaders.extOf(ByteArray(0)))
    }

    @Test fun photoshopFlatPicture() {
        val w = 3; val h = 2
        val head = java.io.ByteArrayOutputStream().apply {
            write("8BPS".toByteArray()); write(b(0, 1)); write(ByteArray(6)); write(b(0, 3))
            write(b(0, 0, 0, h)); write(b(0, 0, 0, w)); write(b(0, 8)); write(b(0, 3))
            repeat(3) { write(ByteArray(4)) }            // colour mode, resources, layers: empty
            write(b(0, 0))                               // raw
            write(ByteArray(w * h) { 200.toByte() }); write(ByteArray(w * h) { 100.toByte() }); write(ByteArray(w * h) { 50.toByte() })
        }.toByteArray()
        val p = FormatReaders.psd(head)!!
        assertEquals(3, p.width); assertEquals(2, p.height)
        assertEquals(0xFFC86432.toInt(), p.argb[0])
        assertNull(FormatReaders.psd("8BPS".toByteArray() + ByteArray(10)))   // cut short: null, no throw
    }

    @Test fun calendarContactsMailSubtitlesMaps() {
        val ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nDTSTART:20261228T150000Z\r\nSUMMARY:Team sync\r\nLOCATION:Room 2\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
        FormatReaders.readable("a.ics", ics)!!.let { assertEquals("calendar", it.action); assertEquals("Team sync", it.cards[0].title); assertTrue(it.cards[0].lines[0].contains("28 Dec 2026, 15:00")) }
        val vcf = "BEGIN:VCARD\r\nFN:Ana Sample\r\nTEL:+1 555 0100\r\nEND:VCARD\r\nBEGIN:VCARD\r\nN:Sample;Ben;;;\r\nEND:VCARD\r\n"
        FormatReaders.readable("x.vcf", vcf)!!.let { assertEquals(2, it.cards.size); assertEquals("Ben Sample", it.cards[1].title); assertEquals("contacts", it.action) }
        val eml = "From: Ana <a@x.com>\r\nSubject: =?UTF-8?B?SGVsbG8gZnJvbSBUZW56eQ==?=\r\nContent-Type: multipart/alternative; boundary=\"b1\"\r\n\r\n--b1\r\n" +
            "Content-Type: text/plain; charset=utf-8\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\nHi =C3=A9t=C3=A9\r\n--b1--\r\n"
        FormatReaders.readable("m.eml", eml)!!.let { assertEquals("Hello from Tenzy", it.cards[0].title); assertTrue(it.cards[0].lines.last().contains("Hi été")) }
        FormatReaders.readable("s.srt", "1\n00:00:01,000 --> 00:00:03,000\nHello.\n")!!.let { assertEquals("Hello.", it.cards[0].lines[0]) }
        val gpx = "<?xml version=\"1.0\"?><gpx><trk><name>Walk</name><trkseg><trkpt lat=\"41.70\" lon=\"-88.20\"/><trkpt lat=\"41.71\" lon=\"-88.21\"/></trkseg></trk></gpx>"
        FormatReaders.readable("w.gpx", gpx)!!.let { assertEquals("Walk", it.cards[0].title); assertTrue(it.cards[0].lines[0].contains("1.39 km")) }
        FormatReaders.readable("p.kml", "<kml><Placemark><name>Park</name><Point><coordinates>-88.2,41.7,0</coordinates></Point></Placemark></kml>")!!
            .let { assertEquals("41.7, -88.2", it.cards[0].lines[0]) }
        assertNull(FormatReaders.readable("notes.txt", "just some words"))
    }

    @Test fun isoDiscListing() {
        val S = 2048
        val img = ByteArray(21 * S)
        fun put(at: Int, v: ByteArray) = System.arraycopy(v, 0, img, at, v.size)
        fun le(v: Int) = b(v and 0xFF, v shr 8 and 0xFF, v shr 16 and 0xFF, v shr 24 and 0xFF)
        fun rec(lba: Int, size: Int, dir: Boolean, name: ByteArray): ByteArray {
            val len = 33 + name.size + (1 - name.size % 2)
            return ByteArray(len).also { r -> r[0] = len.toByte(); System.arraycopy(le(lba), 0, r, 2, 4); System.arraycopy(le(size), 0, r, 10, 4); r[25] = if (dir) 2 else 0; r[32] = name.size.toByte(); System.arraycopy(name, 0, r, 33, name.size) }
        }
        put(16 * S, b(1) + "CD001".toByteArray()); put(16 * S + 156, rec(18, S, true, b(0)))
        put(18 * S, rec(18, S, true, b(0)) + rec(18, S, true, b(1)) + rec(19, 18, false, "README.TXT;1".toByteArray()))
        val files = FormatReaders.isoFiles({ o, l -> if (o + l <= img.size) img.copyOfRange(o.toInt(), (o + l).toInt()) else null })!!
        assertEquals(listOf(FormatReaders.DiscFile("README.TXT", 18, 19L * 2048)), files)
        assertTrue(FormatReaders.isIso(img.copyOf(32774)))
        assertNull(FormatReaders.isoFiles({ _, _ -> ByteArray(2048) }))
    }

    @Test fun junkNeverThrows() {
        val r = java.util.Random(7)
        repeat(200) {
            val junk = ByteArray(r.nextInt(4000)).also { r.nextBytes(it) }
            FormatReaders.extOf(junk); FormatReaders.psd("8BPS".toByteArray() + junk); FormatReaders.woffToSfnt("wOFF".toByteArray() + junk)
            FormatReaders.isoFiles({ o, l -> if (o + l <= junk.size) junk.copyOfRange(o.toInt(), (o + l).toInt()) else null })
            listOf("a.ics", "a.vcf", "a.eml", "a.srt", "a.gpx", "a.kml").forEach { FormatReaders.readable(it, String(junk, Charsets.ISO_8859_1)) }
        }
        assertNotNull(FormatReaders.readable("a.vtt", "WEBVTT\n\n00:01.000 --> 00:02.000\nhi\n"))
    }

    @Test fun iworkWordsFromIwa() {
        assertEquals("abcabcabc", String(FormatReaders.snappy(b(9, 8, 'a'.code, 'b'.code, 'c'.code, 9, 3))!!))
        val words = "Hello from a Pages body.".toByteArray()
        val inner = b(0x1A, words.size) + words                       // field 3, string
        val msg = b(0x0A, inner.size) + inner + b(0x10, 5)              // field 1 (message), field 2 varint
        val snap = b(msg.size, (msg.size - 1) shl 2) + msg               // one literal
        val iwa = b(0, snap.size, 0, 0) + snap
        assertEquals("Hello from a Pages body.", FormatReaders.iworkText(FormatReaders.iwa(iwa)!!))
        assertNull(FormatReaders.iwa(b(1, 2, 3, 4, 5)))
        val r = java.util.Random(3)
        repeat(200) { val j = ByteArray(r.nextInt(3000)).also { r.nextBytes(it) }; FormatReaders.snappy(j); FormatReaders.iworkText(j); FormatReaders.iwa(b(0) + j) }
    }
}

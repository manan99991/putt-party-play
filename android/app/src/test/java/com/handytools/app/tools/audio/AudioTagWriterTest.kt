package com.handytools.app.tools.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Name My Audio's tags, written and read back on real file layouts — and the sound is still found afterwards. */
class AudioTagWriterTest {
    private val cover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 0xFF.toByte(), 0xD9.toByte())
    private val tags = AudioTagWriter.Tags("Plumber quote for kitchen sink", "Voice recording", "Recordings · December 2026", cover)

    private fun be32(v: Int) = ByteBuffer.allocate(4).putInt(v).array()
    private fun box(type: String, body: ByteArray) = be32(body.size + 8) + type.toByteArray() + body

    /** ftyp, then moov (with an old udta and an stco pointing into mdat), then mdat — or mdat first when [mdatFirst]. */
    private fun mp4(mdatFirst: Boolean): Pair<ByteArray, ByteArray> {
        val sound = ByteArray(64) { (it * 3).toByte() }
        val ftyp = box("ftyp", "M4A ".toByteArray() + be32(0) + "isom".toByteArray())
        fun moov(off1: Int, off2: Int): ByteArray {
            val stco = box("stco", be32(0) + be32(2) + be32(off1) + be32(off2))
            val stbl = box("stbl", stco)
            val trak = box("trak", box("mdia", box("minf", stbl)))
            val oldUdta = box("udta", box("meta", ByteArray(4) + box("ilst", ByteArray(0))))
            return box("moov", box("mvhd", ByteArray(20)) + trak + oldUdta)
        }
        val mdatHeader = 8
        return if (mdatFirst) {
            val mdatStart = ftyp.size
            val m = moov(mdatStart + mdatHeader, mdatStart + mdatHeader + 32)
            (ftyp + box("mdat", sound) + m) to sound
        } else {
            val probe = moov(0, 0)
            val mdatStart = ftyp.size + probe.size
            val m = moov(mdatStart + mdatHeader, mdatStart + mdatHeader + 32)
            (ftyp + m + box("mdat", sound)) to sound
        }
    }

    @Test fun m4aTagsAreWrittenAndTheSoundIsStillFound() {
        for (mdatFirst in listOf(false, true)) {
            val (file, sound) = mp4(mdatFirst)
            val out = AudioTagWriter.retagMp4(file, tags)!!
            val back = AudioTagWriter.parseMp4(out)!!
            assertEquals(tags.title, back.title); assertEquals(tags.artist, back.artist); assertEquals(tags.album, back.album)
            assertArrayEquals(cover, back.cover)
            val offs = AudioTagWriter.chunkOffsets(out)
            assertEquals(2, offs.size)
            assertArrayEquals("first chunk still points at the sound (mdat first: $mdatFirst)", sound.copyOfRange(0, 32), out.copyOfRange(offs[0].toInt(), offs[0].toInt() + 32))
            assertArrayEquals(sound.copyOfRange(32, 64), out.copyOfRange(offs[1].toInt(), offs[1].toInt() + 32))
            // Tagging twice replaces, never stacks.
            val twice = AudioTagWriter.retagMp4(out, tags.copy(title = "Second"))!!
            assertEquals("Second", AudioTagWriter.parseMp4(twice)!!.title)
            assertEquals(out.size - tags.title.length + "Second".length, twice.size)
        }
    }

    @Test fun brokenOrFragmentedMp4IsLeftAlone() {
        assertNull(AudioTagWriter.retagMp4(ByteArray(10), tags))
        val (file, _) = mp4(false)
        assertNull("trailing junk means it isn't a clean MP4", AudioTagWriter.retagMp4(file + byteArrayOf(1, 2, 3), tags))
    }

    @Test fun mp3GetsAFreshId3TagAndKeepsItsSound() {
        val audio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x64, 1, 2, 3, 4, 5, 6)
        val first = AudioTagWriter.retagMp3(audio, tags)
        val back = AudioTagWriter.parseId3(first)!!
        assertEquals(tags.title, back.title); assertEquals(tags.artist, back.artist); assertEquals(tags.album, back.album)
        assertArrayEquals(cover, back.cover)
        assertArrayEquals(audio, first.copyOfRange(AudioTagWriter.id3Length(first), first.size))
        // An old tag is replaced, not stacked; non-English titles survive.
        val again = AudioTagWriter.retagMp3(first, AudioTagWriter.Tags("会議のメモ", "", ""))
        assertEquals("会議のメモ", AudioTagWriter.parseId3(again)!!.title)
        assertArrayEquals(audio, again.copyOfRange(AudioTagWriter.id3Length(again), again.size))
        assertNull(AudioTagWriter.parseId3(audio))
    }

    @Test fun udtaHoldsAnItunesMetaHandler() {
        val u = AudioTagWriter.ilstUdta(tags)
        val s = String(u, Charsets.ISO_8859_1)
        assertNotNull(Regex("meta.*hdlr.*mdirappl.*ilst", RegexOption.DOT_MATCHES_ALL).find(s))
        val o = ByteArrayOutputStream(); o.write(u)
        assertEquals(ByteBuffer.wrap(u, 0, 4).int, u.size)
    }
}

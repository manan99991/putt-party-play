package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 25 Dec: a damaged video through Trim, Mute or To MP4 crashed or came out empty. What can be read is saved, starting on a whole picture; nothing readable is said plainly. */
class SalvageTest {
    /** 30 pictures a second with a whole one every second, and sound between them: 10 seconds, broken after [brokenAt] pieces. */
    private fun film(seconds: Int = 10, brokenAt: Int = Int.MAX_VALUE, garbageAt: Int = -1): () -> Salvage.Piece? {
        val all = ArrayList<Salvage.Piece>()
        for (i in 0 until seconds * 30) { all += Salvage.Piece(0, i * 33_333L, 4_000, i % 30 == 0); if (i % 3 == 0) all += Salvage.Piece(1, i * 33_333L + 10, 400, true) }
        var n = 0
        return { if (n == brokenAt) throw IllegalStateException("damaged"); if (n == garbageAt) { n++; Salvage.Piece(0, 99_000_000_000L, 4_000, false) } else all.getOrNull(n++) }
    }
    private fun run(read: () -> Salvage.Piece?, from: Long = 0, to: Long = Long.MAX_VALUE, keep: MutableList<Pair<Salvage.Piece, Long>> = ArrayList()) =
        Salvage.copy(read, { p, at -> keep += p to at }, { it == 0 }, from, to)

    @Test fun aWholeFileIsCopiedWhole() {
        val kept = ArrayList<Pair<Salvage.Piece, Long>>(); val s = run(film(), keep = kept)
        assertFalse(s.damaged); assertEquals(300, s.pictures); assertEquals(400, s.pieces); assertTrue(s.usable)
        assertEquals("times only go forward per track", kept.groupBy { it.first.track }.values.map { l -> l.map { it.second } }.map { it == it.sorted() }, listOf(true, true))
    }

    @Test fun aBrokenFileKeepsEverythingBeforeTheBreak() {
        val s = run(film(brokenAt = 200))
        assertTrue(s.damaged); assertTrue(s.usable); assertEquals(200, s.pieces)
        assertTrue("about five seconds were saved: ${s.seconds}", s.seconds in 4.5..5.1)
    }

    @Test fun aLeapInTimeIsWhereItStops() {
        val s = run(film(garbageAt = 100))
        assertTrue(s.damaged); assertEquals(100, s.pieces)
    }

    @Test fun nothingReadableIsNothingSaved() {
        val s = run({ throw IllegalStateException("damaged") })
        assertTrue(s.damaged); assertFalse("never an empty file", s.usable)
        assertFalse(run({ null }).usable)
        assertFalse("sound alone isn't a video", run(sequenceOf(Salvage.Piece(1, 0, 10, true)).iterator().let { i -> { if (i.hasNext()) i.next() else null } }).usable)
    }

    @Test fun aCutStartsOnAWholePictureAndEndsInTime() {
        val kept = ArrayList<Pair<Salvage.Piece, Long>>()
        // As the phone's reader is moved to the whole picture before 2.5 s (at 2 s), then read to 6 s.
        val all = film(); repeat(60 + 20) { all() }
        val s = run(all, from = 2_500_000, to = 6_000_000, keep = kept)
        assertTrue(kept.first().first.whole && kept.first().first.track == 0)
        assertEquals("starts at nought", 0L, kept.first().second)
        assertTrue(kept.all { it.first.us < 6_000_000 }); assertTrue(s.seconds in 3.9..4.0)
    }

    @Test fun aSizeThatCantBeIsDamage() = assertTrue(run(sequenceOf(Salvage.Piece(0, 0, 4_000, true), Salvage.Piece(0, 33_333, -5, false)).iterator().let { i -> { if (i.hasNext()) i.next() else null } }).damaged)
}

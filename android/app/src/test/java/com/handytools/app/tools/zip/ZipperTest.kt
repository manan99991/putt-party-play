package com.handytools.app.tools.zip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Make a Zip's plain rules (the iPhone's ZipPrep tests). */
class ZipperTest {
    @Test fun photosEmailAndNames() {
        assertTrue(Zipper.isPhoto("IMG_0042.HEIC")); assertTrue(Zipper.isPhoto("a.jpg"))
        assertFalse("a GIF keeps its animation", Zipper.isPhoto("fun.gif")); assertFalse(Zipper.isPhoto("notes.pdf"))
        assertEquals("IMG_0042.jpg", Zipper.jpegName("IMG_0042.HEIC")); assertEquals("Photo.jpg", Zipper.jpegName(".png"))
        assertNull(Zipper.emailNote(24_000_000)); assertTrue(Zipper.emailNote(26_000_000)!!.startsWith("Over 25 MB"))
        assertEquals("1.5 MB", Zipper.size(1_500_000)); assertEquals("12 KB", Zipper.size(12_000)); assertEquals("900 B", Zipper.size(900))
    }

    /** 21 Dec: a zip of songs over 25 MB said "Turn on Make photos smaller", a switch that isn't even shown for them. */
    @Test fun theEmailNoteOnlyMentionsPhotosWhenThereAreSome() {
        assertTrue(Zipper.emailNote(30_000_000, hasPhotos = true)!!.contains("Make photos smaller"))
        assertFalse(Zipper.emailNote(30_000_000, hasPhotos = false)!!.contains("photos"))
        assertNull(Zipper.emailNote(24_000_000, hasPhotos = true))
    }

    /** 24 Dec (iPhone Group B): folders keep their place in the zip; several zips for email, 18 MB each, every file in one. */
    @Test fun foldersAndPartsForEmail() {
        assertEquals(listOf("Trip/day 1/a.jpg", "Trip/day 1/a (2).jpg", "b.txt"), Zipper.uniqueNames(listOf("Trip/day 1/a.jpg", "Trip/day 1/a.jpg", "../b.txt")))
        val mb = 1_000_000L
        assertEquals(listOf(listOf(0, 1, 3), listOf(2), listOf(4)), Zipper.parts(listOf(8 * mb, 9 * mb, 12 * mb, 1 * mb, 40 * mb)))
        val all = Zipper.parts(List(30) { 5 * mb }).flatten().sorted(); assertEquals((0 until 30).toList(), all)
        assertTrue(Zipper.placeEditable("IMG_1.JPG")); assertFalse("HEIC can't be changed without making it again", Zipper.placeEditable("IMG_1.heic"))
    }
}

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
}

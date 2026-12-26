package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoPageTest {
    @Test fun theBestPartIsWhereMostHappens() {
        val quiet = List(40) { 0.1 }
        val busy = quiet.toMutableList().also { for (i in 20 until 30) it[i] = 0.9 }
        assertEquals(10.0, BestPart.bestStart(busy, quiet, 0.5, 5.0), 0.01)
        assertEquals("sound counts too", 10.0, BestPart.bestStart(quiet, busy, 0.5, 5.0), 0.01)
        assertEquals("nothing stands out: the opening", 0.0, BestPart.bestStart(quiet, quiet, 0.5, 5.0), 0.01)
        assertEquals("shorter than asked", 0.0, BestPart.bestStart(listOf(0.1, 0.9), emptyList(), 0.5, 5.0), 0.01)
    }

    @Test fun normalisedRunsFromZeroToOne() {
        assertEquals(listOf(0.0, 0.5, 1.0), BestPart.normalised(listOf(2.0, 3.0, 4.0)))
        assertEquals(listOf(0.0, 0.0), BestPart.normalised(listOf(5.0, 5.0)))
    }

    @Test fun onlyThisPhonesOwnVideosCanBeBinned() {
        assertEquals(1000000033L, OriginalVideo.idIn("content://media/picker/0/com.android.providers.media.photopicker/media/1000000033"))
        assertEquals(42L, OriginalVideo.idIn("content://media/external/video/media/42"))
        assertNull(OriginalVideo.idIn("content://media/picker/0/com.google.android.apps.photos.cloudpicker/media/77"))
        assertNull(OriginalVideo.idIn("content://com.whatsapp.provider/media/12"))
        assertNull(OriginalVideo.idIn("file:///sdcard/1.mp4"))
    }
}

package com.handytools.app.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DamagedPhotoTest {
    @Test fun aPhotoCutOffAfterItsHead() {
        assertTrue(DamagedPhoto.cutOff(true, 900, 1804, 1200)); assertFalse("a blank white page is small and whole", DamagedPhoto.cutOff(true, 13_000, 1804, 1200))
        assertFalse("a tiny icon", DamagedPhoto.cutOff(true, 600, 96, 96)); assertFalse("PNGs pack a flat colour much tighter", DamagedPhoto.cutOff(false, 2_000, 1804, 1200)); assertFalse("size unknown", DamagedPhoto.cutOff(true, -1, 1804, 1200))
    }
}

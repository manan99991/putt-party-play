package com.handytools.app.tools

import org.junit.Assert.assertEquals
import org.junit.Test

/** Names people can read, on every list of picked files. */
class FileNamesTest {
    @Test fun webEncodedNamesReadPlainly() {
        assertEquals("Jay Final Song.mp3", FileNames.clean("Jay%2520Final%2520Song.mp3"))
        assertEquals("My Song (1).m4a", FileNames.clean("My%20Song%20%281%29.m4a"))
        assertEquals("Café menü.pdf", FileNames.clean("Caf%C3%A9%20men%C3%BC.pdf"))
        assertEquals("tax form 2026.pdf", FileNames.clean("tax_form_2026.pdf"))
    }
    @Test fun ordinaryNamesAreLeftAlone() {
        assertEquals("50% off.pdf", FileNames.clean("50% off.pdf")); assertEquals("100%.txt", FileNames.clean("100%.txt"))
        assertEquals("bad%FFname.txt", FileNames.clean("bad%FFname.txt"))
        assertEquals("日本語.txt", FileNames.clean("日本語.txt")); assertEquals("", FileNames.clean(""))
    }
}

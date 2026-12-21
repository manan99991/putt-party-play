package com.handytools.app.tools

import com.handytools.app.tools.Pasted.Companion.Is
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a Paste button does with each thing people copy (21 Dec: a copied link or screenshot did nothing). */
class PastedTest {
    @Test fun aLinkCopiedFromABrowserIsWords() {
        assertEquals("as text", Is.WORDS, Pasted.kind(false, "https://example.com/recipe", null))
        assertEquals("as an address only", Is.WORDS, Pasted.kind(false, null, "https://example.com/recipe"))
    }
    @Test fun aCopiedScreenshotIsReadNotPastedAsItsAddress() {
        assertEquals(Is.PICTURE, Pasted.kind(true, null, "content://media/external/images/media/42"))
        assertEquals("the clip's text is its own address", Is.PICTURE, Pasted.kind(true, "content://media/external/images/media/42", "content://media/external/images/media/42"))
        assertEquals("no type given", Is.PICTURE, Pasted.kind(false, null, "content://com.android.providers.downloads/7"))
    }
    @Test fun plainWordsStayWords() {
        assertEquals(Is.WORDS, Pasted.kind(false, "Dinner at 7?", null))
        assertEquals(Is.NOTHING, Pasted.kind(false, "   ", null)); assertEquals(Is.NOTHING, Pasted.kind(false, null, null))
    }
}

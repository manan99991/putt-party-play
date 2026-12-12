package com.handytools.app.tools.faceemoji

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Face Emoji's taps, as on the iPhone: cover, switch, uncover; the emoji row changes one face or all. */
class FaceEmojiTest {
    private val a = FaceCover(0.1f, 0.1f, 0.2f, 0.2f, "😀")
    private val b = FaceCover(0.5f, 0.1f, 0.2f, 0.2f, "😀")

    @Test fun tapCyclesAFace() {
        var c = FaceEmoji.tap(listOf(a, b), a.id, "😀")          // covered with this one → showing
        assertNull(c[0].emoji)
        c = FaceEmoji.tap(c, a.id, "😎")                          // showing → covered with the current one
        assertEquals("😎", c[0].emoji)
        c = FaceEmoji.tap(c, a.id, "🥳")                          // another emoji → switched
        assertEquals("🥳", c[0].emoji)
    }
    @Test fun aHandAddedFaceIsRemovedNotUncovered() {
        val added = FaceEmoji.add(listOf(a, b), 0.8f, 0.8f, 1f, "😀")
        assertEquals(3, added.size); assertEquals(0.2f, added[2].w, 0.0001f)
        assertEquals(2, FaceEmoji.tap(added, added[2].id, "😀").size)
    }
    @Test fun theRowChangesThePickedFaceOrAllCovered() {
        val one = FaceEmoji.choose(listOf(a, b), a.id, "🐶")
        assertEquals("🐶", one[0].emoji); assertEquals("😀", one[1].emoji)
        val all = FaceEmoji.choose(listOf(a, b.copy(emoji = null)), null, "🐱")
        assertEquals("🐱", all[0].emoji); assertNull(all[1].emoji)
        val none = FaceEmoji.choose(listOf(a.copy(emoji = null), b.copy(emoji = null)), null, "🦄")
        assertEquals(listOf("🦄", "🦄"), none.map { it.emoji })
    }
}

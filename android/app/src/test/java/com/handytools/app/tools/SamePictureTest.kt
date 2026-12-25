package com.handytools.app.tools

import com.handytools.app.tools.spaceclean.SamePicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** The iPhone's rule for "the same picture": saved again, yes; one number changed, no. */
class SamePictureTest {
    private val w = 128; private val h = 96
    private fun picture(seed: Int) = Random(seed.toLong()).let { r -> val a = List(6) { r.nextInt(200) }; IntArray(w * h) { i -> (a[(i % w) / 22] + a[(i / w) / 17] + (i % w) / 4) / 2 } }
    @Test fun savedAgainIsTheSameAndAnotherNumberIsnt() {
        val a = picture(1); val r = Random(4); val again = IntArray(a.size) { (a[it] + r.nextInt(7) - 3).coerceIn(0, 255) }
        assertTrue(SamePicture.sameContent(a, again))
        val number = a.copyOf(); for (y in 40 until 50) for (x in 60 until 72) number[y * w + x] = 255 - number[y * w + x]
        assertFalse("a number changed in one place", SamePicture.sameContent(a, number)); assertFalse(SamePicture.sameContent(a, picture(2))); assertFalse("another height", SamePicture.sameContent(a, a.copyOf(w * 80)))
    }
    @Test fun shapesAndSets() {
        assertTrue(SamePicture.sameShape(4000 to 3000, 1600 to 1200)); assertTrue("turned by its tag", SamePicture.sameShape(4000 to 3000, 1200 to 1600)); assertFalse(SamePicture.sameShape(4000 to 3000, 1600 to 1000))
        assertEquals("one that only matches a match isn't in the set", listOf(listOf(0, 1), listOf(2, 4)), SamePicture.groups(5, listOf(0 to 1, 1 to 2, 2 to 4)))
        val r = Random(9); val base = SamePicture.Hash(r.nextLong(), r.nextLong()); val near = SamePicture.Hash(base.across xor 0b1011L, base.down xor (1L shl 40)); val far = SamePicture.Hash(r.nextLong(), r.nextLong())
        assertEquals(listOf(0 to 2), SamePicture.nearPairs(listOf(base, far, near)))
    }
}

package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** Translate (iPhone 24 Dec): the way is worked out from the words; earlier translations kept, the same again moved up, stars stay. */
class TranslateHistoryTest {
    private fun i(n: Int, star: Boolean = false) = TranslateHistory.Item("$n", "en", "es", "text $n", "texto $n", n.toLong(), star)

    @Test fun whichWayFromTheWords() {
        assertEquals(Triple("en", "es", null), TranslateEngine.pick("en", "en", "es"))
        assertEquals("written in the To language: the other way round", Triple("es", "en", "es"), TranslateEngine.pick("es", "en", "es"))
        assertEquals(Triple("fr", "es", "fr"), TranslateEngine.pick("fr", "en", "es"))
        assertEquals("too few words to tell: as picked", Triple("en", "es", null), TranslateEngine.pick(null, "en", "es"))
    }

    @Test fun keptAndFound() {
        var l = listOf(i(2, star = true), i(1))
        l = TranslateHistory.added(l, i(2).copy(id = "new"))
        assertEquals(listOf("new", "1"), l.map { it.id }); assertEquals(true, l[0].star)
        val many = (1..205).fold(listOf(i(0, star = true))) { a, n -> TranslateHistory.added(a, i(n), most = 200) }
        assertEquals(201, many.size); assertEquals(true, many.any { it.id == "0" })
        assertEquals(listOf("0"), TranslateHistory.found(many, "text 0").map { it.id })
        assertEquals("0", TranslateHistory.found(many, "").first().id)
    }
}

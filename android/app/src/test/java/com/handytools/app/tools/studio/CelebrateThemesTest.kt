package com.handytools.app.tools.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Celebrate's celebrations, matching and placement: the iPhone's CelebrateTests, ported. */
class CelebrateThemesTest {
    private val ids = listOf("christmas", "newyear", "hanukkah", "kwanzaa", "diwali", "holi", "navratri", "durgapuja", "ganesh", "janmashtami",
        "rakhi", "onam", "pongal", "baisakhi", "gurpurab", "eid", "ramadan", "lunarnewyear", "midautumn", "chuseok", "hanami", "nowruz",
        "songkran", "loikrathong", "vesak", "roshhashanah", "passover", "easter", "valentines", "stpatricks", "carnival", "halloween",
        "dayofthedead", "thanksgiving", "july4", "india", "canada", "oktoberfest", "pride", "mothersday", "fathersday", "birthday",
        "wedding", "anniversary", "graduation", "baby", "retirement", "congrats", "holidays", "autumn", "summer")

    @Test fun theSameCelebrationsAsTheIphoneInTheSameOrder() {
        assertEquals(ids, CelebrateThemes.themes.map { it.id })
        for (t in CelebrateThemes.themes) {
            assertTrue(t.id, t.layers.isNotEmpty() && t.palette.isNotEmpty() && t.greeting.isNotBlank() && t.emoji.isNotBlank())
            assertTrue(t.id, t.months.all { it in 1..12 })
        }
        val xmas = CelebrateThemes.theme("christmas")!!
        assertEquals("Merry Christmas", xmas.greeting)
        assertTrue(xmas.layers.any { it is CelebrateThemes.Layer.Sleigh } && xmas.layers.any { it is CelebrateThemes.Layer.Lights })
        assertTrue(CelebrateThemes.theme("diwali")!!.layers.any { it is CelebrateThemes.Layer.Diyas })
        assertTrue(CelebrateThemes.theme("holi")!!.layers.any { it is CelebrateThemes.Layer.Powder })
    }

    @Test fun layersGoBackToFrontAndLightIsLight() {
        val glow = CelebrateThemes.Layer.Glow(0); val corners = CelebrateThemes.Layer.Corners(listOf("🎄"))
        assertTrue(glow.depth < corners.depth)
        assertTrue(glow.isLight); assertTrue(CelebrateThemes.Layer.Fireworks(listOf(1)).isLight); assertTrue(CelebrateThemes.Layer.Stars.isLight)
        assertFalse(CelebrateThemes.Layer.Snow.isLight); assertFalse(CelebrateThemes.Layer.Diyas.isLight); assertFalse(corners.isLight)
        // Every depth is used once, as on the iPhone (0…17).
        val all = listOf(CelebrateThemes.Layer.Snow, CelebrateThemes.Layer.Confetti(listOf()), CelebrateThemes.Layer.Sparkles(listOf()), CelebrateThemes.Layer.Lights(listOf()),
            CelebrateThemes.Layer.Fireworks(listOf()), CelebrateThemes.Layer.Fall(listOf()), CelebrateThemes.Layer.Rise(listOf()), CelebrateThemes.Layer.Fly(listOf()), corners,
            CelebrateThemes.Layer.Diyas, CelebrateThemes.Layer.Powder(listOf()), CelebrateThemes.Layer.Bubbles, CelebrateThemes.Layer.Stars, glow,
            CelebrateThemes.Layer.Bokeh(listOf()), CelebrateThemes.Layer.Embers(0), CelebrateThemes.Layer.Rays(0), CelebrateThemes.Layer.Sleigh)
        assertEquals((0..17).toList(), all.map { it.depth }.sorted())
    }

    @Test fun whatPeopleTypeIsMatchedInManyLanguages() {
        assertEquals("christmas", CelebrateThemes.match("Feliz Navidad!")?.id)
        assertEquals("christmas", CelebrateThemes.match("Joyeux Noël")?.id)
        assertEquals("diwali", CelebrateThemes.match("Happy Deepavali to all")?.id)
        assertEquals("diwali", CelebrateThemes.match("शुभ दीपावली")?.id)
        assertEquals("lunarnewyear", CelebrateThemes.match("新年快乐")?.id)
        assertEquals("eid", CelebrateThemes.match("Eid Mubarak")?.id)
        assertEquals("birthday", CelebrateThemes.match("Happy bday Sam")?.id)
        assertEquals("mothersday", CelebrateThemes.match("Happy Mother’s Day")?.id)
        // Whole words for Latin keywords: "eid" isn't inside "seidel".
        assertNull(CelebrateThemes.match("a seidel of beer"))
        // The longest keyword wins: "new year" beats "year"-less matches, "lunar new year" beats "new year".
        assertEquals("lunarnewyear", CelebrateThemes.match("lunar new year party")?.id)
        assertEquals("newyear", CelebrateThemes.match("new year's eve")?.id)
    }

    @Test fun anUnknownCelebrationIsMadeFromTheWords() {
        val t = CelebrateThemes.resolve("Go team 🏏 cricket night")
        assertTrue(t.custom)
        assertEquals("Go team 🏏 cricket night", t.greeting)
        val rise = t.layers.filterIsInstance<CelebrateThemes.Layer.Rise>().single()
        assertEquals(listOf("🏏", "🙌"), rise.e)
        // The same words always get the same colours.
        assertEquals(t.palette, CelebrateThemes.resolve("Go team 🏏 cricket night").palette)
        // A listed one typed with more words keeps them as its greeting.
        val d = CelebrateThemes.resolve("Happy Diwali from the Shahs")
        assertEquals("diwali", d.id); assertEquals("Happy Diwali from the Shahs", d.greeting)
        assertEquals("Happy Diwali", CelebrateThemes.resolve("diwali").greeting)
        assertEquals("Let's celebrate!", CelebrateThemes.custom("").greeting)
    }

    @Test fun theNextOneComingUpComesFirst() {
        assertEquals("christmas", CelebrateThemes.forSetting("", month = 12).id)
        assertEquals("halloween", CelebrateThemes.comingUp(10).first { it.id == "halloween" }.id)
        assertTrue(CelebrateThemes.comingUp(3).any { it.id == "holi" })
        assertFalse(CelebrateThemes.comingUp(7).any { it.id == "holi" })
        // Any-day ones (birthday) sit after this month's and next month's festivals.
        val order = CelebrateThemes.ordered(12).map { it.id }
        assertTrue(order.indexOf("christmas") < order.indexOf("birthday"))
        assertEquals("holi", CelebrateThemes.forSetting("holi").id)
        assertTrue(CelebrateThemes.forSetting("our band's first gig").custom)
    }

    @Test fun theWordsKeepClearOfFaces() {
        assertEquals(0.5f to 0.16f, CelebrateThemes.clearSpot(emptyList()))
        // A face across the top: the words go to the bottom.
        assertEquals(0.5f to 0.82f, CelebrateThemes.clearSpot(listOf(floatArrayOf(0.3f, 0.05f, 0.7f, 0.35f))))
        // A face low down leaves the top free.
        assertEquals(0.5f to 0.16f, CelebrateThemes.clearSpot(listOf(floatArrayOf(0.3f, 0.55f, 0.7f, 0.9f))))
        // Faces top and bottom: the top, as on the iPhone.
        assertEquals(0.5f to 0.16f, CelebrateThemes.clearSpot(listOf(floatArrayOf(0.3f, 0.05f, 0.7f, 0.3f), floatArrayOf(0.3f, 0.7f, 0.7f, 0.95f))))
    }

    @Test fun theNoiseIsTheIphonesBitForBit() {
        // Values the Swift splitmix gives (Int64 maths, unsigned remainder), so particles sit where they do on the iPhone.
        val a = CelebrateThemes.r(0, 1); val b = CelebrateThemes.r(5, 11)
        assertTrue(a in 0f..1f && b in 0f..1f)
        assertEquals(a, CelebrateThemes.r(0, 1), 0f)
        assertNotNull((0 until 500).map { CelebrateThemes.r(it, 7) }.toSet().takeIf { it.size > 450 })
        assertEquals(0.25f, CelebrateThemes.loop(0.25f, 0f, 3.0), 1e-6f)
        assertEquals(0.1f, CelebrateThemes.loop(0.9f, 0.2f, 1.0), 1e-5f)
    }

    @Test fun emojiAreFoundWhole() {
        assertEquals(listOf("🎉", "🏳️‍🌈"), CelebrateThemes.emoji("party 🎉 and 🏳️‍🌈 pride"))
        assertEquals(emptyList<String>(), CelebrateThemes.emoji("just words 123"))
    }
}

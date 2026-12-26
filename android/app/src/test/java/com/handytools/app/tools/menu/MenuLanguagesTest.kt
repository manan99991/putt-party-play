package com.handytools.app.tools.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** 26 Dec, Manan: "Read a menu" failed on every Chinese and other non-English menu. Prices with thousands (원, đ),
 *  baht, roubles, and headings in scripts without capitals. Same cases as the iPhone's WhatIsThisMenuTests. */
class MenuLanguagesTest {
    @Test fun thousandsInAPriceAreThousands() {
        assertEquals(9000.0, MenuReader.priceValue("9,000")!!, 0.001)
        assertEquals(55000.0, MenuReader.priceValue("55.000")!!, 0.001)
        assertEquals(12.5, MenuReader.priceValue("12,50")!!, 0.001)
        assertEquals(9000.0, MenuReader.splitPrice("비빔밥 ........ 9,000원")!!.value, 0.001)
        assertEquals(55000.0, MenuReader.splitPrice("Phở bò tái ..... 55.000đ")!!.value, 0.001)
        assertEquals(60.0, MenuReader.splitPrice("ผัดไทย ...... 60 บาท")!!.value, 0.001)
        assertEquals(350.0, MenuReader.splitPrice("Борщ ...... 350 ₽")!!.value, 0.001)
        assertEquals("Борщ", MenuReader.splitPrice("Борщ ...... 350 ₽")!!.name)
        assertEquals(6.5, MenuReader.splitPrice("Patatas bravas ...... 6,50 €")!!.value, 0.001)
    }

    @Test fun menusInManyLanguagesParse() {
        val cases = listOf(
            Triple("ko", listOf("식사", "비빔밥 9,000원", "김치찌개 8,000원", "불고기 15,000원", "분식", "떡볶이 5,000원"), 4),
            Triple("vi", listOf("Món chính", "Phở bò tái 55.000đ", "Bún chả 50.000đ", "Bánh xèo 40.000đ"), 3),
            Triple("th", listOf("อาหารจานเดียว", "ผัดไทย 60 บาท", "ข้าวผัดกุ้ง 70 บาท", "ต้มยำกุ้ง 120 บาท"), 3),
            Triple("hi", listOf("मुख्य व्यंजन", "पनीर बटर मसाला ₹240", "दाल मखनी ₹180", "बटर नान ₹45"), 3),
            Triple("ru", listOf("Супы", "Борщ 350 ₽", "Солянка 390 ₽", "Пельмени 420 ₽"), 3),
            Triple("ja", listOf("麺類", "醤油ラーメン 850円", "味噌ラーメン 900円", "餃子 450円"), 3),
            Triple("zh", listOf("热菜", "宫保鸡丁 38元", "麻婆豆腐 26元", "回锅肉 36元"), 3),
        )
        for ((lang, lines, n) in cases) {
            val dishes = MenuReader.parse(lines).filter { !it.note && it.price != null }
            assertEquals(lang + ": " + dishes.map { it.name }, n, dishes.size)
            assertFalse("$lang: heading is a section", dishes.first().section.isEmpty())
        }
    }

    @Test fun vowelSignsAreNotNoise() {
        assertFalse(MenuReader.isJunk("गुलाब जामुन"))
        assertFalse(MenuReader.isJunk("ข้าวเหนียวมะม่วง"))
    }
}

package com.handytools.app.tools.menu

import com.handytools.app.tools.menu.MenuReader.Box
import com.handytools.app.tools.menu.MenuReader.Diet
import com.handytools.app.tools.menu.MenuReader.Flag
import com.handytools.app.tools.menu.MenuReader.R
import com.handytools.app.tools.menu.MenuReader.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The iPhone's menu tests (EngineTests, MenuBoardTests, GuideMenuReceiptTests), on Android's port of the reader. */
class MenuReaderTest {
    @Test fun findsDishesPricesAndWhatsInThem() {
        val menu = """
        STARTERS
        Garlic Bread ........ 5.50
        toasted sourdough, garlic butter
        Calamari Fritti 8.90
        crispy squid, lemon aioli
        Grilled Salmon
        14.50
        MAINS
        Margherita Pizza (v) €12
        tomato, mozzarella, basil
        Pad Thai with Prawns 15
        rice noodles, peanuts, egg
        POSTRES
        Tarta de queso 6,50 €
        Pollo al ajillo 11
        """.trimIndent().split("\n")
        val items = MenuReader.parse(menu)
        assertEquals(listOf("Garlic Bread", "Calamari Fritti", "Grilled Salmon", "Margherita Pizza (v)", "Pad Thai with Prawns", "Tarta de queso", "Pollo al ajillo"), items.map { it.name })
        assertEquals(listOf(5.5, 8.9, 14.5, 12.0, 15.0, 6.5, 11.0), items.map { it.price })
        assertEquals("Starters", items[0].section); assertEquals("Mains", items[3].section)
        assertTrue("squid", items[1].flags.contains(Flag.SHELLFISH))
        assertTrue(items[2].flags.contains(Flag.FISH))
        assertTrue(items[3].flags.containsAll(listOf(Flag.VEGETARIAN, Flag.DAIRY, Flag.GLUTEN)))
        assertTrue(items[4].flags.containsAll(listOf(Flag.SHELLFISH, Flag.NUTS, Flag.EGG, Flag.GLUTEN)))
        assertTrue("queso is cheese", items[5].flags.contains(Flag.DAIRY))
        assertTrue("pollo is chicken", items[6].flags.containsAll(listOf(Flag.CHICKEN, Flag.MEAT)))
        assertEquals(listOf(Flag.NUTS), MenuReader.conflicts(items[4], setOf(Diet.NO_NUTS)))
        assertTrue(MenuReader.conflicts(items[3], setOf(Diet.VEGETARIAN)).isEmpty())
        assertFalse(MenuReader.conflicts(items[3], setOf(Diet.VEGAN)).isEmpty())
        assertFalse("'paneer' isn't bread", MenuReader.flags("Paneer tikka").contains(Flag.GLUTEN))
        assertEquals("EUR", MenuReader.currency(menu))
        assertNull("a year isn't a price", MenuReader.splitPrice("Since 1998"))
    }

    private fun box(t: String, x: Double, y: Double, w: Double = 0.14) = Box(t, R(x, y, w, 0.025), 0.9f)

    @Test fun aChineseMenuReadsDishesPricesAndSections() {
        val boxes = listOf(
            box("中式套餐", 0.10, 0.08, 0.12),
            box("黑椒牛肉烩饭", 0.06, 0.13), box("-----18元", 0.22, 0.13, 0.06),
            box("鸡腿饭套餐", 0.06, 0.17), box("--------18元", 0.22, 0.17, 0.07),
            box("糖醋排骨饭", 0.06, 0.21), box("-----15元", 0.22, 0.21, 0.06),
            box("以上套餐配送汤、青菜，米饭吃到饱", 0.06, 0.55, 0.22),
            box("铁板类", 0.40, 0.08, 0.08),
            box("铁板田鸡", 0.33, 0.13, 0.1), box("-----18元", 0.45, 0.13, 0.06),
            box("铁板鱿鱼", 0.33, 0.17, 0.1), box("-----15元", 0.45, 0.17, 0.06),
            box("炒饭、面类", 0.68, 0.08, 0.12),
            box("扬州炒饭", 0.60, 0.13, 0.1), box("------8元", 0.74, 0.13, 0.06),
            box("海鲜炒面", 0.60, 0.17, 0.1), box("- - - - 1 0 元", 0.74, 0.17, 0.07),
            box("剁椒鱼头", 0.60, 0.40, 0.1), box("-----20元", 0.74, 0.40, 0.06),
            box("昵图网 www.nipic.com BY:guilan", 0.05, 0.95, 0.3), box("NO:20100817213856871662", 0.75, 0.95, 0.2),
        )
        val lines = MenuReader.lines(boxes)
        assertTrue(lines.toString(), lines.contains("黑椒牛肉烩饭 -----18元"))
        val items = MenuReader.parse(lines)
        val dishes = items.filter { !it.note }
        assertEquals(listOf("黑椒牛肉烩饭", "鸡腿饭套餐", "糖醋排骨饭", "铁板田鸡", "铁板鱿鱼", "扬州炒饭", "海鲜炒面", "剁椒鱼头"), dishes.map { it.name })
        assertEquals(listOf(18.0, 18.0, 15.0, 18.0, 15.0, 8.0, 10.0, 20.0), dishes.map { it.price })
        assertEquals("中式套餐", dishes[0].section); assertEquals("铁板类", dishes[3].section); assertEquals("炒饭、面类", dishes[5].section)
        assertTrue("the set-meal line is a note", items.any { it.note && it.name.startsWith("以上套餐") })
        assertFalse("watermarks are dropped", items.any { it.name.contains("nipic") || it.name.contains("NO:") })
        assertEquals("CNY", MenuReader.currency(lines))
        assertTrue(MenuReader.needsTranslation(lines, "en"))
        assertFalse(MenuReader.needsTranslation(lines, "zh"))
    }

    @Test fun chineseDishWordsAndTheirTraps() {
        assertTrue(MenuReader.flags("黑椒牛肉烩饭").contains(Flag.BEEF))
        assertFalse("牛蛙 is bullfrog", MenuReader.flags("馋嘴牛蛙").contains(Flag.BEEF))
        assertTrue(MenuReader.flags("馋嘴牛蛙").contains(Flag.MEAT))
        assertFalse("田鸡 is frog", MenuReader.flags("铁板田鸡").contains(Flag.CHICKEN))
        assertTrue(MenuReader.flags("铁板鱿鱼").contains(Flag.SHELLFISH)); assertFalse(MenuReader.flags("铁板鱿鱼").contains(Flag.FISH))
        val yuxiang = MenuReader.flags("鱼香肉丝")
        assertFalse(yuxiang.contains(Flag.FISH)); assertTrue(yuxiang.contains(Flag.PORK))
        assertTrue(MenuReader.flags("干煸牛肉丝").contains(Flag.BEEF)); assertFalse(MenuReader.flags("干煸牛肉丝").contains(Flag.PORK))
        assertTrue(MenuReader.flags("夫妻肺片").contains(Flag.BEEF))
        assertTrue(MenuReader.flags("皮蛋豆腐").containsAll(listOf(Flag.EGG, Flag.VEGETARIAN))); assertFalse(MenuReader.flags("皮蛋豆腐").contains(Flag.VEGAN))
        assertTrue(MenuReader.flags("拍黄瓜").contains(Flag.VEGAN))
        assertTrue(MenuReader.flags("老醋花生米").contains(Flag.NUTS))
        assertTrue(MenuReader.flags("剁椒鱼头").containsAll(listOf(Flag.FISH, Flag.SPICY)))
        for (d in MenuReader.parse(listOf("麻婆豆腐 18元", "家常豆腐 18元"))) {
            assertNotNull(d.caution)
            assertEquals(Verdict.Ask(d.caution!!), MenuReader.verdict(d, setOf(Diet.VEGETARIAN)))
        }
        assertTrue(MenuReader.flags("Stir-fried fish-flavored shredded pork").contains(Flag.PORK))
        assertFalse(MenuReader.flags("Stir-fried fish-flavored shredded pork").contains(Flag.FISH))
    }

    @Test fun chineseDishesGetEnglishNames() {
        assertEquals("Spicy fish", MenuReader.gloss("香辣鱼"))
        assertEquals("Grilled shrimp", MenuReader.gloss("烤虾"))
        assertEquals("Grilled bullfrog", MenuReader.gloss("烤牛蛙"))
        assertEquals("Grilled wings", MenuReader.gloss("烤翅"))
        assertEquals("Pickled-cabbage fish", MenuReader.gloss("酸菜鱼"))
        assertEquals("Chili-poached fish", MenuReader.gloss("水煮鱼"))
        assertEquals("Soy-braised whole fish", MenuReader.gloss("红烧全鱼"))
        assertEquals("Chongqing chili chicken", MenuReader.gloss("重庆辣子鸡"))
        assertEquals("House specials", MenuReader.gloss("特色篇"))
        assertNull(MenuReader.gloss("Spicy fish"))
        assertTrue(MenuReader.flags("烤翅").contains(Flag.CHICKEN))
        assertTrue(MenuReader.flags("鱼翅").contains(Flag.FISH))
        assertEquals("Bowl of shrimp", MenuReader.gloss("盆盆虾"))
        assertEquals("West Hunan bandit-style duck", MenuReader.gloss("湘西土匪鸭"))
        val dishes = listOf("香辣鱼", "烤虾", "烤牛蛙", "烤翅", "酸菜鱼", "红烧全鱼", "重庆辣子鸡", "香辣鸡翅", "川北凉粉", "口水鸡", "夫妻肺片", "拌萝卜皮",
            "拍黄瓜", "皮蛋豆腐", "泡椒凤爪", "蒜泥白肉", "干煸牛肉丝", "红烧排骨", "糖醋排骨", "孜然羊肉", "锅包肉", "香辣小河虾", "鱼香肝尖",
            "水煮肉", "水煮牛肉", "鱼香肉丝", "回锅肉", "家常豆腐", "香干腊肉", "黑椒牛肉烩饭", "鸡腿饭套餐", "台式三杯鸡饭", "法式猪扒饭",
            "扬州炒饭", "青椒牛肉炒饭", "咖喱炒饭", "牛柳炒乌冬面", "海鲜炒米粉", "川味回锅肉", "剁椒鱼头", "花蛤豆腐汤", "鱼头豆腐汤",
            "七彩干贝羹", "皮蛋瘦肉粥", "香滑田鸡粥", "鸡汁汤面", "铁板田鸡", "铁板鱿鱼")
        assertEquals(emptyList<String>(), dishes.filter { MenuReader.gloss(it) == null })
    }

    @Test fun fitsOnlyWhenTheMenuSaysSo() {
        val d = MenuReader.parse(listOf("拍黄瓜 8元", "扬州炒饭 8元", "回锅肉 22元"))
        assertEquals(Verdict.Fits, MenuReader.verdict(d[0], setOf(Diet.VEGETARIAN)))
        assertTrue(MenuReader.verdict(d[1], setOf(Diet.VEGETARIAN)) is Verdict.Ask)
        assertEquals(Verdict.Clash(listOf(Flag.MEAT, Flag.PORK)), MenuReader.verdict(d[2], setOf(Diet.VEGETARIAN)))
        assertEquals(Verdict.Fits, MenuReader.verdict(d[2], setOf(Diet.NO_BEEF)))
        // The phone's AI can only raise a question, never make a dish safe.
        d[0].usually = setOf(Flag.FISH)
        assertTrue(MenuReader.verdict(d[0], setOf(Diet.VEGETARIAN)) is Verdict.Ask)
    }

    @Test fun pricesInMoreCurrenciesAndNoSpaces() {
        assertEquals(50.0, MenuReader.splitPrice("香辣鱼50元")!!.value, 0.0)
        assertEquals("香辣鱼", MenuReader.splitPrice("香辣鱼50元")!!.name)
        assertEquals(850.0, MenuReader.splitPrice("ラーメン 850円")!!.value, 0.0)
        assertEquals(12000.0, MenuReader.splitPrice("비빔밥 ₩12000")!!.value, 0.0)
        assertEquals("JPY", MenuReader.currency(listOf("ラーメン 850円")))
        assertEquals("CNY", MenuReader.currency(listOf("拉面 ¥25")))
        assertTrue(MenuReader.isJunk("www.nipic.com BY:guilan"))
        assertTrue(MenuReader.isJunk("** tx *"))
    }

    @Test fun aSlopedMenuBoardReadsEveryDishAndItsPrice() {
        val slope = 0.03
        fun panel(x0: Double, rows: List<Any>): List<Box> {
            val out = ArrayList<Box>(); var y = 0.20
            for (r in rows) {
                if (r is String) { out.add(Box(r, R(x0 + 0.01, y, 0.08, 0.014), slope = slope)); y += 0.022; continue }
                @Suppress("UNCHECKED_CAST") val pr = r as Pair<String, List<String>>
                val (name, prices) = pr
                out.add(Box(name, R(x0, y, 0.07, 0.011), slope = slope))
                var px = x0 + 0.105
                for (p in prices) { out.add(Box(p, R(px, y + slope * (px - x0 - 0.035), 0.035, 0.011), slope = slope)); px += 0.04 }
                y += 0.017
            }
            return out
        }
        val left = panel(0.05, listOf("Tiffins/ Dosas", "■ Idly (3 PCS)" to listOf(": $ 6.99"), "■ Plain Dosa" to listOf(": $ 10.99"),
            "■ Onion Uttapam [New]" to listOf(": $ 11.99"), "■ Chicken 65 Dosa" to listOf(": $ 12.99"), "Chaat Section",
            "■ Pani Puri (7 Pcs)" to listOf(": $ 7.99"), "■ Samosa Ragda" to listOf(": $ 7.99")))
        val right = panel(0.24, listOf("Appetizers NonVeg", "■ Chicken 65" to listOf(": $ 11.99"), "■ Chilli Chicken" to listOf(": $ 11.99"), "Dum Biryani",
            "■ Veg Biryani" to listOf("$ 13.99", "$ 39.99"), "■ Goat Dum" to listOf("$ 17.99", "$ 50.99"), "■ Kaju Biryani" to listOf("$ 14.99", "$ 42.99")))
        val items = MenuReader.parse(MenuReader.lines(left + right)).filter { !it.note }
        assertEquals(listOf("Idly (3 PCS)", "Plain Dosa", "Onion Uttapam", "Chicken 65 Dosa", "Pani Puri (7 Pcs)", "Samosa Ragda",
            "Chicken 65", "Chilli Chicken", "Veg Biryani", "Goat Dum", "Kaju Biryani"), items.map { it.name })
        assertEquals(listOf(6.99, 10.99, 11.99, 12.99, 7.99, 7.99, 11.99, 11.99, 13.99, 17.99, 14.99), items.map { it.price })
        assertEquals(listOf("Tiffins/ Dosas", "Tiffins/ Dosas", "Tiffins/ Dosas", "Tiffins/ Dosas", "Chaat Section", "Chaat Section",
            "Appetizers NonVeg", "Appetizers NonVeg", "Dum Biryani", "Dum Biryani", "Dum Biryani"), items.map { it.section })
        assertEquals("$ 13.99 / $ 39.99", items[8].priceText)
        assertEquals(listOf("New"), items[2].tags)
    }

    @Test fun aNumberInADishNameIsNotItsPrice() {
        val lines = listOf("Appetizers NonVeg", "Chicken 65 $ 11.99", "Gobi 65 $ 10.99", "Chicken 65", "Paneer 65 : $ 10.99", "Chilli Chicken $ 11.99",
            "Apollo Fish $ 12.99", "Fish 65 $ 12.99", "Chilli Shrimp $ 13.99", "Pepper Shrimp $ 13.99", "Egg 65 $ 10.99")
        assertTrue(MenuReader.strictPrices(lines))
        val items = MenuReader.parse(lines).filter { !it.note }
        assertEquals("Chicken 65", items.first().name); assertEquals(11.99, items.first().price!!, 0.0)
        assertFalse(items.any { it.price == 65.0 })
        assertEquals(9, items.size)
        assertEquals("Chicken 65", MenuReader.splitPrice("Chicken 65 11.99")!!.name)
        assertEquals(11.99, MenuReader.splitPrice("Chicken 65 11.99")!!.value, 0.0)
    }

    @Test fun aSteakhouseMenuKeepsEachDishWithItsOwnPriceAndWords() {
        val lines = """
        SOUPS
        Lobster Bisque 18 GF
        Our House-Made Lobster Bisque flavored with Sherry and garnished
        with Sweet Atlantic Lobster and House-Made Crème Fraîche
        Potato Chorizo Soup 14 GF
        Hearty Potatoes and Chorizo in a Savory Cream Broth
        SIDES
        All selections are gluten-free except Baked Mac & Cheese
        Baked Mac & Cheese 18
        Sautéed Brussels Sprouts 12-
        Grilled Asparagus 11
        PREMIUM WAGYU
        A5 Snow-Aged Wagru Saku Block 158
        CENTER OF THE PLATE
        Comboy Ribeye 95
        24 oz. short bone ribeye.
        Rack of Lamb Full 90 / Half 50
        Maine Lobster Tail Market Price
        ACCOMPANIMENTS
        Surf & Turf 30 Maître d'Hôtel Butter 7
        """.trimIndent().split("\n")
        val all = MenuReader.parse(lines)
        val items = all.filter { !it.note }
        assertEquals(listOf("Lobster Bisque", "Potato Chorizo Soup", "Baked Mac & Cheese", "Sautéed Brussels Sprouts", "Grilled Asparagus",
            "A5 Snow-Aged Wagyu Saku Block", "Cowboy Ribeye", "Rack of Lamb", "Maine Lobster Tail", "Surf & Turf", "Maître d'Hôtel Butter"), items.map { it.name })
        assertEquals(listOf(18.0, 14.0, 18.0, 12.0, 11.0, 158.0, 95.0, 90.0, null, 30.0, 7.0), items.map { it.price })
        assertEquals("Full 90 / Half 50", items[7].priceText)
        assertEquals("Market price", items[8].priceText)
        assertEquals(listOf("Gluten-free"), items[0].tags); assertFalse(items[0].flags.contains(Flag.GLUTEN))
        assertTrue(items[0].detail.startsWith("Our House-Made Lobster Bisque"))
        assertEquals("24 oz. short bone ribeye", items[6].detail)
        assertTrue(items[8].detail.isEmpty())
        assertTrue(all.any { it.note && it.name.startsWith("All selections") })
        assertEquals("Center Of The Plate", items[6].section)
    }

    @Test fun commonPriceMisreadsAreFixed() {
        assertEquals(13.99, MenuReader.splitPrice("Veg Biryanl S13.99 $ 39.99")!!.value, 0.0)
        assertEquals(54.0, MenuReader.splitPrice("Diver Seallops S4")!!.value, 0.0)
        assertEquals(50.0, MenuReader.splitPrice("Braised Short Rib 5o")!!.value, 0.0)
        assertEquals(0.99, MenuReader.splitPrice("Water S 0.99")!!.value, 0.0)
        assertNull(MenuReader.splitPrice("Since 1998"))
        assertEquals(15.99, MenuReader.splitPrice("Chicken Dum Biryani : S 15 99 $ 44.09")!!.value, 0.0)
        assertEquals(18.99, MenuReader.splitPrice("Avakai Goat Dum • 5 18.99 S 52.99")!!.value, 0.0)
        assertEquals(54.0, MenuReader.splitPrice("Diver Scallops SA")!!.value, 0.0)
        assertEquals(12.0, MenuReader.splitPrice("Cabernet Mushrooms t2")!!.value, 0.0)
        assertEquals("Full 90 / Half 50", MenuReader.splitPrice("Rack of Lamb Full 9o / Half So")!!.shown)
        assertEquals(2, MenuReader.splitDishes(MenuReader.fixPriceReads("Sauteed Onions 6 Maytag Blue Cheese Crumbles s"), false).size)
    }

    @Test fun misreadMenuWordsAreFixedAndRealWordsLeftAlone() {
        assertEquals("Cowboy Ribeye", MenuReader.fixWords("Comboy Ribeye"))
        assertEquals("Wagyu Tomahawk", MenuReader.fixWords("Wagru Tomahawk"))
        assertEquals("Maine Lobster Tail", MenuReader.fixWords("Maine Lobster Tail"))
        assertEquals("Chicken Marsala", MenuReader.fixWords("Chicken Marsala"))
        assertEquals("Paneer Tikka Masala", MenuReader.fixWords("Paneer Tikka Masala"))
        assertEquals("Pollo al ajillo", MenuReader.fixWords("Pollo al ajillo"))
        assertEquals("香辣鱼", MenuReader.fixWords("香辣鱼"))
        // With the phone's dictionary (the iPhone's checker): two-letter slips toward every menu word, real words untouched.
        assertEquals("Chicken Tikka Masala", MenuReader.fixWords("Chicken Tikka Masaal", known = emptySet()))
        assertEquals("Steakhouse Baked Potato", MenuReader.fixWords("Steskhouse Baked Potate", known = emptySet()))
        assertEquals("Chicken Tikka Masaal", MenuReader.fixWords("Chicken Tikka Masaal"))          // no dictionary: one letter only
        assertEquals("Pasty", MenuReader.fixWords("Pasty", known = setOf("pasty")))                // a real word stays
        assertEquals(listOf("masaal"), MenuReader.checkable(listOf("Chicken Tikka Masaal 12.99")))
    }

    @Test fun sectionsAndNotesOnABoard() {
        val lines = listOf("Veg Gravies •", "Includes 16 oz Pulao Rice", "Yellow Dal Tadka : $ 11.99", "Mix Vegetable Curry : $ 12.99",
            "Kadai Veg Curry : $ 12.99", "Breads", "Plain Naan : $ 2.99", "Butter Naan : $ 3.49", "Garlic Naan : $ 3.49",
            "Tandoor", "Paneer Tikka Kebab(8 PCS) : $ 12.99", "Malai Tikka (7 PCS) : $ 12.99")
        val all = MenuReader.parse(lines)
        val items = all.filter { !it.note }
        assertEquals(8, items.size)
        assertEquals(listOf("Veg Gravies", "Veg Gravies", "Veg Gravies", "Breads", "Breads", "Breads", "Tandoor", "Tandoor"), items.map { it.section })
        assertTrue(all.any { it.note && it.name == "Includes 16 oz Pulao Rice" })
    }

    @Test fun bilingualDishCardsReadOneDishEach() {
        fun b(t: String, x: Double, y: Double, w: Double) = Box(t, R(x / 1300, y / 956, w / 1300, 24.0 / 956), 0.9f)
        val boxes = listOf(
            b("蒜香蒸開邊蝦", 452.0, 158.0, 165.0), b("88", 603.0, 166.0, 32.0), b("Steamed fresh", 452.0, 186.0, 130.0), b("shrimp with garlic", 452.0, 212.0, 172.0),
            b("椒鹽開邊蝦", 690.0, 170.0, 120.0), b("Saute ed shrimp", 690.0, 200.0, 152.0), b("with pepper salt", 690.0, 226.0, 152.0),
            b("豉油皇開邊蝦", 252.0, 312.0, 135.0), b("Saute ed shrimp", 262.0, 340.0, 142.0), b("with soya sauce", 262.0, 366.0, 138.0),
            b("薑蔥蒸鮮田雞", 632.0, 312.0, 135.0), b("Steamed frog with", 630.0, 340.0, 172.0), b("ginger & onion spring", 630.0, 366.0, 206.0),
            b("豉汁蒸大鱔", 262.0, 456.0, 115.0), b("108", 383.0, 452.0, 34.0), b("Steamed Eel with", 262.0, 485.0, 152.0), b("black beans sauce", 262.0, 511.0, 166.0),
            b("椒鹽大鮮魷", 648.0, 474.0, 115.0), b("78", 773.0, 466.0, 30.0), b("Deep fried squid", 648.0, 503.0, 152.0), b("with pepper salt", 648.0, 529.0, 152.0),
            b("椒鹽田雞", 447.0, 596.0, 92.0), b("Deep fried frog", 447.0, 624.0, 150.0), b("with pepper salt", 447.0, 650.0, 152.0),
            b("椒鹽鱔件", 660.0, 618.0, 92.0), b("Deep fried Eel", 660.0, 646.0, 138.0), b("with pepper salt", 660.0, 672.0, 152.0),
            b("椒鹽白飯魚", 568.0, 742.0, 115.0), b("Deep fried noodle fish", 568.0, 768.0, 182.0), b("with pepper salt", 568.0, 794.0, 140.0),
            b("10% Service Charge", 820.0, 806.0, 220.0), b("10% 服務費", 820.0, 834.0, 120.0),
        )
        val items = MenuReader.parse(MenuReader.lines(boxes)).filter { !it.note }
        val names = items.map { it.name }
        assertEquals(names.toString(), 9, items.size)
        assertTrue(names.toString(), names.any { it.startsWith("Steamed fresh shrimp with garlic") })
        assertTrue(names.toString(), names.contains("Steamed frog with ginger & onion spring"))
        assertFalse(names.any { it.contains("Service") })
        assertEquals(108.0, items.first { it.name.startsWith("Steamed Eel") }.price!!, 0.0)
        assertEquals(88.0, items.first { it.name.startsWith("Steamed fresh shrimp") }.price!!, 0.0)
    }

    @Test fun theAiListBecomesFlagsPerDish() {
        val f = MenuReader.parseUsual("1: peanuts, egg, fish sauce\n2: none\n3: pork, wheat\n9: beef", 3)
        assertEquals(setOf(Flag.NUTS, Flag.EGG, Flag.FISH), f[1])
        assertNull(f[2])
        assertEquals(setOf(Flag.PORK, Flag.MEAT, Flag.GLUTEN), f[3])
        assertNull("only the dishes asked about", f[9])
    }
}

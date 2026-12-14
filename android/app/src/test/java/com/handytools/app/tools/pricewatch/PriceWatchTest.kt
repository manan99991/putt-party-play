package com.handytools.app.tools.pricewatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Price Watch on Android: the iPhone's NumberWatch and PageWatcher cases. */
class PriceWatchTest {
    @Test fun numbersInEveryWriting() {
        assertEquals(1299.99, NumberReader.number("$1,299.99")!!, 0.0)
        assertEquals(1299.99, NumberReader.number("1.299,99 €")!!, 0.0)
        assertEquals(12.5, NumberReader.number("€ 12,50")!!, 0.0)
        assertEquals(1299.0, NumberReader.number("1,299")!!, 0.0)
        assertEquals(1299000.0, NumberReader.number("1.299.000")!!, 0.0)
        assertNull(NumberReader.number("free"))
    }

    @Test fun theNumberNextToTheWordsWins() {
        val t = "Subtotal $40.00 Shipping $5.00 Total $45.00"
        assertEquals(45.0, NumberReader.pick(t, "Total")!!, 0.0)
        assertEquals(40.0, NumberReader.pick(t, "")!!, 0.0)
        assertEquals(3499.99, NumberReader.pick("Now only $3499.99 today", "")!!, 0.0)
    }

    @Test fun speaksOncePerCrossing() {
        val w = Watch(Condition.BELOW, 50.0)
        var m = Memory()
        val (a, m1) = NumberReader.evaluate(w, 60.0, m, 1); assertFalse(a); m = m1
        val (b, m2) = NumberReader.evaluate(w, 45.0, m, 2); assertTrue(b); m = m2
        val (c, m3) = NumberReader.evaluate(w, 40.0, m, 3); assertFalse("no second alert while it stays below", c); m = m3
        val (d, m4) = NumberReader.evaluate(w, 55.0, m, 4); assertFalse(d); m = m4
        val (e, _) = NumberReader.evaluate(w, 49.0, m, 5); assertTrue("re-armed after going back up", e)
        val ch = Watch(Condition.CHANGES)
        val (f, mc) = NumberReader.evaluate(ch, 10.0, Memory(), 1); assertFalse("the first look only learns", f)
        assertTrue(NumberReader.evaluate(ch, 11.0, mc, 2).first)
        assertEquals("Shoes is 45 — below your 50.", NumberReader.message(w, 45.0, 60.0, "Shoes"))
        assertEquals("Rate changed from 1.25 to 1.3.".replace("1.3", "1.30"), NumberReader.message(ch, 1.3, 1.25, "Rate"))
    }

    @Test fun theShopsDeclaredPriceBeatsTheFirstDollar() {
        val html = """<html><script>var x = "$9";</script><div>Protection plan $169.99</div>
            <meta property="product:price:amount" content="3499.99"><span>Gaming PC</span></html>"""
        assertEquals(listOf("3499.99"), PageReader.structuredPrices(html))
        val text = PageReader.visibleText(html)
        assertTrue(text.startsWith("Product price $3499.99"))
        assertFalse("scripts never reach the words", text.contains("var x"))
        assertEquals(3499.99, PageReader.bestValue(text, Watch(Condition.BELOW, 3000.0))!!, 0.0)
    }

    @Test fun aWildlyOffFirstAmountGivesWayToTheOneNearTheTarget() {
        val text = "Add warranty $169.99 Desktop $3,499.99 Mouse $29.99"
        assertEquals(3499.99, PageReader.bestValue(text, Watch(Condition.BELOW, 3200.0))!!, 0.0)
        assertEquals(169.99, PageReader.bestValue(text, Watch(Condition.CHANGES))!!, 0.0)
        val c = PageReader.candidates(text)
        assertEquals(3, c.size); assertEquals("Desktop", c[1].second)
    }

    @Test fun typedAddressesBecomeLinks() {
        assertEquals("https://shop.example.com/p/1", PageReader.url("shop.example.com/p/1"))
        assertEquals("http://a.b", PageReader.url("http://a.b"))
        assertNull(PageReader.url("not a link")); assertNull(PageReader.url(""))
        assertEquals("example.com", PageReader.host("https://www.example.com/x?y"))
    }
}

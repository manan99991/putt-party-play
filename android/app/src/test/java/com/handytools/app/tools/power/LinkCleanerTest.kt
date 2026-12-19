package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** "Where this link really goes" — held to iOS LinkCleaner's output on made-up links. */
class LinkCleanerTest {

    @Test fun unwrapsRedirectWrappers() {
        assertEquals("https://example.com/page",
            LinkCleaner.clean("https://www.google.com/url?url=https%3A%2F%2Fexample.com%2Fpage&sa=D"))
        assertEquals("https://news.com/story",
            LinkCleaner.clean("https://l.facebook.com/l.php?u=https%3A%2F%2Fnews.com%2Fstory"))
        assertEquals("news.com",
            LinkCleaner.host("https://l.facebook.com/l.php?u=https%3A%2F%2Fnews.com%2Fstory"))
    }

    @Test fun stripsTrackingJunk() {
        assertEquals("https://shop.com/item?id=5",
            LinkCleaner.clean("https://shop.com/item?utm_source=fb&id=5&fbclid=xyz"))
    }

    @Test fun amazonKeepsOnlyTheProduct() {
        assertEquals("https://www.amazon.com/dp/B0ABCDEF12",
            LinkCleaner.clean("https://www.amazon.com/Some-Product/dp/B0ABCDEF12/ref=sr_1_1?keywords=x"))
    }

    @Test fun leavesPlainTextAlone() {
        assertEquals("hello world", LinkCleaner.clean("hello world"))
        assertEquals(null, LinkCleaner.host("not a link"))
    }
}

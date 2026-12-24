package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.ui.ALL_TOOLS
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/** What a person reads on each page, with every translated word marked: a word without its mark would stay English in the other eight languages. */
@RunWith(AndroidJUnit4::class)
class PlainWordsOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    @Before fun up() { h = Hands() }
    @After fun down() { I18n.marked = false; h.close() }
    /** Names, units and samples that are the same everywhere. */
    private val same = Regex("^(Tenzy|Tenzy Pro|Pro|PDF|GIF|JPG|JPEG|PNG|CSV|ZIP|Wi-Fi|Excel|WhatsApp|WhatsApp Status|TikTok|Instagram|YouTube|Facebook|Snapchat|Threads|LinkedIn|Pinterest|SOS|MP3|MP4|M4A|WAV|OGG|FLAC|HD|NFC|DADGAD|Drop D|Open G|Aurora|Midnight|Daylight|Alex Sample|Corner Coffee|IMG_2041\\.jpg.*|Voice 004\\.m4a|alex@example\\.com|INV-\\d+|EUR|USD|Italian|Spanish|English|GB|MB|KB|AM|PM|min|[A-Z]|Drag handle|Close sheet|HELP|0 mph|mph|Android|\\d+ dpi|\\d+ \\(API \\d+\\)|Google sdk_\\w+|Tenzy \\d.*|Invoice 2041.*|Garage 4471.*|(Facebook|Instagram|YouTube) \\w+|(\\w+, )?\\w+ \\d{1,2}, 20\\d\\d.*|Where is the nearest pharmacy\\?|https?://.*|[\\w.]+@[\\w.]+)$")
    private fun onPage(): List<String> {
        val o = ByteArrayOutputStream(); h.ui.dumpWindowHierarchy(o); val x = o.toString("UTF-8")
        return Regex("<node [^>]*package=\"${Regex.escape(h.ctx.packageName)}\"[^>]*>").findAll(x).flatMap { n -> Regex(" (?:text|content-desc)=\"([^\"]*)\"").findAll(n.value).map { it.groupValues[1] } }
            .map { it.replace("&quot;", "\"").replace("&amp;", "&").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&#10;", " ") }.toList()
    }
    @Test fun everyPageComesThroughTheTranslator() {
        val left = sortedMapOf<String, MutableSet<String>>(); var pages = 0; var words = 0
        I18n.marked = true
        for (r in (listOf("home", "settings", "alltools", "privacy", "recentlydeleted", "paywall", "autoruns", "builder", "wallet", "shortcut") + ALL_TOOLS.map { it.route }).distinct()) runCatching {
            h.open(r); Thread.sleep(1200); pages++
            for (screen in 0 until 4) {
                val seen = onPage(); words += seen.size
                seen.map { it.trim() }.filter { "‹" !in it && Regex("[A-Za-z]{3}").containsMatchIn(it) && !same.matches(it) }.forEach { left.getOrPut(r) { sortedSetOf() } += it.take(120) }
                val before = seen.joinToString(); h.swipe(true); if (onPage().joinToString() == before) break
            }
        }.onFailure { left.getOrPut(r) { sortedSetOf() } += "couldn't be opened: ${it.message}" }
        left.forEach { (r, w) -> android.util.Log.i("NEWWORK", "NEWWORK|plain|$r|" + w.joinToString(" ; ").take(900)) }
        android.util.Log.i("NEWWORK", "NEWWORK|plain|$pages pages, $words pieces of text")
        assertTrue("$pages pages, $words pieces of text", pages > 90 && words > 1500); assertEquals(left.entries.joinToString("\n") { "${it.key}: ${it.value}" }, 0, left.size)
    }
}

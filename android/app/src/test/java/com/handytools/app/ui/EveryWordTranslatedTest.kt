package com.handytools.app.ui

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every sentence the app shows through the translator, and every tool's and step's name and description, has all eight
 *  other languages. A new sentence without them fails here, by name. */
class EveryWordTranslatedTest {
    private val src = listOf(File("src"), File("app/src"), File("android/app/src")).first { File(it, "main/assets/translations.json").exists() }
    private val table = JSONObject(File(src, "main/assets/translations.json").readText()).also { all ->
        File(src, "health/assets/translations-health.json").takeIf { it.exists() }?.let { f -> JSONObject(f.readText()).let { h -> h.keys().forEach { all.put(it, h.get(it)) } } }
    }
    private val langs = listOf("es", "fr", "de", "it", "pt", "hi", "ja", "zh")
    /** Names and samples that are the same everywhere. */
    private val same = setOf("Tenzy", "PDF", "GIF", "JPG", "JPEG", "PNG", "CSV", "Wi-Fi", "Excel", "WhatsApp", "TikTok", "Instagram", "YouTube", "Pro", "M4A", "M4A (AAC)", "WAV",
        "OGG", "URL", "SOS", "HUD", "MP4", "NFC", "WEP", "WPA/WPA2", "Hex", " Mbps", "AUD-20261203-WA0004.m4a")
    private val lit = "\"((?:[^\"\\\\$]|\\\\.)*)\""

    private fun plain(s: String) = s.replace("\\\"", "\"").replace("\\n", "\n").replace("\\$", "$").replace("\\u201C", "\u201c").replace("\\u201D", "\u201d").replace("\\\\", "\\")
    private fun known(s: String) = table.has(s) || s in same || !Regex("[A-Za-z]{3}").containsMatchIn(s)
    private fun sources() = listOf("main/java", "health/java").map { File(src, it) }.filter { it.exists() }.flatMap { d -> d.walkTopDown().filter { it.extension == "kt" }.toList() }
    private fun of(path: String) = File(src, "main/java/com/handytools/app/$path").readText()
    private fun missing(text: String, pattern: String) = Regex(pattern, RegexOption.MULTILINE).findAll(text).flatMap { it.groupValues.drop(1) }.map { plain(it) }.filterNot { known(it) }.toList()

    @Test fun everySentenceIsTranslated() {
        val calls = "(?:I18n\\.(?:t|fmt|f)|(?<![A-Za-z.])t|HPrimaryButton|HSecondaryButton|HTextButton|HCompactButton|HChip|SectionLabel|HomeSection|EmptyState)\\(\\s*$lit"
        val out = sources().flatMap { f -> missing(f.readText(), calls).map { "${f.name}: $it" } }
        assertEquals(emptyList<String>(), out.distinct())
    }

    @Test fun everyToolAndStepIsTranslated() {
        val home = of("ui/HomeScreen.kt"); val chain = of("tools/builder/Chain.kt")
        val names = Regex("HTool\\(\\s*\"\\w+\",\\s*$lit\\s*,\\s*$lit").findAll(home).count()
        assertTrue("found $names tools", names > 60)
        val out = missing(home, "HTool\\(\\s*\"\\w+\",\\s*$lit\\s*,\\s*$lit") + missing(home, "about = $lit") +
            missing(chain, "^    [A-Z_]+\\(\"\\w+\", $lit, Kind\\.\\w+, Kind\\.\\w+, $lit") + missing(chain, "Chain\\(\"[\\w-]+\", $lit")
        assertEquals(emptyList<String>(), out.distinct())
    }

    @Test fun everyEntryHasAllLanguagesAndTheSameBlanks() {
        val blank = Regex("%(?:\\d+\\$)?[@dsf]")
        val out = ArrayList<String>()
        table.keys().forEach { en ->
            val o = table.getJSONObject(en)
            langs.forEach { l ->
                val s = o.optString(l)
                if (s.isBlank()) out += "$l missing: $en" else if (blank.findAll(s).count() != blank.findAll(en).count()) out += "$l blanks differ: $en"
            }
        }
        assertEquals(emptyList<String>(), out)
    }
}

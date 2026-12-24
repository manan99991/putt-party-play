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
        "OGG", "URL", "SOS", "HUD", "MP4", "NFC", "WEP", "WPA/WPA2", "Hex", " Mbps", "Voice 004.m4a", "Corner Coffee", "Alex Sample", "IMG_2041.jpg \u00b7 4.8 MB \u2192 236 KB")
    private val lit = "\"((?:[^\"\\\\$]|\\\\.)*)\""

    private fun plain(s: String) = s.replace("\\\"", "\"").replace("\\n", "\n").replace("\\$", "$").replace("\\u201C", "\u201c").replace("\\u201D", "\u201d").replace("\\\\", "\\")
    private fun known(s: String) = table.has(s) || s in same || !Regex("[A-Za-z]{3}").containsMatchIn(s)
    private fun sources() = listOf("main/java", "health/java").map { File(src, it) }.filter { it.exists() }.flatMap { d -> d.walkTopDown().filter { it.extension == "kt" }.toList() }
    private fun of(path: String) = File(src, "main/java/com/handytools/app/$path").readText()
    private fun missing(text: String, pattern: String) = Regex(pattern, RegexOption.MULTILINE).findAll(text).flatMap { it.groupValues.drop(1) }.map { plain(it) }.filterNot { known(it) }.toList()

    @Test fun everySentenceIsTranslated() {
        val calls = "(?:I18n\\.(?:t|fmt|f)|(?<![A-Za-z.])t|HPrimaryButton|HSecondaryButton|HTextButton|HCompactButton|HChip|(?<![A-Za-z.])Text|SectionLabel|HomeSection|EmptyState)\\(\\s*$lit"
        val out = sources().flatMap { f -> missing(f.readText(), calls).map { "${f.name}: $it" } }
        assertEquals(emptyList<String>(), out.distinct())
    }

    // Any text in the code that reads like words for a person, wherever it is shown from

    /** One piece of text in the code: [said] has %@ where a value goes in, [before] is the code just ahead of it. */
    private class Piece(val said: String, val line: Int, val before: String)

    /** Every piece of text in [src], those inside "${'$'}{…}" too; comments and raw text are left out. */
    private fun pieces(src: String): List<Piece> {
        val out = ArrayList<Piece>(); val name = Regex("[A-Za-z_]\\w*")
        fun code(from: Int, inner: Boolean): Int {
            var i = from; var depth = 0
            while (i < src.length) {
                val c = src[i]
                when {
                    src.startsWith("\"\"\"", i) -> { var k = src.indexOf("\"\"\"", i + 3).let { if (it < 0) src.length else it + 3 }; while (k < src.length && src[k] == '"') k++; i = k }
                    c == '"' -> {
                        val at = i; val b = StringBuilder(); var blank = false; i++
                        while (i < src.length && src[i] != '"' && src[i] != '\n') when {
                            src[i] == '\\' && src[i + 1] == 'u' -> { b.append(src.substring(i + 2, i + 6).toInt(16).toChar()); i += 6 }
                            src[i] == '\\' -> { b.append(when (src[i + 1]) { 'n' -> '\n'; 't' -> '\t'; 'r' -> '\r'; else -> src[i + 1] }); i += 2 }
                            src[i] == '$' && src[i + 1] == '{' -> { b.append("%@"); blank = true; i = code(i + 2, true) }
                            src[i] == '$' && name.matchesAt(src, i + 1) -> { b.append("%@"); blank = true; i = name.matchAt(src, i + 1)!!.range.last + 1 }
                            src[i] == '%' && src[i + 1] == '@' && !blank -> { b.append("%@"); i += 2 }
                            else -> { b.append(src[i]); i++ }
                        }
                        i++; out += Piece(b.toString(), src.substring(0, at).count { it == '\n' } + 1, src.substring(maxOf(0, at - 30), at))
                    }
                    c == '\'' && Regex("'(\\\\u[0-9A-Fa-f]{4}|\\\\.|[^\\\\'])'").matchesAt(src, i) -> i = Regex("'(\\\\u[0-9A-Fa-f]{4}|\\\\.|[^\\\\'])'").matchAt(src, i)!!.range.last + 1
                    src.startsWith("//", i) -> i = src.indexOf('\n', i).let { if (it < 0) src.length else it }
                    src.startsWith("/*", i) -> { var d = 1; i += 2; while (i < src.length && d > 0) if (src.startsWith("/*", i)) { d++; i += 2 } else if (src.startsWith("*/", i)) { d--; i += 2 } else i++ }
                    inner && c == '{' -> { depth++; i++ }
                    inner && c == '}' -> { if (depth == 0) return i + 1; depth--; i++ }
                    else -> i++
                }
            }
            return i
        }
        code(0, false); return out
    }
    private val notShown = Regex("(Log\\.\\w+|Regex|rx|like|hit|has|hasRe|hasRx|error|require|check|SimpleDateFormat|ofPattern|testTag|mark|contains|startsWith|endsWith|removePrefix|removeSuffix|" +
        "substringAfter|substringBefore|replace|split|Uri\\.parse|IllegalStateException|IllegalArgumentException|IOException|Suppress|Deprecated|File|getString|putString|prefs|setMimeType)\\($")
    private val forMachines = Regex("https?://|xmlns|</?\\w+|<<|\\\\b|\\(\\?|\\w+\\.\\w+\\.\\w+/|\\|\\w+\\||\\.(jpg|png|pdf|mp4|gif|ics|txt|csv|xlsx|zip|m4a|wav)$")
    /** Two words or more, starting like a sentence or with a value. */
    private fun readsLikeWords(s: String): Boolean {
        if (forMachines.containsMatchIn(s)) return false
        val t = s.replace(Regex("%@|%%|%[sd]"), "\u00b7")
        if (!Regex("^[^A-Za-z]*[A-Z]").containsMatchIn(t) && !Regex("^[^A-Za-z]*\u00b7[^A-Za-z]*[a-z]").containsMatchIn(t)) return false
        return Regex("(?<![A-Za-z.\\d])[A-Za-z][a-z']+(?![A-Za-z])").findAll(t).count() >= 2
    }

    @Test fun nothingAPersonReadsIsLeftInEnglish() {
        val meant = File(src, "test/resources/english-on-purpose.txt").readLines().filter { it.isNotBlank() && !it.startsWith("# ") }.map { it.replace("\\\\", "\u0000").replace("\\n", "\n").replace("\\r", "\r").replace("\u0000", "\\") }.toSet()
        val seen = HashSet<String>(); var read = 0
        val out = sources().flatMap { f -> pieces(f.readText()).mapNotNull { p ->
            read++; val s = p.said; val keys = listOf(s, s.replace("%", "%%").replace("%%@", "%@"))
            if (keys.any { table.has(it) } || !readsLikeWords(s) || notShown.containsMatchIn(p.before)) return@mapNotNull null
            if (keys.any { it in meant }) { seen += keys; null } else "${f.name}:${p.line}: $s"
        } }
        assertTrue("read $read pieces of text", read > 20_000)
        assertEquals("not translated, and not in english-on-purpose.txt", emptyList<String>(), out.distinct())
        assertEquals("no longer in the code: take it out of english-on-purpose.txt", emptyList<String>(), meant.filterNot { it in seen })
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

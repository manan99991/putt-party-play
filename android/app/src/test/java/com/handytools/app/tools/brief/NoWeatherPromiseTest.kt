package com.handytools.app.tools.brief

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** No list of nearby shops with travel times on Android, and weather only where it's real: since 25 Dec the morning alert carries the day's
 *  forecast (BriefWeather, kept from Open-Meteo), so those two files may speak of weather; nothing else may promise it. */
class NoWeatherPromiseTest {
    private val fine = listOf("Pressure trend", "freezing weather", "under the weather")
    private fun promises(f: File) = f.readLines().filter { l ->
        Regex("weather|forecast|travel times?|nearby shops|shops nearby", RegexOption.IGNORE_CASE).containsMatchIn(l) && fine.none { l.contains(it) } && !l.trim().startsWith("//") && !l.trim().startsWith("*")
    }.map { "${f.name}: ${it.trim().take(120)}" }

    @Test fun nothingPromisesWeatherOrAShopList() {
        val store = File("../fastlane/metadata").walk().filter { it.extension == "txt" }.toList()
        assertEquals("the store text is where it should be", true, store.isNotEmpty())
        val screens = File("src/main/java").walk().filter { it.extension == "kt" && (it.path.contains("/ui/") || it.path.contains("/brief/") || it.path.contains("/untangle/")) && it.name !in setOf("BriefWeather.kt", "MorningSummary.kt") }.toList()
        assertEquals(emptyList<String>(), (store + screens + File("src/main/assets/translations.json")).flatMap { promises(it) })
    }
}

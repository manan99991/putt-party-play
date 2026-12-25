package com.handytools.app.tools.brief

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 25 Dec: the morning alert's weather line, word for word as on the iPhone (BriefWeatherTests), in °C or °F. */
class BriefWeatherTest {
    private fun d(sky: BriefWeather.Sky, lo: Double, hi: Double, rain: Double, wind: Double, uv: Int) = BriefWeather.Day(sky, lo, hi, rain, wind, uv)

    @Test fun coldRain() {
        assertEquals("Rainy, 4–9°C — wear a warm coat and take an umbrella.", BriefWeather.line(d(BriefWeather.Sky.RAIN, 4.0, 9.0, 0.8, 12.0, 1), false))
        assertEquals("Rainy, 39–48°F — wear a warm coat and take an umbrella.", BriefWeather.line(d(BriefWeather.Sky.RAIN, 4.0, 9.0, 0.8, 12.0, 1), true))
    }
    @Test fun hotSun() = assertEquals("Sunny, 22–31°C — wear light, loose clothes and sunscreen and sunglasses.", BriefWeather.line(d(BriefWeather.Sky.SUN, 22.0, 31.0, 0.0, 8.0, 9), false))
    @Test fun windy() = assertEquals("Windy, 9–13°C — wear a jacket, a compact umbrella just in case and something windproof.", BriefWeather.line(d(BriefWeather.Sky.WIND, 9.0, 13.0, 0.35, 50.0, 2), false))
    @Test fun snow() = assertEquals("Snowy, -6–-1°C — wear a heavy coat, hat and gloves and boots with good grip.", BriefWeather.line(d(BriefWeather.Sky.SNOW, -6.0, -1.0, 0.9, 10.0, 0), false))

    @Test fun openMeteoIsReadAndTheAlertCarriesIt() {
        val json = """{"daily":{"time":["2026-12-26"],"weather_code":[63],"temperature_2m_max":[9.2],"temperature_2m_min":[3.8],"precipitation_probability_max":[80],"wind_speed_10m_max":[12.0],"uv_index_max":[1.2]}}"""
        val day = BriefWeather.parse(json).getValue("2026-12-26")
        assertEquals(BriefWeather.Sky.RAIN, day.sky)
        val body = MorningSummary.compose(MorningSummary.Facts(weather = day), 0L).second
        assertEquals("Rainy, 4–9°C — wear a warm coat and take an umbrella.", BriefWeather.line(day, false))
        assertTrue(body, body.startsWith("Rainy, "))
        assertEquals("Nothing pressing today. Enjoy it.", MorningSummary.compose(MorningSummary.Facts(), 0L).second)
    }
}

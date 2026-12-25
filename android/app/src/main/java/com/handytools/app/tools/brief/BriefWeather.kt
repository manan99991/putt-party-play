package com.handytools.app.tools.brief

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.handytools.app.I18n
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * 25 Dec (as on the iPhone): the morning "Your day" alert says the day's weather and what to wear in the alert itself — "Rainy, 4–9°C —
 * wear a warm coat and take an umbrella." The coming days' forecast is fetched ahead (when the alarm is set) and kept on the phone, so the
 * alert fires on time with no network. Only the forecast is kept, never the place; the place sent is rounded to about 10 km.
 */
object BriefWeather {
    enum class Sky { SNOW, RAIN, WIND, SUN, CLOUD }
    data class Day(val sky: Sky, val lowC: Double, val highC: Double, val rainChance: Double, val windKph: Double, val uv: Int)

    /** The alert's weather line, word for word as on the iPhone. Pure. */
    fun line(d: Day, fahrenheit: Boolean = usesFahrenheit()): String {
        val sky = I18n.t(when (d.sky) { Sky.SNOW -> "Snowy"; Sky.RAIN -> "Rainy"; Sky.WIND -> "Windy"; Sky.SUN -> "Sunny"; Sky.CLOUD -> "Cloudy" })
        val wear = I18n.t(when {
            d.highC < 0 -> "a heavy coat, hat and gloves"; d.highC < 10 -> "a warm coat"; d.highC < 15 -> "a jacket"
            d.highC < 21 -> "a light jacket"; d.highC < 27 -> "a T-shirt"; else -> "light, loose clothes" })
        val extra = ArrayList<String>()
        if (d.sky == Sky.SNOW) extra += I18n.t("boots with good grip")
        if (d.sky != Sky.SNOW && d.rainChance >= 0.5) extra += I18n.t("take an umbrella") else if (d.sky != Sky.SNOW && d.rainChance >= 0.3) extra += I18n.t("a compact umbrella just in case")
        if (d.windKph >= 35) extra += I18n.t("something windproof")
        if (d.uv >= 6) extra += I18n.t("sunscreen and sunglasses")
        val and = I18n.t("and")
        val tail = when (extra.size) { 0 -> ""; 1 -> " $and ${extra[0]}"; else -> ", " + extra.dropLast(1).joinToString(", ") + " $and " + extra.last() }
        return "$sky, ${range(d.lowC, d.highC, fahrenheit)} — " + I18n.f("wear %@", wear) + tail + "."
    }

    fun range(lowC: Double, highC: Double, fahrenheit: Boolean): String {
        fun n(c: Double) = Math.round(if (fahrenheit) c * 9 / 5 + 32 else c).toInt()
        return "${n(lowC)}–${n(highC)}°" + if (fahrenheit) "F" else "C"
    }
    fun usesFahrenheit(l: Locale = Locale.getDefault()) = l.country in setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW")

    /** World Meteorological Organization weather codes, as Open-Meteo gives them. */
    fun sky(code: Int, rain: Double, windKph: Double, uv: Int): Sky = when {
        code in 71..77 || code == 85 || code == 86 || code == 56 || code == 57 || code == 66 || code == 67 -> Sky.SNOW
        code in 51..65 || code in 80..82 || code in 95..99 || rain >= 0.5 -> Sky.RAIN
        windKph >= 35 -> Sky.WIND
        code <= 1 || uv >= 6 -> Sky.SUN
        else -> Sky.CLOUD
    }

    /** Reads Open-Meteo's daily answer into days by "yyyy-MM-dd". Pure, so the parsing is tested. */
    fun parse(json: String): Map<String, Day> {
        val d = JSONObject(json).getJSONObject("daily"); val t = d.getJSONArray("time")
        return (0 until t.length()).associate { i ->
            val rain = d.optJSONArray("precipitation_probability_max")?.optDouble(i, 0.0)?.let { if (it.isNaN()) 0.0 else it / 100 } ?: 0.0
            val wind = d.optJSONArray("wind_speed_10m_max")?.optDouble(i, 0.0)?.takeUnless { it.isNaN() } ?: 0.0
            val uv = d.optJSONArray("uv_index_max")?.optDouble(i, 0.0)?.takeUnless { it.isNaN() }?.toInt() ?: 0
            t.getString(i) to Day(sky(d.getJSONArray("weather_code").optInt(i, 3), rain, wind, uv), d.getJSONArray("temperature_2m_min").getDouble(i),
                d.getJSONArray("temperature_2m_max").getDouble(i), rain, wind, uv)
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("brief_weather", 0)
    fun key(day: Long): String = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(day))

    /** The kept forecast for [day], or null. */
    fun kept(ctx: Context, day: Long): Day? = prefs(ctx).getString(key(day), null)?.let { s -> runCatching { JSONObject(s).let { o ->
        Day(Sky.valueOf(o.getString("sky")), o.getDouble("lo"), o.getDouble("hi"), o.getDouble("rain"), o.getDouble("wind"), o.getInt("uv")) } }.getOrNull() }

    /** Fetches the next days' forecast and keeps it (forecast only). Off the main thread; quietly does nothing without a place or a network. */
    fun refresh(ctx: Context) {
        val granted = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION).any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
        if (!granted) return
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return
        val loc = runCatching { lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time } }.getOrNull() ?: return
        val lat = "%.1f".format(Locale.US, loc.latitude); val lon = "%.1f".format(Locale.US, loc.longitude)
        val c = (URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max,uv_index_max&timezone=auto&forecast_days=4").openConnection() as HttpURLConnection)
        try {
            c.connectTimeout = 10_000; c.readTimeout = 10_000
            if (c.responseCode != 200) return
            val days = parse(c.inputStream.bufferedReader().readText())
            val e = prefs(ctx).edit().clear()
            days.forEach { (k, d) -> e.putString(k, JSONObject().put("sky", d.sky.name).put("lo", d.lowC).put("hi", d.highC).put("rain", d.rainChance).put("wind", d.windKph).put("uv", d.uv).toString()) }
            e.apply()
        } finally { c.disconnect() }
    }
}

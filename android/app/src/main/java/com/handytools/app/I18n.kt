package com.handytools.app

import android.content.Context
import java.util.Locale

/**
 * App-wide localization, twin of the iOS `Localizer`. Every user-facing string is written in English in the
 * code and looked up here by its English text, so a translation is pure data in assets/translations.json
 * (English → { lang: translation }) and adding a language or a string never touches a call site. The device
 * language is read from the default Locale, so the app follows the phone. Anything missing — no entry, a
 * language we don't ship, a malformed file — falls back to the English text, so the UI is never blank.
 * Loaded once in HandyApp.onCreate(); usage: `Text(I18n.t("Add to Reminders"))`, `Text(I18n.t(tool.name))`.
 */
object I18n {
    var lang: String = "en"; private set
    private var table: Map<String, Map<String, String>> = emptyMap()

    /** Load the table and resolve the device language. Safe to call before any UI; failures leave English. */
    fun load(ctx: Context) {
        lang = Locale.getDefault().language.lowercase()
        if (lang == "en") return
        runCatching {
            val out = HashMap<String, Map<String, String>>()
            // The health tools' words are a file of their own, in the build only when those tools are.
            for (file in listOfNotNull("translations.json", if (com.handytools.app.tools.health.HealthTools.ON) "translations-health.json" else null)) {
                val root = org.json.JSONObject(ctx.assets.open(file).bufferedReader(Charsets.UTF_8).use { it.readText() })
                val keys = root.keys()
                while (keys.hasNext()) {
                    val en = keys.next()
                    val o = root.getJSONObject(en)
                    val inner = HashMap<String, String>()
                    val lk = o.keys()
                    while (lk.hasNext()) { val l = lk.next(); inner[l] = o.getString(l) }
                    out[en] = inner
                }
            }
            table = out
        }
    }

    fun t(english: String): String {
        if (lang == "en") return english
        return table[english]?.get(lang) ?: english
    }

    /** The iPhone's placeholders (%@, %1$@) as Java's (%s, %1$s), so a translated phrase can be filled with String.format. */
    fun javaPlaceholders(s: String): String = s.replace(Regex("%(\\d+\\$)?@"), "%$1s")

    /** A translated phrase filled with [args] — positional placeholders (%1$@ … %2$d) as well as plain ones. Falls back
     *  to the English phrase if a translation's placeholders don't fit. */
    fun fmt(english: String, vararg args: Any): String =
        runCatching { String.format(Locale.getDefault(), javaPlaceholders(t(english)), *args) }
            .getOrElse { String.format(Locale.getDefault(), javaPlaceholders(english), *args) }

    /** A translated phrase with its %@ / %d filled in order, written the way the iPhone app writes them ("%%" is a %). */
    fun f(english: String, vararg args: Any): String {
        var s = t(english)
        for (a in args) { val m = Regex("%[@d]").find(s) ?: break; s = s.replaceRange(m.range, a.toString()) }
        return s.replace("%%", "%")
    }
}

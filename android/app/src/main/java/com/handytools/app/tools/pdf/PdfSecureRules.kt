package com.handytools.app.tools.pdf

/**
 * Protect a PDF's plain rules (the iPhone's PDFSecure.Protection and PDFProtectView's plan): what one protection pass
 * does, the line that names whose copy it is, and a strong password that's easy to read out. Pure, unit-tested.
 */
object PdfSecureRules {
    enum class Style(val title: String) { DIAGONAL("Diagonal"), TILED("Repeated"), FOOTER("Bottom edge") }

    data class Protection(
        val watermark: String = "CONFIDENTIAL",
        val style: Style = Style.DIAGONAL,
        val color: Int = 0x808080,
        val opacity: Float = 0.18f,
        /** Who this copy is for — printed small on every page with the date ("For Priya · 20 Nov 2026"). */
        val recipient: String = "",
        val openPassword: String = "",
        val allowPrinting: Boolean = true,
        val allowCopying: Boolean = true,
        val burnIn: Boolean = false,
    ) {
        val hasWatermark: Boolean get() = watermark.isNotBlank() || recipient.isNotBlank()
        val restricts: Boolean get() = !allowPrinting || !allowCopying
        val encrypts: Boolean get() = openPassword.isNotEmpty() || restricts
    }

    val markColors = listOf(0x808080, 0xD32F2F, 0x1565C0, 0x111111)
    val quickWords = listOf("CONFIDENTIAL", "DRAFT", "COPY", "SAMPLE", "DO NOT SHARE", "PAID", "VOID")

    /** "For Priya · 14 Dec 2026" ("" when nobody is named). [forWord] is "For" in the phone's language. */
    fun traceLine(who: String, day: java.time.LocalDate = java.time.LocalDate.now(), forWord: String = "For",
                  locale: java.util.Locale = java.util.Locale.getDefault()): String {
        val w = who.trim()
        if (w.isEmpty()) return ""
        val d = day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale))
        return "$forWord $w · $d"
    }

    /** The settings as they'll be applied: a switched-off watermark or lock is left out. */
    fun current(p: Protection, useMark: Boolean, useLock: Boolean, password: String): Protection =
        p.copy(watermark = if (useMark) p.watermark else "", recipient = if (useMark) p.recipient else "", openPassword = if (useLock) password else "")

    /** One line of what the saved file will do, in plain words (English keys; the screen translates each). */
    fun plan(p: Protection): List<String> {
        val out = mutableListOf<String>()
        if (p.hasWatermark) out += if (p.burnIn) "Watermark burned in" else "Watermark on every page"
        if (p.openPassword.isNotEmpty()) out += "Password to open"
        if (!p.allowPrinting) out += "No printing"
        if (!p.allowCopying) out += "No copying"
        if (out.isNotEmpty()) out += "Hidden details removed"
        return out
    }

    /** Ready to run: something to do, and a lock's two passwords match (at least 4 characters). */
    fun ready(p: Protection, useLock: Boolean, password: String, confirm: String): Boolean {
        if (useLock && (password.length < 4 || password != confirm)) return false
        return plan(p).isNotEmpty()
    }

    /**
     * Four everyday words and four digits, e.g. "Maple-Tiger-Harbor-Ember-4827": about 37 bits from the system's secure
     * random source — beyond guessing by hand, still easy to read down a phone line.
     */
    val words = listOf("Maple", "Tiger", "Harbor", "Cactus", "Velvet", "Orbit", "Pepper", "Canyon", "Willow", "Falcon", "Lemon", "Glacier", "Comet", "Saddle", "Meadow", "Pebble",
        "Rocket", "Thistle", "Lantern", "Bamboo", "Copper", "Dolphin", "Ember", "Juniper", "Marble", "Nectar", "Otter", "Prairie", "Quartz", "Raven", "Summit", "Tulip",
        "Umber", "Violet", "Walnut", "Yonder", "Zephyr", "Anchor", "Biscuit", "Cobalt", "Dune", "Fern", "Garnet", "Hazel", "Iris", "Jasper", "Kettle", "Lagoon",
        "Mango", "Nimbus", "Olive", "Parrot", "Ripple", "Sparrow", "Timber", "Valley", "Wren", "Amber", "Breeze", "Cedar", "Delta", "Echo", "Fable", "Grove")

    fun strongPassword(rnd: java.util.Random = java.security.SecureRandom()): String =
        (0 until 4).joinToString("-") { words[rnd.nextInt(words.size)] } + "-" + String.format(java.util.Locale.US, "%04d", rnd.nextInt(10000))

    /** How strong a typed password is, in words (the lock's hint). */
    fun strength(p: String): String {
        val kinds = listOf(p.any { it.isLowerCase() }, p.any { it.isUpperCase() }, p.any { it.isDigit() }, p.any { !it.isLetterOrDigit() }).count { it }
        return when {
            p.length < 6 -> "Too short — use at least 6 characters"
            p.length >= 12 && kinds >= 3 -> "Strong"
            p.length >= 8 && kinds >= 2 -> "Good"
            else -> "Weak — mix letters, numbers and symbols"
        }
    }
}

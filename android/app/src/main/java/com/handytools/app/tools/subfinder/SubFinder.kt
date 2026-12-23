package com.handytools.app.tools.subfinder

import java.net.URLEncoder
import java.text.NumberFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Subscription Finder (twin of iOS Engines/SubFinder.swift). Statement text in (from screenshots), every subscription
 * out: what it costs a month and a year, when it last charged, when it should charge next, and how to cancel. Known
 * services are named from the statement's shorthand; anything else that charged the same amount on two different
 * dates counts as a repeat charge. Pure, so it's JVM-tested.
 */
object SubFinder {
    data class Service(val name: String, val match: List<String>, val cancel: String? = null)

    val services = listOf(
        Service("Apple (App Store, iCloud, Apple Music, TV+)", listOf("APPLE.COM/BILL", "APPLE.COM BILL", "ITUNES.COM", "APPLE SERVICES", "ICLOUD"), "https://apps.apple.com/account/subscriptions"),
        Service("Netflix", listOf("NETFLIX")), Service("Spotify", listOf("SPOTIFY")),
        Service("Disney+", listOf("DISNEY PLUS", "DISNEYPLUS", "DISNEY+")), Service("Hulu", listOf("HULU")),
        Service("Amazon Prime", listOf("AMAZON PRIME", "AMZN PRIME", "PRIME VIDEO", "PRIME MEMBERSHIP")),
        Service("YouTube Premium", listOf("YOUTUBEPREMIUM", "YOUTUBE PREMIUM", "YOUTUBE MUSIC")),
        Service("YouTube TV", listOf("YOUTUBE TV", "YOUTUBETV")), Service("Max", listOf("HBO MAX", "HBOMAX", "MAX.COM")),
        Service("Paramount+", listOf("PARAMOUNT+", "PARAMOUNT PLUS", "PARAMOUNTPLUS")), Service("Peacock", listOf("PEACOCK")),
        Service("Audible", listOf("AUDIBLE")), Service("Microsoft 365", listOf("MICROSOFT 365", "MSFT *", "MICROSOFT*", "OFFICE 365")),
        Service("Xbox", listOf("XBOX")), Service("PlayStation Plus", listOf("PLAYSTATION", "SONY INTERACTIVE")),
        Service("Nintendo Switch Online", listOf("NINTENDO")), Service("Adobe", listOf("ADOBE")), Service("Dropbox", listOf("DROPBOX")),
        Service("Google One", listOf("GOOGLE ONE", "GOOGLE STORAGE", "GOOGLE *GOOGLE ONE")),
        Service("ChatGPT", listOf("OPENAI", "CHATGPT")), Service("Claude", listOf("ANTHROPIC", "CLAUDE.AI")),
        Service("Duolingo", listOf("DUOLINGO")), Service("Peloton", listOf("PELOTON")), Service("Planet Fitness", listOf("PLANET FITNESS", "PLANET FIT")),
        Service("The New York Times", listOf("NYTIMES", "NY TIMES", "NEW YORK TIMES")), Service("Uber One", listOf("UBER ONE")),
        Service("DashPass", listOf("DASHPASS", "DOORDASH DASHPASS")), Service("Instacart+", listOf("INSTACART+", "INSTACART PLUS", "INSTACART MEMBERSHIP")),
        Service("Walmart+", listOf("WALMART+", "WALMART PLUS", "WMT PLUS")), Service("Patreon", listOf("PATREON")), Service("Twitch", listOf("TWITCH")),
        Service("LinkedIn Premium", listOf("LINKEDIN")), Service("Canva", listOf("CANVA")), Service("Grammarly", listOf("GRAMMARLY")),
        Service("Norton", listOf("NORTON")), Service("McAfee", listOf("MCAFEE")), Service("SiriusXM", listOf("SIRIUSXM", "SIRIUS XM")),
        Service("Ring", listOf("RING BASIC", "RING PROTECT", "RING.COM", "RING LLC")), Service("Crunchyroll", listOf("CRUNCHYROLL")),
        Service("Sling TV", listOf("SLING.COM", "SLING TV")), Service("Headspace", listOf("HEADSPACE")), Service("Calm", listOf("CALM.COM", "CALM APP")),
        Service("NordVPN", listOf("NORDVPN", "NORD VPN")), Service("ExpressVPN", listOf("EXPRESSVPN")), Service("1Password", listOf("1PASSWORD", "AGILEBITS")),
        Service("Notion", listOf("NOTION")), Service("Zoom", listOf("ZOOM.US", "ZOOM VIDEO")),
        // Last, so a named service billed through Google ("GOOGLE *YouTube") keeps its own name.
        Service("Google Play", listOf("GOOGLE *", "GOOGLE PLAY", "GOOGLE*"), "https://play.google.com/store/account/subscriptions"),
    )

    data class Charge(val line: String, val name: String, val amount: Double, val date: LocalDate?)

    data class Sub(val name: String, val amount: Double, val yearly: Boolean, val lastCharged: LocalDate?, val times: Int,
                   val cancelUrl: String?, val known: Boolean) {
        val perYear: Double get() = if (yearly) amount else amount * 12
        val perMonth: Double get() = if (yearly) amount / 12 else amount
        /** When it should charge again: a month (or a year) after the last charge. */
        fun next(): LocalDate? = lastCharged?.let { if (yearly) it.plusYears(1) else it.plusMonths(1) }
    }

    private val moneyRe = Regex("""(?<![\d.,])-?[$£€]?\s?(\d{1,4}(?:[.,]\d{3})*[.,]\d{2})(?!\d)""")

    /** "$15.49", "15.49", "-15.49", "15,49 €", "£7.99" → the number. Statement money always has two decimals. */
    fun amounts(line: String): List<Double> = moneyRe.findAll(line).mapNotNull { m ->
        var s = m.groupValues[1]
        val last = s.indexOfLast { it == '.' || it == ',' }
        if (last >= 0) s = s.substring(0, last).filter { it.isDigit() } + "." + s.substring(last + 1)
        s.toDoubleOrNull()
    }.filter { it > 0 && it < 2000 }.toList()

    private val months = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

    /** A statement date: "12/03", "12/03/2026", "Dec 3", "DEC 03, 2026", "2026-12-03". No year = never in the future. */
    fun date(line: String, now: LocalDate): LocalDate? {
        val up = line.uppercase()
        fun fix(y: Int?, m: Int, d: Int): LocalDate? {
            if (m !in 1..12 || d !in 1..31) return null
            val year = y?.let { if (it < 100) 2000 + it else it } ?: now.year
            var out = runCatching { LocalDate.of(year, m, d) }.getOrNull() ?: return null
            if (y == null && out.isAfter(now.plusDays(2))) out = out.minusYears(1)
            return out
        }
        Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""").find(up)?.let { return fix(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
        Regex("""(?<![\d/])(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?(?![\d/])""").find(up)?.let {
            return fix(it.groupValues[3].takeIf { s -> s.isNotEmpty() }?.toInt(), it.groupValues[1].toInt(), it.groupValues[2].toInt())
        }
        Regex("""\b(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)[A-Z]*\.?\s*(\d{1,2})\b(?:,?\s*(\d{4}))?""").find(up)?.let {
            return fix(it.groupValues[3].takeIf { s -> s.isNotEmpty() }?.toInt(), months.indexOf(it.groupValues[1]) + 1, it.groupValues[2].toInt())
        }
        return null
    }

    fun service(line: String): Service? { val up = line.uppercase(); return services.firstOrNull { s -> s.match.any { up.contains(it) } } }

    /** A merchant name for a line no known service matched: the words before the amount, minus card noise. */
    fun merchant(line: String): String? {
        var s = line.uppercase()
        Regex("""-?[$£€]?\s?\d{1,4}(?:[.,]\d{3})*[.,]\d{2}""").find(s)?.let { s = s.substring(0, it.range.first) }
        s = s.replace(Regex("""\b(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)[A-Z]*\.?\s*\d{1,2}\b"""), " ")
        s = s.replace(Regex("""\b\d{1,2}[/-]\d{1,2}([/-]\d{2,4})?\b"""), " ")
        s = s.replace(Regex("""\b(POS|PURCHASE|DEBIT|CARD|RECURRING|PAYMENT|ACH|ONLINE|WWW|COM|INC|LLC)\b"""), " ")
        s = s.replace(Regex("""[^A-Z0-9+& ]"""), " ")
        val words = s.split(" ").filter { w -> w.length >= 2 && !w.all { it.isDigit() } }
        if (words.isEmpty()) return null
        return words.take(3).joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
    }

    fun charges(text: String, now: LocalDate): List<Charge> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<Charge>()
        for ((i, l) in lines.withIndex()) {
            var amts = amounts(l)
            if (amts.isEmpty() && i + 1 < lines.size && service(l) != null) amts = amounts(lines[i + 1])   // amount on the next line
            val amt = amts.lastOrNull() ?: continue
            val d = date(l, now) ?: (if (i > 0) date(lines[i - 1], now) else null)
            val s = service(l)
            if (s != null) out += Charge(l, s.name, amt, d) else merchant(l)?.let { out += Charge(l, it, amt, d) }
        }
        return out
    }

    val ignore = listOf("Balance", "Total", "Thank You", "Interest", "Transfer", "Deposit", "Atm", "Zelle", "Venmo", "Cash")

    fun find(text: String, now: LocalDate = LocalDate.now()): List<Sub> {
        val cs = charges(text, now)
        val known = services.map { it.name }.toSet()
        val subs = LinkedHashMap<String, Sub>()
        for (c in cs) {
            if (c.name !in known) continue
            val up = c.line.uppercase()
            val yearly = (c.amount >= 60 && up.contains("ANNUAL")) || up.contains("YEARLY")
            val s = subs[c.name]
            subs[c.name] = if (s != null) {
                val newer = c.date != null && (s.lastCharged == null || c.date.isAfter(s.lastCharged))
                s.copy(times = s.times + 1, lastCharged = if (newer) c.date else s.lastCharged, amount = if (newer) c.amount else s.amount)
            } else Sub(c.name, c.amount, yearly, c.date, 1, services.first { it.name == c.name }.cancel, true)
        }
        val others = cs.filter { c -> c.name !in known && ignore.none { c.name.contains(it, ignoreCase = true) } }
        for ((_, group) in others.groupBy { "${it.name}|${String.format(java.util.Locale.US, "%.2f", it.amount)}" }) {
            val days = group.mapNotNull { it.date }.toSet()
            if (days.size < 2) continue
            val c = group.first()
            subs[c.name] = Sub(c.name, c.amount, false, days.max(), group.size, null, false)
        }
        return subs.values.sortedByDescending { it.perYear }
    }

    fun howToCancel(s: Sub): String = s.cancelUrl
        ?: ("https://www.google.com/search?q=" + URLEncoder.encode("how to cancel ${s.name} subscription", "UTF-8"))

    fun money(v: Double): String = NumberFormat.getCurrencyInstance().apply { maximumFractionDigits = 2 }.format(v)

    /** When to remind of a charge on [next], and how many days before it that is: two days before at 9, else as soon as is still in time. Null when it's too late. */
    fun reminder(next: LocalDate, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): Pair<java.time.LocalDateTime, Int>? {
        for (d in listOf(2, 1, 0)) next.minusDays(d.toLong()).atTime(9, 0).let { if (it.isAfter(now)) return it to d }
        return now.plusHours(1).takeIf { it.toLocalDate() == next }?.let { it to 0 }
    }

    fun daysUntil(d: LocalDate, now: LocalDate = LocalDate.now()) = ChronoUnit.DAYS.between(now, d)
}

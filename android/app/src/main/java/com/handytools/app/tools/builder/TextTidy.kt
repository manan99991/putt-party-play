package com.handytools.app.tools.builder

/**
 * Plain-text helpers behind the Tidy text, Find details and Spreadsheet blocks. Pure and deterministic so they are
 * unit-tested off-device. These are the same rules as the iOS twin (`TextTidy.swift`).
 */
object TextTidy {
    private val NEWLINE = Regex("[\\n\\u000B\\u000C\\r\\u0085\\u2028\\u2029]")
    private val SPACES = Regex("[\\s\\u00A0]+")

    /**
     * Collapses runs of spaces, trims every line, removes blank gaps and repeated lines (ignoring case).
     * `oneParagraph` reflows the kept lines into a single flowing paragraph (the pasted-from-PDF case);
     * the default keeps the line/paragraph structure the writer had.
     */
    fun clean(text: String, oneParagraph: Boolean = false): String {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        var lastBlank = true            // also drops blank lines at the very top
        for (raw in text.split(NEWLINE)) {
            val line = raw.split(SPACES).filter { it.isNotEmpty() }.joinToString(" ")
            if (line.isEmpty()) {
                if (!lastBlank) { out.add(""); lastBlank = true }
                continue
            }
            if (!seen.add(line.lowercase())) continue
            out.add(line); lastBlank = false
        }
        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.size - 1)
        if (oneParagraph) {
            // Reflow: consecutive non-blank lines join with a space; a blank gap is a paragraph break.
            val paragraphs = ArrayList<String>()
            val current = ArrayList<String>()
            for (line in out) {
                if (line.isEmpty()) {
                    if (current.isNotEmpty()) { paragraphs.add(current.joinToString(" ")); current.clear() }
                } else current.add(line)
            }
            if (current.isNotEmpty()) paragraphs.add(current.joinToString(" "))
            return paragraphs.joinToString("\n\n")
        }
        return out.joinToString("\n")
    }

    /** Maps the Tidy-text "shape" option to the `oneParagraph` flag. Default/"lines" preserves line breaks. */
    fun reflowsToParagraph(shape: String?): Boolean = shape == "paragraph"

    data class Details(val links: List<String> = emptyList(), val emails: List<String> = emptyList(), val phones: List<String> = emptyList()) {
        fun isEmpty() = links.isEmpty() && emails.isEmpty() && phones.isEmpty()
        /** One section per kind that was found, e.g. "Links\nhttps://..." */
        val text: String get() = listOf("Links" to links, "Emails" to emails, "Phones" to phones)
            .filter { it.second.isNotEmpty() }
            .joinToString("\n\n") { it.first + "\n" + it.second.joinToString("\n") }
    }

    // A phone number is 10 digits (optionally with a country code), not part of a longer digit run,
    // so a card or account number is never mistaken for one.
    private val PHONE = Regex("""(?<!\d)(?:\+?\d{1,3}[\s.-]?)?(?:\(\d{3}\)|\d{3})[\s.-]?\d{3}[\s.-]?\d{4}(?!\d)""")
    private val EMAIL = Regex("""[A-Z0-9._%+-]+@[A-Z0-9-]+(?:\.[A-Z0-9-]+)*\.[A-Z]{2,}""", RegexOption.IGNORE_CASE)
    private val LINK = Regex("""(?:https?://|www\.)[^\s<>\x22\x27]+""", RegexOption.IGNORE_CASE)

    fun details(text: String): Details = Details(
        links = unique(LINK.findAll(text).map { trimTail(it.value) }.toList()),
        emails = unique(EMAIL.findAll(text).map { it.value }.toList()),
        phones = unique(PHONE.findAll(text).map { it.value.trim() }.toList()),
    )

    /** Sentence punctuation that ends a link in running text is not part of the link. */
    private fun trimTail(s: String): String = s.trimEnd('.', ',', ';', ':', '!', '?', ')')

    private fun unique(a: List<String>): List<String> {
        val seen = HashSet<String>()
        return a.filter { seen.add(it.lowercase()) }
    }

    // MARK: spreadsheet

    /** Split a line into columns on tabs, pipes, 2+ spaces or commas (whichever the line uses). */
    fun columns(line: String): List<String> {
        if (line.contains('\t')) return line.split('\t').map { it.trim() }
        if (line.contains('|')) return line.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val bySpaces = line.split("  ").map { it.trim() }.filter { it.isNotEmpty() }
        if (bySpaces.size >= 2) return bySpaces
        if (line.contains(',')) return line.split(',').map { it.trim() }
        return listOf(line.trim())
    }

    fun csv(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun tableCsv(text: String): String {
        val rows = text.split(NEWLINE).filter { it.isNotBlank() }.map { columns(it) }
        val width = rows.maxOfOrNull { it.size } ?: 0
        return rows.joinToString("\n") { r -> (r + List(maxOf(0, width - r.size)) { "" }).joinToString(",") { csv(it) } }
    }

    // MARK: links without tracking (the same junk list as the iOS LinkCleaner)

    private val JUNK = setOf("fbclid", "gclid", "gclsrc", "dclid", "msclkid", "mc_cid", "mc_eid", "igshid", "yclid", "twclid", "ttclid", "_hsenc", "_hsmi",
        "mkt_tok", "ref", "ref_", "ref_src", "ref_url", "spm", "si", "feature", "trk", "_ga", "_gl", "s_kwcid", "ncid", "cmpid", "linkid", "ascsubtag")
    private val JUNK_PREFIX = listOf("utm_", "pk_", "piwik_", "matomo_", "mtm_", "ga_", "hsa_", "oly_", "vero_", "at_")

    /** One link with its tracking parameters removed. Anything that isn't a plain http(s) link comes back unchanged. */
    fun cleanLink(raw: String): String {
        val url = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
        val hash = url.indexOf('#').let { if (it < 0) url.length else it }
        val q = url.indexOf('?')
        if (q < 0 || q > hash) return url
        val kept = url.substring(q + 1, hash).split('&').filter { part ->
            val n = part.substringBefore('=').lowercase()
            part.isNotEmpty() && n !in JUNK && JUNK_PREFIX.none { n.startsWith(it) }
        }
        return url.substring(0, q) + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + url.substring(hash)
    }

    /** Every web link in the text with its tracking removed. Null when the text has no links. */
    fun cleanLinks(text: String): String? {
        val links = details(text).links
        if (links.isEmpty()) return null
        var out = text
        for (l in links) out = out.replace(l, cleanLink(l))
        return out.trim().takeIf { links.size > 1 || it != links[0] } ?: cleanLink(links[0])
    }

    /** The scam checker's verdict as a few plain lines: the verdict, the main reasons, and one thing to do. */
    fun scamReport(verdict: String, reasons: List<String>, linkNotes: List<String>, advice: String?): String =
        (listOf("$verdict.") + reasons.take(4).map { "• $it" } + linkNotes.map { "• $it" } + (advice?.let { listOf("", it) } ?: emptyList())).joinToString("\n")

    // MARK: size limits, pixel sizes and the watermark line (same values and wording as iOS ChainImage)

    /** Size limits a tool can pick, in megabytes. The small ones are for upload forms that demand 20, 50 or 100 KB. */
    val LIMITS = listOf(0.02, 0.05, 0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0)
    fun limitLabel(mb: Double): String =
        if (mb < 1) "${Math.round(mb * 1000)} KB" else "${if (mb == Math.floor(mb)) mb.toLong().toString() else mb.toString()} MB"

    /** Pixel sizes offered by "Exact pixel size". 413x531 is a 35x45 mm passport photo at 300 dpi. */
    val SIZES = listOf("35x45 mm photo (413x531)" to "413x531", "2x2 inch photo (600x600)" to "600x600", "Square 1080" to "1080x1080",
        "Portrait 4:5 (1080x1350)" to "1080x1350", "Wide 16:9 (1920x1080)" to "1920x1080")

    /** "413x531" (also "413 x 531" or "413×531") as width and height; null if it isn't two sensible numbers. */
    fun pixels(s: String): Pair<Int, Int>? {
        val parts = s.lowercase().replace("×", "x").split('x').map { it.trim() }
        if (parts.size != 2) return null
        val w = parts[0].toIntOrNull() ?: return null
        val h = parts[1].toIntOrNull() ?: return null
        return if (w in 16..8000 && h in 16..8000) w to h else null
    }

    /** The watermark line: the tool's words (or a safe default) plus the day it was made. */
    fun watermarkLine(words: String, day: java.util.Date, dated: Boolean = true): String = if (!dated && words.isNotBlank()) words.trim() else
        (words.trim().ifEmpty { "For verification only" }) + " · " + java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(day)

    // MARK: file names for results (same rules as iOS ChainName)

    /** "{date}" becomes today's date and "{tool}" the tool's name; characters a file name can't hold are dropped; several results get -1, -2... */
    fun fileName(pattern: String?, tool: String, day: java.util.Date = java.util.Date(), index: Int? = null, ext: String): String {
        val ymd = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(day)
        var base = (pattern ?: "").replace("{date}", ymd).replace("{day}", java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(day)).replace("{tool}", tool).replace("{month}", ymd.take(7))
            .filter { it !in "/\\:*?\"<>|" && !it.isISOControl() }
            .trim { it.isWhitespace() || it == '.' }
        if (base.length > 80) base = base.take(80).trim()
        if (base.isEmpty()) base = tool.filter { it !in "/\\:*?\"<>|" && !it.isISOControl() }.trim { it.isWhitespace() || it == '.' }.take(60).ifEmpty { if (index == null) "Tenzy-result" else "Tenzy" }
        return base + (index?.let { "-$it" } ?: "") + "." + ext
    }

    // MARK: a sheet that grows (same rules as iOS RunningList)

    const val DEFAULT_LIST = "Expenses {month}"

    /** The old sheet plus the new rows. If the new rows start with the sheet's own header line it is not repeated. Blank lines are dropped. */
    fun mergedList(existing: String, incoming: String, today: java.util.Date = java.util.Date()): String {
        // An expense sheet also refuses a receipt it already has under another name, a blank date, a form's own words and a tax that can't be.
        com.handytools.app.tools.receipts.ExpenseCheck.merged(existing, incoming, today)?.let { return it }
        fun rows(s: String) = s.split(NEWLINE).map { it.trim() }.filter { it.isNotEmpty() }
        val old = rows(existing)
        var new = rows(incoming)
        if (old.isNotEmpty() && new.firstOrNull() == old.first()) new = new.drop(1)
        return (old + new).joinToString("\n")
    }

    // MARK: other ways in (same rules as iOS InputText)

    /** Adds new words under what is already in the box, without piling up blank lines. */
    fun joined(existing: String, adding: String): String {
        val a = existing.trim(); val b = adding.trim()
        return when { a.isEmpty() -> b; b.isEmpty() -> a; else -> a + "\n" + b }
    }

    /** A contact as plain lines (name, company, each phone, each email), which is what the text steps read. */
    fun contactLines(name: String, company: String, phones: List<String>, emails: List<String>): String =
        (listOf(name, company) + phones + emails).map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    /** Entries below the header line. A sheet with only a header has none. */
    fun sheetRows(text: String): Int = maxOf(0, text.split(NEWLINE).count { it.isNotBlank() } - 1)

    /** The sheet without its last entry (the row added by mistake). Null when there is no entry to remove. */
    fun withoutLastRow(text: String): String? {
        val lines = text.split(NEWLINE).filter { it.isNotBlank() }
        return if (lines.size > 1) lines.dropLast(1).joinToString("\n") else null
    }

    /** "12 entries · changed today". */
    fun sheetSummary(rows: Int, daysAgo: Int): String {
        val count = when (rows) { 0 -> "No entries yet"; 1 -> "1 entry"; else -> "$rows entries" }
        val whenText = when { daysAgo <= 0 -> "changed today"; daysAgo == 1 -> "changed yesterday"; else -> "changed $daysAgo days ago" }
        return "$count · $whenText"
    }

    /** One row for an expense sheet from what the receipt reader found. */
    fun expenseRow(dateMs: Long?, merchant: String, total: String, tax: String = ""): String {
        val date = dateMs?.let { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(it)) } ?: ""
        val x = com.handytools.app.tools.receipts.ExpenseCheck
        return "Date,Merchant,Total,Tax,Currency\n${csv(x.dateCell(date))},${csv(merchant.trim())},${csv(x.totalCell(total.filter { it.isDigit() || it == '.' }))},${tax.filter { it.isDigit() || it == '.' }},"
    }

    // MARK: WhatsApp without saving a number (same rules as iOS ChainText.chatLink)

    /** A wa.me link for the number in the text. A number written without a country code gets [countryCode]. Null when there is no usable number. */
    fun chatLink(text: String, countryCode: String): String? {
        val raw = (details(text).phones.firstOrNull() ?: text).trim()
        var digits = raw.filter { it in '0'..'9' }
        if (digits.length !in 7..15) return null
        if (!raw.startsWith("+")) {
            if (digits.startsWith("00")) digits = digits.drop(2)
            else {
                if (digits.startsWith("0")) digits = digits.drop(1)
                if (digits.length <= 10) digits = countryCode.filter { it in '0'..'9' } + digits   // longer: it already has its country code
            }
        }
        return "https://wa.me/$digits"
    }

    /** Country calling code for a region ("US" -> "1"). Unknown regions fall back to "1"; the step lets it be changed. */
    fun callingCode(region: String?): String = mapOf("US" to "1", "CA" to "1", "IN" to "91", "GB" to "44", "AU" to "61", "DE" to "49", "FR" to "33", "ES" to "34",
        "IT" to "39", "NL" to "31", "BR" to "55", "MX" to "52", "AE" to "971", "SA" to "966", "SG" to "65", "PK" to "92", "BD" to "880", "ID" to "62", "PH" to "63",
        "NG" to "234", "ZA" to "27", "KE" to "254", "JP" to "81", "KR" to "82", "TR" to "90", "EG" to "20")[(region ?: "").uppercase()] ?: "1"

    /** What "Identify it" says: the barcode first if there is one, then each guess with how sure it is. Same wording as iOS. */
    fun identifyLines(barcode: String?, labels: List<Pair<String, Float>>): String =
        (listOfNotNull(barcode?.takeIf { it.isNotBlank() }?.let { "Barcode $it" }) +
            labels.map { (name, sure) -> "$name (${Math.round(sure * 100)}% sure)" }).joinToString("\n")

    // MARK: video size limits (same values as iOS ChainText)

    /** Size limits a video tool can pick, in megabytes: chat apps, email, and upload forms. */
    val VIDEO_LIMITS = listOf(10, 16, 25, 50, 100)
    fun videoLimit(setting: String?): Double = (setting?.toDoubleOrNull() ?: 25.0).let { if (it <= 0) 1.0 else it }.coerceIn(0.1, 2000.0)

    /** The video bitrate that lands a clip of this length under the limit, leaving room for sound and the file's own overhead. */
    fun videoBitrate(targetBytes: Long, durationMs: Long): Int =
        if (durationMs <= 0L) 2_000_000 else ((targetBytes.toDouble() * 8.0 * 0.88) / (durationMs / 1000.0) - 128_000.0).toInt().coerceIn(200_000, 12_000_000)

    /** The tallest picture that still looks good at that bitrate. The caller never goes above the video's own height. */
    fun videoHeight(bitrate: Int): Int = when { bitrate < 900_000 -> 360; bitrate < 1_800_000 -> 480; bitrate < 4_000_000 -> 720; else -> 1080 }

    // MARK: return windows (same rules as iOS ChainText)

    val RETURN_WINDOWS = listOf(14, 30, 60, 90)
    fun returnDays(setting: String?): Int = (setting?.toIntOrNull() ?: 30).coerceIn(1, 365)

    /** 9:00 in the morning, [days] after the day it was bought (today when the receipt shows no date). */
    fun returnDeadline(purchasedMs: Long?, days: Int, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
        java.util.Calendar.getInstance(zone).apply {
            timeInMillis = purchasedMs ?: now
            add(java.util.Calendar.DAY_OF_YEAR, days)
            set(java.util.Calendar.HOUR_OF_DAY, 9); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun returnTitle(merchant: String): String = merchant.trim().let { if (it.isEmpty()) "Last day to return" else com.handytools.app.I18n.f("Last day to return: %@", it) }

    // MARK: Wi-Fi details in text (same rules as iOS ChainText.wifi)

    private val WIFI_NAME_KEYS = listOf("network name", "wifi name", "wi-fi name", "ssid", "network", "wi-fi", "wifi")
    private val WIFI_PASS_KEYS = listOf("password", "passphrase", "passcode", "pass", "pwd", "pw", "key")

    private fun labelled(line: String, keys: List<String>): String? {
        val lower = line.lowercase()
        for (k in keys) {
            if (!lower.startsWith(k)) continue
            val rest = line.drop(k.length).trimStart(' ')
            if (rest.isEmpty() || (rest[0] != ':' && rest[0] != '=')) continue
            return rest.drop(1).trim()
        }
        return null
    }

    /**
     * The network name and password written in some text, or null when no name is there. Labels must be followed by
     * ":" or "=". With no labels at all, exactly two lines are read as name then password.
     */
    fun wifi(text: String): Pair<String, String>? {
        val parts = ArrayList<String>()
        for (line in text.split(NEWLINE)) {
            var pieces = listOf(line)
            for (sep in listOf(" / ", " | ", ",", "  ")) pieces = pieces.flatMap { it.split(sep) }
            parts.addAll(pieces.map { it.trim() }.filter { it.isNotEmpty() })
        }
        var name: String? = null; var pass: String? = null
        for (p in parts) {
            val n = labelled(p, WIFI_NAME_KEYS)
            if (n != null) { if (name == null && n.isNotEmpty()) name = n; continue }
            val w = labelled(p, WIFI_PASS_KEYS)
            if (w != null && pass == null) pass = w
        }
        // No labels at all: two single words are a name and a password. Anything wordier is just a sentence.
        if (name == null && pass == null && parts.size == 2 && ' ' !in parts[0] && ' ' !in parts[1]) return parts[0] to parts[1]
        return name?.let { it to (pass ?: "") }
    }

    /** The text a Wi-Fi QR code holds. A network with no password is marked open. */
    fun wifiCode(text: String): String? {
        val w = wifi(text) ?: return null
        fun esc(s: String) = buildString { s.forEach { if (it in "\\;,:\"") append('\\'); append(it) } }
        return if (w.second.isEmpty()) "WIFI:T:nopass;S:${esc(w.first)};;" else "WIFI:T:WPA;S:${esc(w.first)};P:${esc(w.second)};;"
    }

    /** Equal slots down a sheet, one per picture, separated by the margin: left, top, right, bottom. */
    fun slots(count: Int, width: Float, height: Float, margin: Float): List<FloatArray> {
        if (count <= 0) return emptyList()
        val h = (height - margin * (count + 1)) / count
        return (0 until count).map { floatArrayOf(margin, margin + it * (h + margin), width - margin, margin + it * (h + margin) + h) }
    }

    // -------------------------------------------------------------- recordings, PDFs, links, video parts (same rules as iOS)

    /** A recording or any other sound file, by its ending. */
    // The common audio file endings, so a recording is recognised as audio however it arrives — an
    // external recorder's MP3/WAV, a WhatsApp/Telegram voice note (opus/ogg), an m4a/caf memo, an old
    // AMR/AIFF, a WMA. (Android's MediaCodec decodes most of these natively.)
    fun isAudio(ext: String) = ext.lowercase() in listOf(
        "m4a", "m4b", "m4r", "mp3", "mp2", "mpga", "wav", "wave", "aac", "caf", "ogg", "oga", "opus",
        "flac", "aiff", "aif", "aifc", "amr", "wma", "au", "snd", "aax",
    )

    /** Lengths "Keep the start or the end" can pick, in seconds: story and status limits. */
    val TRIM_LENGTHS = listOf(15, 30, 60, 90)
    /** The part of a video to keep, in milliseconds. [side] is "first" or "last"; a video shorter than the length is kept whole. */
    fun trimWindow(side: String?, secs: String?, durationMs: Long): Pair<Long, Long> {
        val want = (secs?.toIntOrNull() ?: 30).coerceIn(1, 86_400) * 1000L
        val d = durationMs.coerceAtLeast(0L)
        return if (d <= want) 0L to d else if (side == "last") (d - want) to d else 0L to want
    }
    /** Quarter turns "Turn it" can make, clockwise: to the right, to the left, or upside down. Anything else turns right. */
    fun turnDegrees(setting: String?): Int = when (setting) { "left" -> 270; "flip" -> 180; else -> 90 }

    /** Size limits a PDF tool can pick, in megabytes. */
    val PDF_LIMITS = listOf(1, 2, 5, 10, 20)
    fun pdfLimit(setting: String?): Double = (setting?.toDoubleOrNull() ?: 5.0).let { if (it <= 0) 1.0 else it }.coerceIn(0.05, 200.0)

    /**
     * "1-3, 5" as page positions counted from zero, in the order written, without repeats, only pages that exist.
     * Empty or unreadable means every page.
     */
    fun pageList(setting: String, count: Int): List<Int> {
        val out = ArrayList<Int>()
        for (raw in setting.replace('–', '-').split(',', ';', ' ')) {
            val part = raw.trim()
            if (part.isEmpty()) continue
            val ends = part.split('-').map { it.trim().toIntOrNull() }
            if (ends.size == 2 && ends[0] != null && ends[1] != null) {
                val lo = maxOf(1, minOf(ends[0]!!, ends[1]!!)); val hi = minOf(count, maxOf(ends[0]!!, ends[1]!!))
                var p = lo
                while (p <= hi) { if (p - 1 !in out) out.add(p - 1); p++ }
            } else if (ends.size == 1) {
                val p = ends[0]
                if (p != null && p in 1..count && p - 1 !in out) out.add(p - 1)
            }
        }
        return if (out.isEmpty()) (0 until maxOf(0, count)).toList() else out
    }

    /** Languages "Translate" offers: the ones both iPhone and Android can translate on the phone. */
    val LANGUAGES = listOf("en" to "English", "es" to "Spanish", "fr" to "French", "de" to "German", "it" to "Italian", "pt" to "Portuguese", "hi" to "Hindi",
        "ar" to "Arabic", "zh" to "Chinese", "ja" to "Japanese", "ko" to "Korean", "ru" to "Russian", "tr" to "Turkish", "nl" to "Dutch",
        "pl" to "Polish", "id" to "Indonesian", "vi" to "Vietnamese", "th" to "Thai", "uk" to "Ukrainian")
    fun languageName(code: String?): String = LANGUAGES.firstOrNull { it.first == code }?.second ?: "English"
    /** The same name in the app's language, for showing: a Hindi page said "German". */
    fun languageShown(code: String?, inLang: String = com.handytools.app.I18n.lang): String = if (inLang == "en") languageName(code) else java.util.Locale.forLanguageTag(languageCode(code)).getDisplayLanguage(java.util.Locale.forLanguageTag(inLang)).ifEmpty { languageName(code) }
    fun languageCode(setting: String?): String = LANGUAGES.firstOrNull { it.first == setting }?.first ?: "en"

    val REWRITE_STYLES = listOf("clear" to "Clearer", "short" to "Shorter", "friendly" to "Friendlier", "formal" to "More formal")
    fun rewriteStyle(setting: String?): String = REWRITE_STYLES.firstOrNull { it.first == setting }?.first ?: "clear"

    /** The link a "Read the page" step should open: the first web link in the text, with https added if it has none. */
    fun pageLink(text: String): String? = details(text).links.firstOrNull()?.let { if (it.startsWith("http", ignoreCase = true)) it else "https://$it" }

    /** Shapes a summary: a flowing paragraph (default), or one bullet per sentence when set to bullets. */
    fun summaryText(sentences: List<String>, bullets: Boolean): String =
        if (bullets) sentences.joinToString("\n") { "• $it" } else sentences.joinToString(" ")

    /** QR "sturdiness" option → error-correction level. High (H) survives scuffs and a centre logo. */
    fun qrCorrection(s: String?): String = if (s == "high") "H" else "M"

    private val I = setOf(RegexOption.IGNORE_CASE)
    private val IS = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    private val TAG = Regex("<[^>]+>")
    private val ENTITY = Regex("&#?[a-z0-9]+;", I)
    private val BLANKS = Regex("[ \\t\u00A0]+")
    private val ENTITIES = listOf("&nbsp;" to " ", "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'", "&rsquo;" to "'", "&lsquo;" to "'",
        "&ldquo;" to "\"", "&rdquo;" to "\"", "&mdash;" to "-", "&ndash;" to "-", "&hellip;" to "...")

    private fun plain(html: String): String {
        var t = html.replace(TAG, " ")
        for ((a, b) in ENTITIES) t = t.replace(a, b)
        return t.replace(ENTITY, " ").replace(BLANKS, " ").trim(' ')
    }

    /**
     * The readable words of a web page: its title, then its headings and paragraphs. Menus, scripts, forms and footers
     * are dropped. Empty when the page has no readable text.
     */
    fun article(html: String): String {
        val title = Regex("<title[^>]*>.*?</title>", IS).find(html)?.value?.let { plain(it) } ?: ""
        var h = html
        for (tag in listOf("script", "style", "nav", "footer", "header", "aside", "noscript", "svg", "form", "iframe", "button", "head", "title")) {
            h = h.replace(Regex("<$tag\\b[^>]*>.*?</$tag>", IS), " ")
        }
        h = h.replace(Regex("<!--.*?-->", IS), " ")
        h = Regex("<article\\b[^>]*>.*?</article>", IS).find(h)?.value ?: Regex("<main\\b[^>]*>.*?</main>", IS).find(h)?.value ?: h
        h = h.replace(Regex("\\s+"), " ")          // line breaks in the page's source mean nothing; only its tags do
        h = h.replace(Regex("<li\\b[^>]*>", I), "\n• ")
        h = h.replace(Regex("<br\\s*/?>|</p>|</h[1-6]>|</li>|</div>|</tr>|</blockquote>|</section>", I), "\n")
        val lines = h.split('\n').map { plain(it) }.filter { it.isNotEmpty() && it != "•" }.toMutableList()
        if (title.isNotEmpty() && lines.firstOrNull() != title) lines.add(0, title)
        return lines.joinToString("\n")
    }

    // ------------------------------------------------------------------ "Try another look" under a result (as the iPhone)

    val QR_STYLES = listOf("classic" to "Classic", "dots" to "Dots", "rounded" to "Rounded", "color" to "Color", "card" to "Scan me card")
    val VIDEO_GIF_LOOKS = listOf("normal" to "Normal", "slow" to "Slow motion", "fast" to "Fast", "small" to "Small for chat", "sharp" to "Sharp for posting")
    /** How a video GIF look is made: how much of the video (ms), frames, playback speed and width. */
    data class VideoGifLook(val spanMs: Long, val frames: Int, val speed: Double, val width: Int)
    fun videoGifLook(id: String?): VideoGifLook = when (id) {
        "slow" -> VideoGifLook(3000, 30, 0.5, 480)
        "fast" -> VideoGifLook(12000, 48, 2.0, 480)
        "small" -> VideoGifLook(6000, 36, 1.0, 320)
        "sharp" -> VideoGifLook(6000, 60, 1.0, 720)
        else -> VideoGifLook(6000, 48, 1.0, 480)
    }
    val HIDE_WHAT = listOf("all" to "Faces and all writing", "numbers" to "Faces and numbers", "faces" to "Only faces", "words" to "Only the writing")
    val HIDE_STYLES = listOf("block" to "Black bars", "pixelate" to "Pixelate", "emoji" to "Emoji")
    val BACKDROPS = listOf("white" to "White", "grey" to "Soft gray", "studio" to "Studio fade", "shadow" to "White with shadow")
    val TALL_FITS = listOf("crop" to "Fill the screen", "blur" to "Whole video, blurred edges")
    val SUMMARY_LENGTHS = listOf("1" to "1 sentence", "3" to "3 sentences", "5" to "5 sentences")
    val SUMMARY_FORMATS = listOf("text" to "Paragraph", "bullets" to "Bullet points")
    val READ_SPEEDS = listOf("slow" to "Slow", "normal" to "Normal", "fast" to "Fast")
    /** Before and after on Android is one picture: the two side by side, one above the other, or split down the middle. */
    val REVEAL_STYLES = listOf("side" to "Side by side", "stack" to "One above the other", "half" to "Half and half")

    /** One row of choices under a result: which step it changes, the setting, a title, the choices and the default. */
    data class LookGroup(val step: Int, val key: String, val title: String, val options: List<Pair<String, String>>, val fallback: String)

    /** The choices offered under a result of a tool made of [blocks]. Fun photos, voices, boomerangs and speeds have their own. */
    fun resultLooks(blocks: List<Block>): List<LookGroup> {
        val out = ArrayList<LookGroup>()
        val i = blocks.lastIndex
        if (i < 0) return out
        when (blocks[i]) {
            Block.VIDEO_GIF -> out += LookGroup(i, "look", "Try another look", VIDEO_GIF_LOOKS, "normal")
            Block.MAKE_QR, Block.WIFI_QR, Block.CONTACT_QR -> out += LookGroup(i, "style", "Try another style", QR_STYLES, "classic")
            Block.HIDE_SENSITIVE -> out += LookGroup(i, "style", "Cover them with", HIDE_STYLES, "block")
            Block.VIDEO_VERTICAL -> out += LookGroup(i, "fit", "Try another fit", TALL_FITS, "crop")
            Block.REWRITE -> out += LookGroup(i, "style", "Try another tone", REWRITE_STYLES, "clear")
            Block.SUMMARIZE -> { out += LookGroup(i, "sentences", "How long", SUMMARY_LENGTHS, "3"); out += LookGroup(i, "format", "Layout", SUMMARY_FORMATS, "text") }
            Block.READ_ALOUD -> out += LookGroup(i, "speed", "Speed", READ_SPEEDS, "normal")
            // The celebrations nearest in the calendar first, as the iPhone's menu orders them.
            Block.VIDEO_CELEBRATE -> out += LookGroup(i, "theme", "Try another celebration",
                com.handytools.app.tools.studio.CelebrateThemes.ordered().take(8).map { it.id to "${it.emoji} ${it.name}" }, "")
            else -> {}
        }
        val resize = blocks.indexOf(Block.RESIZE_PHOTO)
        if (Block.CUTOUT in blocks && resize >= 0) out += LookGroup(resize, "backdrop", "Try another backdrop", BACKDROPS, "white")
        return out
    }

    /** The looks a collage can be switched between on its result: id to label. The first is the default. */
    val COLLAGE_LOOKS = listOf("grid" to "Grid", "hero" to "Big first photo", "mosaic" to "Magazine", "strip" to "Photo strip", "black" to "Grid on black")

    /** The looks a GIF of your photos can be switched between on its result. The first is the default. */
    val GIF_LOOKS = listOf("normal" to "Normal", "slow" to "Slow", "fast" to "Fast", "bounce" to "Back and forth", "fade" to "Fade between")

    /** One frame of a photos GIF: photo [from] blended [mix] (0..1) of the way to photo [to], shown [delayCs] hundredths of a second. */
    data class GifFrame(val from: Int, val to: Int, val mix: Float, val delayCs: Int)

    /** A photos GIF's frames in play order, as the iPhone: a fade holds each photo then dissolves into the next, the last back into the first. */
    fun gifTimeline(count: Int, look: String): List<GifFrame> {
        if (count <= 0) return emptyList()
        return when (look) {
            "slow" -> (0 until count).map { GifFrame(it, it, 0f, 120) }
            "fast" -> (0 until count).map { GifFrame(it, it, 0f, 25) }
            "bounce" -> loopOrder(count, null).map { GifFrame(it, it, 0f, 40) }
            "fade" -> if (count < 2) listOf(GifFrame(0, 0, 0f, 80)) else (0 until count).flatMap { i ->
                listOf(GifFrame(i, i, 0f, 80)) + (1..5).map { k -> GifFrame(i, (i + 1) % count, k / 6f, 7) }
            }
            else -> (0 until count).map { GifFrame(it, it, 0f, 60) }
        }
    }

    /**
     * Where each photo goes in a collage look on a [w] by [h] canvas with [gap] between and around: (left, top, right, bottom).
     * "hero": the first photo big on top, the rest in rows of up to 3 under it. "mosaic": rows of 2 then 3, alternating.
     * "strip": one column. Anything else: as-square-as-possible rows.
     */
    fun collageFrames(look: String, count: Int, w: Float, h: Float, gap: Float): List<FloatArray> {
        if (count <= 0) return emptyList()
        val l = gap; val t = gap; val r = w - gap; val b = h - gap
        if (count == 1) return listOf(floatArrayOf(l, t, r, b))
        fun rows(sizes: List<Int>, l: Float, t: Float, r: Float, b: Float): List<FloatArray> {
            val rh = (b - t - gap * (sizes.size - 1)) / sizes.size
            return sizes.withIndex().flatMap { (i, n) ->
                val y = t + i * (rh + gap); val cw = (r - l - gap * (n - 1)) / n
                (0 until n).map { j -> floatArrayOf(l + j * (cw + gap), y, l + j * (cw + gap) + cw, y + rh) }
            }
        }
        fun grid(n: Int, l: Float, t: Float, r: Float, b: Float, maxPerRow: Int = n): List<FloatArray> {
            var cols = Math.round(Math.sqrt(n * ((r - l) / maxOf(1f, b - t)).toDouble())).toInt().coerceAtLeast(1)
            cols = minOf(cols, maxPerRow, n)
            val sizes = mutableListOf<Int>(); var left = n
            while (left > 0) { val k = minOf(cols, left); sizes += k; left -= k }
            return rows(sizes, l, t, r, b)
        }
        return when (look) {
            "hero" -> {
                val top = t + (b - t - gap) * (if (count <= 3) 0.6f else 0.55f)
                listOf(floatArrayOf(l, t, r, top)) + grid(count - 1, l, top + gap, r, b, 3)
            }
            "mosaic" -> {
                val sizes = mutableListOf<Int>(); var left = count; var two = true
                while (left > 0) { val k = minOf(left, if (two) 2 else 3); sizes += k; left -= k; two = !two }
                rows(sizes, l, t, r, b)
            }
            "strip" -> rows(List(count) { 1 }, l, t, r, b)
            else -> grid(count, l, t, r, b)
        }
    }

    /** How many columns and rows a collage of [count] pictures gets: as square as it can be. */
    fun collageGrid(count: Int): Pair<Int, Int> {
        if (count <= 0) return 0 to 0
        val cols = Math.ceil(Math.sqrt(count.toDouble())).toInt()
        return cols to Math.ceil(count.toDouble() / cols).toInt()
    }

    /** What "Location" puts in the text box: the address when the phone knows it, and a map link anyone can open. */
    fun locationText(latitude: Double, longitude: Double, address: String): String {
        val link = "https://maps.google.com/?q=" + String.format(java.util.Locale.US, "%.5f,%.5f", latitude, longitude)
        val a = address.trim()
        return (if (a.isEmpty()) "I'm here:" else com.handytools.app.I18n.f("I'm here: %@", a)) + "\n" + link
    }

    // ------------------------------------------------------------------ just for fun

    /** Emojis "Emoji over faces" offers. The first is the default. */
    val FACE_EMOJIS = listOf("😀", "😎", "🤡", "🐶", "🐱", "👽", "🤖", "🎃")
    fun faceEmoji(setting: String?): String = if (setting in FACE_EMOJIS) setting!! else FACE_EMOJIS[0]

    /** A line of meme text as it is drawn: capitals, one line's worth of spaces, at most 120 characters. */
    fun memeText(raw: String): String = raw.uppercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").take(120)

    /** A speed as the step keeps it, the same as on the iPhone: "slow", "fast" and "faster" (what older tools say) or how many times as fast, "0.333333" for three times slower. */
    private val SPOKEN = mapOf("slow" to 0.5, "fast" to 2.0, "faster" to 4.0)
    fun speedRate(setting: String?): Double = SPOKEN[setting] ?: setting?.toDoubleOrNull()?.takeIf { it > 0 }?.coerceIn(com.handytools.app.tools.power.Speeds.LEAST, com.handytools.app.tools.power.Speeds.MOST) ?: 0.5
    /** Null when it's no change, or more than there is. */
    fun speedSetting(rate: Double): String? { val p = com.handytools.app.tools.power.Speeds; return SPOKEN.entries.firstOrNull { p.same(it.value, rate) }?.key ?: if (p.same(rate, 1.0) || !p.ok(rate)) null else String.format(java.util.Locale.US, "%.6f", rate).trimEnd('0').trimEnd('.') }
    fun speedLabel(setting: String?): String = speedWords(speedRate(setting))
    /** "3x slower", "1.5x faster". */
    fun speedWords(rate: Double): String = if (com.handytools.app.tools.power.Speeds.same(rate, 1.0)) com.handytools.app.I18n.t("Normal speed") else com.handytools.app.I18n.f(if (rate > 1) "%@x faster" else "%@x slower", com.handytools.app.tools.power.Speeds.number(if (rate > 1) rate else 1 / rate))

    /**
     * The order a loop plays its frames in. "reverse" plays them backwards; anything else is a boomerang: forwards,
     * then back again without repeating the two end frames, so the loop has no stutter.
     */
    fun loopOrder(count: Int, style: String?): List<Int> = when {
        count <= 0 -> emptyList()
        style == "reverse" -> (0 until count).reversed().toList()
        else -> (0 until count).toList() + (if (count > 2) (1 until count - 1).reversed().toList() else emptyList())
    }

    /**
     * Voices "Change the voice" offers (the iPhone's nineteen, rendered by tools.studio.Voices: pitch moves, speed
     * doesn't), and the faster-or-slower playback each falls back to if a recording can't be rendered.
     */
    val VOICES = listOf(
        Triple("chipmunk", "Chipmunk", 1.5), Triple("helium", "Helium", 1.9), Triple("deep", "Deep", 0.75), Triple("giant", "Giant", 0.6),
        Triple("robot", "Robot", 0.9), Triple("alien", "Alien", 1.7), Triple("monster", "Monster", 0.6), Triple("walkie", "Walkie-talkie", 1.0),
        Triple("cave", "Echo cave", 0.95), Triple("ghost", "Ghost", 1.1), Triple("baby", "Baby", 1.4), Triple("oldman", "Old man", 0.9),
        Triple("underwater", "Underwater", 0.95), Triple("megaphone", "Megaphone", 1.0), Triple("villain", "Villain", 0.7),
        Triple("autotune", "Auto-tune singer", 1.0), Triple("announcer", "Stadium announcer", 0.9), Triple("radio", "Old radio", 1.0), Triple("whisper", "Whisper", 1.0),
    )
    fun voiceRate(setting: String?): Double = VOICES.firstOrNull { it.first == setting }?.third ?: 1.5

    /** The 44 bytes that start a .wav file of plain 16-bit sound. */
    fun wavHeader(sampleRate: Int, channels: Int, dataBytes: Int): ByteArray {
        val ch = maxOf(1, channels); val rate = maxOf(1, sampleRate)
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray(Charsets.US_ASCII)); b.putInt(36 + dataBytes); b.put("WAVEfmt ".toByteArray(Charsets.US_ASCII))
        b.putInt(16); b.putShort(1); b.putShort(ch.toShort()); b.putInt(rate); b.putInt(rate * ch * 2); b.putShort((ch * 2).toShort()); b.putShort(16)
        b.put("data".toByteArray(Charsets.US_ASCII)); b.putInt(dataBytes)
        return b.array()
    }

    /** How many emojis across and down a mosaic gets: 56 along the picture's long side, the other side in proportion. */
    fun mosaicGrid(width: Double, height: Double, long: Int = 56): Pair<Int, Int> = when {
        width <= 0 || height <= 0 -> 0 to 0
        width >= height -> long to maxOf(1, Math.round(long * height / width).toInt())
        else -> maxOf(1, Math.round(long * width / height).toInt()) to long
    }

    /** Emojis a mosaic is built from: a spread of every colour, so any part of a photo has a close match. */
    val MOSAIC_EMOJIS = listOf("🍎", "🌹", "🍓", "🔴", "🍅", "🍊", "🦊", "🏀", "🥕", "🟠", "🌟", "🍋", "🌻", "🟡", "🧀", "🍌", "🍏", "🌲", "🐸", "🥦", "🟢", "🍀", "🥝", "💙", "🌊", "🐳", "🔵", "🧊", "🫐", "💜", "🍇", "🔮", "🟣", "🌸", "🐷", "💗", "🍑", "🐻", "🍫", "🟤", "🥔", "🌰", "🍞", "🥜", "🧇", "🍪", "⚫", "🎱", "🖤", "🎩", "⚪", "☁️", "🥚", "🤍", "🐑", "🐘", "🪨", "🐭", "🥈", "🔘")

    /** Emoji art looks, offered side by side on the result (the same as the iPhone). */
    val MOSAIC_STYLES = listOf("classic" to "Classic", "pure" to "Just emoji", "hearts" to "Hearts", "food" to "Food",
        "animals" to "Animals", "nature" to "Nature", "bold" to "Big emoji", "fine" to "Fine detail")

    data class MosaicLook(val emojis: List<String>, val long: Int, val backed: Boolean)

    /** Each look: the emojis it may use, how many across the long side, and whether each sits on a square of the photo's colour. */
    fun mosaicLook(id: String?): MosaicLook = when (id) {
        "pure" -> MosaicLook(MOSAIC_EMOJIS, 48, false)
        "hearts" -> MosaicLook(listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🤎", "🖤", "🤍", "🩷", "🩵", "🩶", "💗", "💖"), 56, true)
        "food" -> MosaicLook(listOf("🍎", "🍓", "🍅", "🌶️", "🍊", "🥕", "🍋", "🍌", "🧀", "🌽", "🍏", "🥦", "🥒", "🥝", "🫐", "🍇", "🍆", "🍑", "🍫", "🥔", "🍞", "🥜", "🍪", "🍩", "🥚", "🍙", "🥥", "🍉", "🍒", "🥑", "🍔", "🫒"), 56, true)
        "animals" -> MosaicLook(listOf("🦊", "🐯", "🐥", "🐸", "🐢", "🦖", "🐳", "🐬", "🐟", "🦋", "🦄", "🐙", "🦩", "🐷", "🐻", "🐵", "🦁", "🐼", "🐧", "🐑", "🐘", "🐭", "🐺", "🦓", "🐞", "🐝", "🦜", "🐊", "🦍", "🐜"), 56, true)
        "nature" -> MosaicLook(listOf("🌹", "🌺", "🍁", "🍂", "🌻", "🌼", "☀️", "🌵", "🌲", "🌿", "🍀", "🌊", "💧", "❄️", "🌌", "🌙", "⭐", "🌸", "🪻", "🪨", "🌑", "☁️", "🔥", "🏔️"), 56, true)
        "bold" -> MosaicLook(MOSAIC_EMOJIS, 30, true)
        "fine" -> MosaicLook(MOSAIC_EMOJIS, 84, true)
        else -> MosaicLook(MOSAIC_EMOJIS, 56, true)
    }

    /** Meme looks: classic white capitals, a white caption band above, black bars, or bold yellow. */
    val MEME_STYLES = listOf("classic" to "Classic", "caption" to "Caption on top", "bars" to "Black bars", "pop" to "Bold yellow")

    /** Which colour in [palette] (each r, g, b from 0 to 255) is closest to the one given. -1 for an empty palette. */
    fun nearestColor(r: Int, g: Int, b: Int, palette: List<IntArray>): Int {
        var best = -1; var bestD = Int.MAX_VALUE
        palette.forEachIndexed { i, p ->
            val d = (p[0] - r) * (p[0] - r) + (p[1] - g) * (p[1] - g) + (p[2] - b) * (p[2] - b)
            if (d < bestD) { best = i; bestD = d }
        }
        return best
    }


    /**
     * Why this phone can't run a step, or null when it can. [sdk] is the Android version and [speech] whether the phone
     * has a speech recogniser. The builder greys the step out and says this; every other step stays usable.
     */
    fun unavailable(block: Block, sdk: Int, speech: Boolean): String? = when (block) {
        Block.SPEECH_TEXT -> if (sdk >= 33 && speech) null else com.handytools.app.I18n.t("It can't turn a recording into text by itself (that needs Android 13 or newer with speech recognition), and Tenzy never sends a recording away to do it.")
        Block.VIDEO_CAPTIONS -> if (sdk >= 33 && speech) null else com.handytools.app.I18n.t("It can't write captions by itself (that needs Android 13 or newer with speech recognition), and Tenzy never sends a video away to do it.")
        else -> null
    }
}

package com.handytools.app.tools.power

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What Capture decided the photo is. Labels are the prototype's "✓ Detected: X" strings. */
enum class CaptureKind(val label: String) {
    RECEIPT("Receipt"),
    CARD("Business card"),
    FLYER("Event flyer"),
    DOCUMENT("Document"),
    SIGN("Sign"),
}

/** Everything the Capture screen needs to show fields and drive the context actions. */
data class CaptureResult(
    val kind: CaptureKind,
    val text: String,
    val fields: List<Pair<String, String>>,
    // receipt
    val merchant: String = "",
    val total: String = "",
    val purchaseMs: Long? = null,
    val items: List<Pair<String, String>> = emptyList(),
    val tax: String = "",
    // business card
    val name: String = "",
    val title: String = "",
    val company: String = "",
    val email: String = "",
    val phone: String = "",
    // flyer
    val event: String = "",
    val startMs: Long? = null,
    val endMs: Long? = null,
    val venue: String = "",
    /** A day is told by counting, but not which one is meant: nothing is guessed. */
    val unsureDay: Boolean = false,
    // document / sign
    val words: Int = 0,
    /** A bill (something still to pay) and the day it's due. */
    val bill: Boolean = false,
    val dueMs: Long? = null,
    /** Nothing else on the receipt agrees with its total: "Check this total" stands beside it. */
    val check: Boolean = false,
) {
    /** One short sentence for read-aloud, like the prototype's speak() lines. */
    fun spoken(): String = when (kind) {
        CaptureKind.RECEIPT -> listOf(merchant, purchaseMs?.let { CaptureClassifier.dayFmt.format(Date(it)) }, total.takeIf { it.isNotBlank() }?.let { "total $it" })
            .filterNotNull().filter { it.isNotBlank() }.joinToString(", ").ifBlank { text }
        CaptureKind.CARD -> listOf(name, title, company).filter { it.isNotBlank() }.joinToString(", ").ifBlank { text }
        CaptureKind.FLYER -> listOf(event, startMs?.let { CaptureClassifier.whenFmt.format(Date(it)) }, venue).filterNotNull().filter { it.isNotBlank() }.joinToString(", ").ifBlank { text }
        CaptureKind.DOCUMENT, CaptureKind.SIGN -> if (bill) listOf(merchant, total, dueMs?.let { com.handytools.app.I18n.t("Due date") + " " + CaptureClassifier.dayFmt.format(Date(it)) }).filterNotNull().filter { it.isNotBlank() }.joinToString(", ").ifBlank { text } else text
    }
}

/**
 * Regex heuristics that turn recognised text into a Receipt / Business card / Event flyer /
 * Document / Sign, plus the fields each one needs. Pure text work — runs on every phone.
 */
object CaptureClassifier {
    val dayFmt: SimpleDateFormat get() = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
    val whenFmt: SimpleDateFormat get() = SimpleDateFormat("EEE d MMM yyyy · h:mm a", Locale.getDefault())

    private val moneyRe = Regex("""(?:[$£€]\s?)(\d{1,3}(?:,\d{3})+(?:\.\d{2})?|\d+\.\d{2}|\d+)|(\d{1,3}(?:,\d{3})*\.\d{2})(?!\d)""")
    private val emailRe = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val phoneRe = Regex("""(?:\+?\d{1,3}[\s.-]?)?\(?\d{3}\)?[\s.-]?\d{3}[\s.-]?\d{4}""")
    private val urlRe = Regex("""(?i)\b(?:https?://)?(?:www\.)?[a-z0-9\-]+\.(?:com|net|org|io|co|app|dev|me|us|uk)\b[^\s]*""")
    private val timeRe = Regex("""(?i)\b(\d{1,2})(?::(\d{2}))?\s*([ap])\.?m\.?\b""")
    private val timeRangeRe = Regex("""(?i)\b(\d{1,2})(?::(\d{2}))?\s*(?:([ap])\.?m\.?)?\s*[–\-—to]+\s*(\d{1,2})(?::(\d{2}))?\s*([ap])\.?m\.?""")
    private val dateRe = Regex(
        """(?i)(\d{4}-\d{1,2}-\d{1,2})""" +
            """|(\d{1,2}[/.\-]\d{1,2}[/.\-]\d{2,4})""" +
            """|((?:mon|tue|wed|thu|fri|sat|sun)[a-z]*,?\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?,?\s*(\d{4})?""" +
            """|((?:mon|tue|wed|thu|fri|sat|sun)[a-z]*,?\s+)?(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s*(\d{4})?"""
    )
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    private val receiptWords = listOf("total", "subtotal", "sub-total", "tax", "vat", "cash", "change", "visa", "mastercard", "amex", "debit", "credit", "card", "tender", "receipt", "qty", "item", "balance", "tip", "gratuity", "thank you", "store", "cashier", "order", "invoice", "amount due", "paid")
    private val cardWords = listOf("manager", "director", "head of", "engineer", "consultant", "founder", "ceo", "cto", "cfo", "coo", "vp", "president", "partner", "sales", "marketing", "designer", "developer", "attorney", "agent", "realtor", "owner", "specialist", "analyst", "associate", "executive", "officer", "lead", "coordinator", "representative", "md", "phd", "dds", "llc", "inc", "ltd", "gmbh", "corp")
    private val flyerWords = listOf("join us", "free entry", "tickets", "admission", "live music", "doors open", "rsvp", "party", "festival", "concert", "show", "market", "fair", "fundraiser", "workshop", "meetup", "open house", "sale", "grand opening", "all welcome", "everyone welcome", "food trucks", "performance", "gig", "event", "celebrat", "invite")
    private val venueWords = listOf("park", "hall", "center", "centre", "street", " st", " ave", "avenue", "road", " rd", "blvd", "boulevard", "plaza", "square", "arena", "stadium", "theater", "theatre", "church", "school", "library", "club", "bar", "cafe", "restaurant", "hotel", "room", "field", "garden", "gallery", "museum", "campus", "lane", " dr", "drive", "downtown", "suite", "floor")

    fun classify(read: String): CaptureResult {
        val text = com.handytools.app.tools.receipts.PaperDates.mended(com.handytools.app.tools.Emails.mended(read))
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        val lower = text.lowercase()
        // A bill is full of amounts and dates too, but nothing was bought and nothing can go back: it has a sum to pay and a day to pay it by.
        com.handytools.app.tools.receipts.BillRules.read(text)?.let { b -> return billResult(text, b) }
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        val money = moneyRe.findAll(text).toList()
        val emails = emailRe.findAll(text).map { it.value }.toList()
        val phones = phoneRe.findAll(text).map { it.value.trim() }.filter { it.count { c -> c.isDigit() } >= 10 }.toList()
        val dates = dateRe.findAll(text).toList()
        val times = timeRe.findAll(text).toList()
        val hasUrl = urlRe.containsMatchIn(text)

        fun count(list: List<String>) = list.count { lower.contains(it) }

        var receipt = 0
        receipt += count(receiptWords) * 2
        receipt += minOf(money.size, 6) * 2
        if (Regex("""(?i)\btotal\b""").containsMatchIn(text) && money.isNotEmpty()) receipt += 6
        if (lines.count { lineItem(it) != null } >= 2) receipt += 4
        // "SUMME EUR 16,55 … davon MwSt", "合計 ¥2,937", "कुल राशि": a sum, more than one amount, and a till's words in any of the app's languages.
        if (receipt < 20 && com.handytools.app.tools.receipts.ReceiptMoney.let { m -> m.totalWord(text) && m.tillWords(text) >= 1 && com.handytools.app.tools.receipts.ReceiptRules.amounts(m.plain(text)) >= 2 }) receipt += 12

        var card = 0
        if (emails.isNotEmpty()) card += 5
        if (phones.isNotEmpty()) card += 4
        if (hasUrl) card += 2
        card += count(cardWords) * 2
        if (lines.size in 3..12 && words <= 45) card += 3
        if (money.isNotEmpty()) card -= 3

        var flyer = 0
        flyer += count(flyerWords) * 3
        if (dates.isNotEmpty()) flyer += 3
        if (times.isNotEmpty()) flyer += 3
        if (dates.isNotEmpty() && times.isNotEmpty()) flyer += 3
        flyer += minOf(count(venueWords), 3) * 2
        if (money.size > 3) flyer -= 3
        if (emails.isNotEmpty() && phones.isNotEmpty() && dates.isEmpty()) flyer -= 4

        val sign = lines.size <= 3 && words <= 8 && text.count { it.isUpperCase() } >= (text.count { it.isLetter() } * 0.6).toInt() && money.isEmpty() && emails.isEmpty()

        val kind = when {
            receipt >= 8 && receipt >= card && receipt >= flyer && !com.handytools.app.tools.scancsv.DataGrab.headedTable(lines) -> CaptureKind.RECEIPT
            // An appointment letter has a phone, an email, a date and a time, and is neither a card nor a poster.
            Regex("""(?im)^\s*dear\b[^\n]{1,40},?\s*$""").containsMatchIn(text) || Regex("""(?i)\b(kind regards|yours sincerely|yours faithfully|sincerely yours)\b""").containsMatchIn(text) -> CaptureKind.DOCUMENT
            card >= 9 && card >= flyer -> CaptureKind.CARD
            flyer >= 9 -> CaptureKind.FLYER
            sign -> CaptureKind.SIGN
            else -> CaptureKind.DOCUMENT
        }
        return when (kind) {
            CaptureKind.RECEIPT -> receiptResult(text, lines, money, dates)
            CaptureKind.CARD -> cardResult(text, lines, emails, phones)
            CaptureKind.FLYER -> flyerResult(text, lines, dates)
            CaptureKind.SIGN -> CaptureResult(CaptureKind.SIGN, text, listOf("Type" to "Sign", "Words" to "$words"), words = words)
            CaptureKind.DOCUMENT -> {
                val type = guessDocType(lower)
                CaptureResult(CaptureKind.DOCUMENT, text, listOf("Type" to type, "Pages" to "1", "Words" to "$words"), words = words)
            }
        }
    }

    private fun billResult(text: String, b: com.handytools.app.tools.receipts.BillRules.Bill): CaptureResult {
        val sign = Regex("[$€£₹¥]").find(text)?.value.orEmpty()
        val sum = b.amount?.let { String.format(Locale.US, "%.2f", it) }.orEmpty(); val due = b.due?.atStartOfDay(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        val fields = listOfNotNull("Type" to "Bill", b.from.takeIf { it.isNotEmpty() }?.let { "From" to it }, "Amount due" to (if (sum.isEmpty()) "—" else sign + sum),
            "Due date" to (due?.let { dayFmt.format(Date(it)) } ?: "—"), b.account.takeIf { it.isNotEmpty() }?.let { "Account" to it })
        return CaptureResult(CaptureKind.DOCUMENT, text, fields, merchant = b.from, total = sum, words = text.split(Regex("\\s+")).count { it.isNotBlank() }, bill = true, dueMs = due)
    }

    /** The text read as an event (title, start and end, venue), whatever else it looks like — Data Grabber's Event view. */
    fun asEvent(read: String): CaptureResult {
        val text = com.handytools.app.tools.receipts.PaperDates.mended(com.handytools.app.tools.Emails.mended(read))
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        return flyerResult(text, lines, dateRe.findAll(text).toList())
    }

    private fun guessDocType(lower: String): String = when {
        lower.contains("agreement") || lower.contains("contract") -> "Agreement"
        lower.contains("invoice") -> "Invoice"
        lower.contains("letter") || lower.contains("dear ") -> "Letter"
        lower.contains("menu") -> "Menu"
        lower.contains("notice") -> "Notice"
        lower.contains("form") || lower.contains("signature") -> "Form"
        lower.contains("recipe") || lower.contains("ingredients") -> "Recipe"
        lower.contains("policy") -> "Policy"
        lower.contains("ticket") || lower.contains("boarding") -> "Ticket"
        else -> "Document"
    }

    // ---- receipt ----

    /** "Oat milk ........ 4.99" → ("Oat milk", "4.99"). */
    fun lineItem(line: String): Pair<String, String>? {
        val m = Regex("""^(.*?[A-Za-z].*?)\s*[.\s]{1,}\s*[$£€]?\s?(\d{1,3}(?:,\d{3})*\.\d{2})\s*[A-Z]?$""").find(line.trim()) ?: return null
        val name = m.groupValues[1].trim().trimEnd('.', ':', '-', ' ')
        if (name.isBlank() || name.length > 48) return null
        if (Regex("""(?i)\b(total|subtotal|sub-total|tax|vat|change|cash|tender|visa|mastercard|amex|debit|credit|balance|tip|due|paid)\b""").containsMatchIn(name)) return null
        return name to m.groupValues[2].replace(",", "")
    }

    private fun receiptResult(text: String, lines: List<String>, money: List<MatchResult>, dates: List<MatchResult>): CaptureResult {
        // A form's own "Shop name": only the line right under it can be the real one. Further on it's an address or what was bought,
        // and a wrong shop is worse than none (the person is asked which shop it was).
        val form = lines.indexOfFirst { com.handytools.app.tools.receipts.ExpenseCheck.isBlankName(it) }
        val head = if (form < 0) lines else lines.drop(form + 1).take(1)
        val merchant = head.firstOrNull { l ->
            l.length in 3..40 && l.any { it.isLetter() } && !com.handytools.app.tools.receipts.ExpenseCheck.isPlaceholder(l) && !moneyRe.containsMatchIn(l) && !dateRe.containsMatchIn(l) && !com.handytools.app.tools.receipts.ReceiptRules.notShop(l) &&
                !Regex("""(?i)^(receipt|invoice|tel|phone|www|http|\d)""").containsMatchIn(l)
        } ?: (if (form < 0) lines.firstOrNull()?.takeUnless { com.handytools.app.tools.receipts.ExpenseCheck.isPlaceholder(it) } else null).orEmpty()
        // The receipt rules shared with the iPhone (labels and amounts in two columns, rounded totals, cash minus change);
        // the old "total line, else the biggest amount" only when they find nothing.
        val rules = com.handytools.app.tools.receipts.ReceiptRules.read(text); val ruled = rules.total
        val totalLine = lines.lastOrNull { Regex("""(?i)\btotal\b""").containsMatchIn(it) && !Regex("""(?i)sub""").containsMatchIn(it) && moneyRe.containsMatchIn(it) }
        val total = ruled?.let { String.format(java.util.Locale.US, "%.2f", it) }
            ?: totalLine?.takeIf { !rules.check }?.let { moneyRe.findAll(it).lastOrNull()?.value?.trim() }
            ?: ""
        // By where the receipt is from: 05/12 on a rupee receipt is the 5th of December. A day still to come is a last day to return it, not the day it was bought.
        val late = java.time.LocalDate.now().plusDays(1); val days = com.handytools.app.tools.receipts.PaperPlace.days(text)
        val date = days.firstOrNull { it <= late }?.atStartOfDay(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: dates.firstNotNullOfOrNull { parseDate(it.value) }?.takeIf { days.isEmpty() && it < System.currentTimeMillis() + 86_400_000L }
        val card = Regex("""(?i)\b(visa|mastercard|master card|amex|american express|discover|debit|credit)\b[^\d\n]*(\*{2,}|x{2,}|•{2,})?\s?(\d{4})""").find(text)
            ?.let { "${it.groupValues[1].replaceFirstChar { c -> c.uppercase() }} ••${it.groupValues[3]}" }
            ?: Regex("""(?i)\b(visa|mastercard|amex|discover|cash)\b""").find(text)?.value?.replaceFirstChar { it.uppercase() }.orEmpty()
        val items = rules.items.map { it.first to String.format(java.util.Locale.US, "%.2f", it.second) }.ifEmpty { lines.mapNotNull { lineItem(it) } }
        val fields = ArrayList<Pair<String, String>>()
        fields.add("Merchant" to merchant.ifBlank { "—" })
        fields.add("Date" to (date?.let { dayFmt.format(Date(it)) } ?: "—"))
        fields.add("Total" to total.ifBlank { "—" })
        if (card.isNotBlank()) fields.add("Card" to card)
        if (items.isNotEmpty()) fields.add("Items" to "${items.size}")
        return CaptureResult(CaptureKind.RECEIPT, text, fields, merchant = merchant, total = total, purchaseMs = date, items = items, tax = rules.tax?.let { String.format(java.util.Locale.US, "%.2f", it) }.orEmpty(), check = rules.check)
    }

    private fun numeric(s: String): Double = s.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0

    // ---- business card ----

    /** A card's or an e-mail signature's person, with every number and address: what the Capture page shows and what the build steps save. */
    fun contact(read: String): com.handytools.app.tools.cards.CardReader.Card {
        val lines = com.handytools.app.tools.Emails.mended(read).lines().map { it.trim() }.filter { it.isNotBlank() }
        // An email signature's sign-offs ("Sent from my phone", "Get Outlook for…", a confidentiality line) are never a name or a company.
        val boiler = Regex("""(?i)^(sent from my|sent from|get outlook for|this (e-?mail|message)|confidential|disclaimer|please consider the environment|--+$|__+$)""")
        // One reader for every page that reads a card (Business Cards, Data Grabber, here).
        val c = com.handytools.app.tools.cards.CardReader.card(lines.filter { !boiler.containsMatchIn(it) }.joinToString("\n")); val email = c.emails.firstOrNull().orEmpty()
        // "Design Lead, Studio Nine" or "Design Lead at Studio Nine": the title, then the company on the same line.
        val split = if (c.company.isNotBlank()) null else Regex("""^(.+?)(?:,\s+|\s+at\s+|\s+[|·–—-]\s+)(.+)$""").find(c.title)?.takeIf { m -> cardWords.any { w -> Regex("""(?i)\b${Regex.escape(w)}\b""").containsMatchIn(m.groupValues[1]) } &&
            cardWords.none { w -> Regex("""(?i)\b${Regex.escape(w)}\b""").containsMatchIn(m.groupValues[2]) } }
        val name = c.name; val title = split?.groupValues?.get(1)?.trim() ?: c.title
        val generic = setOf("gmail", "yahoo", "outlook", "hotmail", "icloud", "aol", "proton", "protonmail", "live", "msn", "me", "mac", "gmx", "mail")
        val company = split?.groupValues?.get(2)?.trim() ?: c.company.ifBlank { email.substringAfter('@', "").substringBefore('.').takeIf { it.isNotEmpty() && it.lowercase() !in generic && !name.lowercase().filter { x -> x.isLetter() }.contains(it.lowercase()) }?.replaceFirstChar { it.uppercase() }.orEmpty() }
        return c.copy(title = title, company = company)
    }
    private fun cardResult(text: String, lines: List<String>, emails: List<String>, phones: List<String>): CaptureResult {
        val email = emails.firstOrNull().orEmpty(); val phone = phones.firstOrNull().orEmpty()
        val c = contact(lines.joinToString("\n")); val name = c.name; val title = c.title; val company = c.company
        val fields = ArrayList<Pair<String, String>>()
        fields.add("Name" to name.ifBlank { "—" })
        if (title.isNotBlank()) fields.add("Title" to title)
        if (company.isNotBlank()) fields.add("Company" to company)
        if (email.isNotBlank()) fields.add("Email" to email)
        if (phone.isNotBlank()) fields.add("Phone" to phone)
        return CaptureResult(CaptureKind.CARD, text, fields, name = name, title = title, company = company, email = email, phone = phone)
    }

    // ---- flyer ----

    private val BULLET = Regex("""^\s*(?:[-*•‣▪◦☐☑✓]|\d{1,2}[.)]|\[[ xX]?])\s+""")
    /** The day something is due is not the day something happens. */
    private val DEADLINE = Regex("""(?i)\b(?:due|deadline|by|before|until|expires?|return(?:s|ed)?|pay|renew|cancel)\b""")
    /** A line to act on or to reach somebody by is no place: "call Dr. Alvarez's office (630) 555-0188". */
    private val NOT_PLACE = Regex("""(?i)^(?:please )?(?:call|ring|phone|tel|text|e-?mail|fax|buy|get|pay|pick up|return|send|ask|book|bring|contact|rsvp|tickets?)\b|\(?\d{3}\)?[ .-]?\d{3}[ .-]\d{4}|\+\d[\d ()-]{7,}|\S+@\S+|\bwww\.|https?:""")
    private val PLACE by lazy { Regex("""(?i)\b(?:${venueWords.map { it.trim() }.filter { it.length > 3 || it == "bar" }.joinToString("|") { Regex.escape(it) }})\b|\d+ [\p{L} .']*\b(?:st|ave|rd|dr|ln)\b""") }
    /** A to-do list isn't one event: the line with the day (one that happens before one that's only due) gives its own title, time and place. */
    private fun oneOfList(lines: List<String>): String? {
        val bullets = lines.filter { BULLET.containsMatchIn(it) }; if (bullets.size < 2 || bullets.size * 2 < lines.size) return null
        val dated = bullets.filter { l -> dateRe.findAll(l).any { parseDate(it.value) != null } }
        return (dated.firstOrNull { !DEADLINE.containsMatchIn(it) } ?: dated.firstOrNull())?.replace(BULLET, "")?.trim()
    }

    private fun flyerResult(text0: String, lines0: List<String>, dates0: List<MatchResult>): CaptureResult {
        val single0 = oneOfList(lines0); val text = single0 ?: text0; val lines = if (single0 != null) listOf(single0) else lines0; val dates = if (single0 != null) dateRe.findAll(single0).toList() else dates0
        val event = single0?.let { l0 -> val l = com.handytools.app.tools.CountedDays.find(l0)?.let { l0.replaceRange(it.range, " ") } ?: l0; timeRe.replace(timeRangeRe.replace(dateRe.replace(l, " "), " "), " ").replace(Regex("""(?i)\b(?:on|at|by|due|from|before|until)\s*(?=[,;.]|\s*$|\s{2,})"""), " ").replace(Regex("""\s+"""), " ").trim(' ', ',', ';', '-', '–', '.', ':').ifBlank { l } } ?: lines.firstOrNull { l ->
            l.length in 4..60 && l.any { it.isLetter() } && !dateRe.containsMatchIn(l) && !timeRe.containsMatchIn(l) &&
                !venueWords.any { v -> l.lowercase().contains(v.trim()) && v.trim().length > 3 }
        } ?: lines.firstOrNull().orEmpty()
        // A day named outright first; then one told by counting from another ("14 days from Nov 28"), which is never that other day.
        val counted = com.handytools.app.tools.CountedDays.find(text)
        val dayMs = dates.filter { d -> counted == null || d.range.first !in counted.range && (counted.day != null || counted.maybe.isEmpty() || '\n' in text.substring(minOf(d.range.last, counted.range.last), maxOf(d.range.first, counted.range.first).coerceAtLeast(minOf(d.range.last, counted.range.last)))) }.firstNotNullOfOrNull { parseDate(it.value) }
            ?: counted?.day?.atTime(9, 0)?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        val range = timeRangeRe.find(text)
        val single = timeRe.find(text)
        // "At noon", "9:30", "19:00": a time without am or pm is a time too.
        val plain = if (range != null || single != null) null else { val left = if (counted == null) text else text.replaceRange(counted.range, " "); if (Regex("(?i)\\b(?:noon|midday|12 o'?clock)\\b").containsMatchIn(left)) java.time.LocalTime.NOON else com.handytools.app.tools.receipts.PaperDates.timeIn(left) }
        var startMs: Long? = null
        var endMs: Long? = null
        if (dayMs != null) {
            val cal = Calendar.getInstance().apply { timeInMillis = dayMs }
            if (range != null) {
                val endAp = range.groupValues[6]
                val startAp = range.groupValues[3].ifBlank { endAp }
                startMs = at(cal, range.groupValues[1].toInt(), range.groupValues[2].toIntOrNull() ?: 0, startAp)
                endMs = at(cal, range.groupValues[4].toInt(), range.groupValues[5].toIntOrNull() ?: 0, endAp)
            } else if (single != null) {
                startMs = at(cal, single.groupValues[1].toInt(), single.groupValues[2].toIntOrNull() ?: 0, single.groupValues[3])
                endMs = startMs + 2 * 3_600_000L
            } else if (plain != null) {
                startMs = at(cal, plain.hour, plain.minute, if (plain.hour >= 12) "p" else "a"); endMs = startMs + 2 * 3_600_000L
            } else {
                startMs = dayMs; endMs = dayMs + 24 * 3_600_000L
            }
        }
        val venue = if (single0 != null) "" else (lines.firstOrNull { l -> l != event && PLACE.containsMatchIn(l) && !timeRe.containsMatchIn(l) && !NOT_PLACE.containsMatchIn(l.replace(BULLET, "")) }
            ?: lines.firstOrNull { l -> l != event && Regex("""^\d{1,5}\s+[^\d\s]\w+""").containsMatchIn(l) && !NOT_PLACE.containsMatchIn(l) && !dateRe.containsMatchIn(l) }).orEmpty()
        val whenText = when {
            startMs != null && range != null -> dayFmt.format(Date(startMs)) + " · " + range.value.trim()
            startMs != null && (single != null || plain != null) -> whenFmt.format(Date(startMs))
            dayMs != null -> dayFmt.format(Date(dayMs))
            single != null -> single.value.trim()
            else -> "—"
        }
        val fields = listOf("Event" to event.ifBlank { "—" }, "When" to whenText, "Where" to venue.ifBlank { "—" })
        return CaptureResult(CaptureKind.FLYER, text, fields, event = event, startMs = startMs, endMs = endMs, venue = venue, unsureDay = dayMs == null && counted != null)
    }

    private fun at(day: Calendar, hour12: Int, minute: Int, ap: String): Long {
        var h = hour12 % 12
        if (ap.lowercase().startsWith("p")) h += 12
        val c = day.clone() as Calendar
        c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, minute); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    /** Best-effort date parse of one matched token. Year defaults to this year (next, if that day has passed). */
    fun parseDate(raw: String): Long? {
        val s = raw.trim()
        // Numbers first, by hand: the formats below take "12/14/26" for the year 26.
        Regex("""^(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4}|\d{2})$""").find(s)?.let { n ->
            val a = n.groupValues[1].toInt(); val b = n.groupValues[2].toInt(); val y = n.groupValues[3].toInt().let { if (it < 100) it + 2000 else it }
            return runCatching { (if (a <= 12 && !(b <= 12 && com.handytools.app.tools.receipts.PaperPlace.dayFirstHere())) java.time.LocalDate.of(y, a, b) else java.time.LocalDate.of(y, b, a)).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
        }
        val fmts = listOf("yyyy-M-d", "M/d/yyyy", "d/M/yyyy", "M/d/yy", "d-M-yyyy", "M-d-yyyy", "d.M.yyyy", "d MMM yyyy", "d MMMM yyyy", "MMM d yyyy", "MMMM d yyyy", "MMM d, yyyy", "MMMM d, yyyy", "EEE d MMM yyyy", "EEEE d MMMM yyyy", "EEE, MMM d, yyyy", "EEE MMM d yyyy")
        val cleaned = s.replace(Regex("""(\d)(st|nd|rd|th)"""), "$1").replace(Regex("""(?i)\bsept\b"""), "Sep").replace(",", "")
        for (f in fmts) {
            val fmt = SimpleDateFormat(f.replace(",", ""), Locale.US).apply { isLenient = false }
            val d = runCatching { fmt.parse(cleaned) }.getOrNull()
            if (d != null) return d.time
        }
        // No year: "18 Jul" / "Jul 18"
        val m = Regex("""(?i)(?:(\d{1,2})\s+([a-z]{3,9}))|(?:([a-z]{3,9})\s+(\d{1,2}))""").find(cleaned) ?: return null
        val dayStr = m.groupValues[1].ifBlank { m.groupValues[4] }
        val monStr = m.groupValues[2].ifBlank { m.groupValues[3] }.lowercase().take(3)
        val mon = months.indexOf(monStr); val day = dayStr.toIntOrNull() ?: return null
        if (mon < 0 || day !in 1..31) return null
        val now = Calendar.getInstance()
        val c = Calendar.getInstance().apply { set(Calendar.MONTH, mon); set(Calendar.DAY_OF_MONTH, day); set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        if (c.before(now) && now.timeInMillis - c.timeInMillis > 60L * 24 * 3_600_000L) c.add(Calendar.YEAR, 1)
        return c.timeInMillis
    }

    // ---- exports ----

    fun csv(r: CaptureResult): String {
        val sb = StringBuilder("Item,Price\n")
        r.items.forEach { (n, p) -> sb.append('"').append(n.replace("\"", "\"\"")).append("\",").append(p).append('\n') }
        // A receipt with no goods read has its total; the shop's address and card number aren't things bought.
        if (r.items.isEmpty() && r.kind != CaptureKind.RECEIPT) r.text.lines().filter { it.isNotBlank() }.forEach { sb.append('"').append(it.trim().replace("\"", "\"\"")).append("\",\n") }
        if (r.total.isNotBlank() && !r.check) sb.append("Total,").append(r.total.filter { it.isDigit() || it == '.' }).append('\n')
        return sb.toString()
    }

    fun fileStem(r: CaptureResult): String {
        val base = when (r.kind) {
            CaptureKind.RECEIPT -> r.merchant
            CaptureKind.CARD -> r.name
            CaptureKind.FLYER -> r.event
            else -> r.text.lines().firstOrNull { it.isNotBlank() }.orEmpty()
        }.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(32).ifBlank { "capture" }
        return base + "-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
}

/** Bitmap in/out for Capture: decode with EXIF rotation, scale for OCR, and save as PDF / JPEG. */
object CaptureImages {
    fun load(ctx: Context, uri: Uri, maxDim: Int = 3200): Bitmap? = runCatching {
        // Robust byte-based decode (no EXIF rotation — the orientation block below handles that, incl.
        // flips), so a valid photo on a content stream that can't mark/reset never dead-ends.
        val decoded = com.handytools.app.SafeBitmap.decodeBytes(ctx, uri, maxDim) ?: return null
        val orientation = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            else -> return decoded
        }
        val out = runCatching { Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true) }.getOrDefault(decoded)
        if (out !== decoded) decoded.recycle()
        out
    }.getOrNull()

    fun saveJpeg(bmp: Bitmap, file: File, quality: Int = 90): File {
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return file
    }

    /** One A4 page with the photo fitted inside the margins. Text is left out on purpose — the
     *  "All text" section is where it lives, and Copy puts it anywhere. */
    fun toPdf(bmp: Bitmap, file: File): File {
        val w = 595; val h = 842; val margin = 24f
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
        val availW = w - 2 * margin; val availH = h - 2 * margin
        val scale = minOf(availW / bmp.width, availH / bmp.height)
        val dw = bmp.width * scale; val dh = bmp.height * scale
        val left = (w - dw) / 2f; val top = (h - dh) / 2f
        val c: Canvas = page.canvas
        c.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
        doc.finishPage(page)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return file
    }
}

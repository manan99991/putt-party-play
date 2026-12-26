package com.handytools.app.tools.power

import com.handytools.app.tools.scancsv.TableShape
import kotlin.math.min

/**
 * What a tool is looking for in your photos, and how much a photo looks like it — the iPhone's PhotoFinder.score, the same kinds and
 * numbers, so both phones suggest the same photos (26 Dec: Android had no suggestions at all; a table tool must offer tables, never
 * just any page of print). Pure, so it's unit-tested.
 */
object PhotoKinds {
    enum class Kind(val title: String) {
        RECEIPT("Receipts and warranty cards"), DOCUMENT("Documents and letters"), TABLE("Tables and spreadsheets"),
        EVENT("Posters, flyers and invitations"), CARD("Business cards"), MENU("Menus"), FACE("Photos of a face"),
        PEOPLE("Photos with people in them"), CODE("Photos with a QR code or barcode"), SCREENSHOT("Screenshots"), PHOTO("Your photos")
    }

    /** What reading one photo found. */
    data class Seen(val text: String, val faces: Int, val codes: Int, val screenshot: Boolean, val table: Double)

    const val THRESHOLD = 2.4

    private fun hits(t: String, words: List<String>) = words.count { t.contains(it) }
    private fun matches(t: String, pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).findAll(t).count()

    val foodWords = listOf("menu", "appetizer", "starters", "entree", "entrée", "mains", "dessert", "desserts", "drinks", "beverages", "salad",
        "chicken", "beef", "pork", "lamb", "fish", "shrimp", "pasta", "pizza", "soup", "rice", "noodle", "burger", "sandwich", "wine", "beer",
        "coffee", "tea", "latte", "juice", "cake", "fries", "curry", "biryani", "paneer", "naan", "dosa", "taco", "burrito", "sushi", "ramen",
        "tofu", "breakfast", "lunch", "dinner", "steak", "salmon", "tikka", "masala", "kebab", "samosa", "chai", "wings", "nachos", "special", "specials")
    val financeWords = listOf("shares", "portfolio", "market value", "total return", "position", "dividend", "balance", "available", "account",
        "transfer", "deposit", "withdraw", "stock", "equity", "buying power", "net worth", "crypto")

    fun score(s: Seen, kind: Kind): Double {
        val t = s.text.lowercase()
        val words = t.split(' ', '\n').count { it.isNotBlank() }
        val money = min(6, matches(t, "\\d+[.,]\\d{2}\\b")).toDouble()
        val shot = if (s.screenshot) 1.0 else 0.0
        return when (kind) {
            Kind.RECEIPT -> hits(t, listOf("total", "subtotal", "tax", "receipt", "invoice", "visa", "mastercard", "amex", "debit", "cash", "change due",
                "qty", "order #", "store #", "thank you for", "warranty", "guarantee", "serial", "s/n", "model no", "purchase date", "proof of purchase",
                "return policy")) * 1.2 + money * 0.6 - shot - hits(t, financeWords) * 1.5
            Kind.DOCUMENT -> (if (words > 60) 2.5 else if (words > 25) 1.5 else 0.0) +
                hits(t, listOf("dear", "sincerely", "page ", "account", "date:", "re:", "agreement", "form")) * 0.6 - shot * 1.5
            Kind.TABLE -> s.table * 4 + (if (s.table > 0) min(3, hits(t, listOf("total", "qty", "quantity", "amount", "date", "price", "item", "name", "no.", "units"))) * 0.2 else 0.0)
            Kind.EVENT -> {
                val mon = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|ene|abr|ago|dic|janv|févr|fev|avr|mai|juin|juil|août|aout|déc|märz|maerz|okt|dez|gen|mag|giu|lug|set|ott)"
                val months = if (matches(t, "\\b$mon[a-zé]*\\.?\\s+\\d{1,2}\\b|\\b\\d{1,2}\\.?\\s+(de\\s+|di\\s+)?$mon|\\b\\d{1,2}[/.]\\d{1,2}([/.]\\d{2,4})?\\b") > 0) 1.4 else 0.0
                val time = if (matches(t, "\\b\\d{1,2}(:\\d{2})?\\s?(am|pm)\\b|\\b\\d{1,2}:\\d{2}\\b") > 0) 1.0 else 0.0
                val what = min(3, hits(t, listOf("join us", "invite", "invitation", "rsvp", "party", "concert", "festival", "workshop", "webinar", "meeting",
                    "conference", "doors", "tickets", "admission", "celebrate", "wedding", "birthday", "saturday", "sunday", "friday", "venue", "invit",
                    "cumplea", "fiesta", "boda", "sábado", "domingo", "anniversaire", "fête", "samedi", "einladung", "geburtstag", "samstag", "festa",
                    "compleanno", "sabato", "aniversário", "convite")))
                months + time + what * 0.6 - shot * 0.5 - (if (money >= 4) 1.5 else 0.0) - (if (words > 200) 1.0 else 0.0)
            }
            Kind.CARD -> {
                val phone = if (matches(t, "\\+?\\d[\\d\\s().-]{7,}\\d") > 0) 1.5 else 0.0
                val email = if (matches(t, "[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}") > 0) 1.5 else 0.0
                val web = if (matches(t, "(www\\.|\\.com\\b|\\.io\\b|\\.co\\b)") > 0) 0.7 else 0.0
                phone + email + web + (if (words in 4..69) 0.8 else -1.0) - shot * 2
            }
            Kind.MENU -> {
                val food = min(8, hits(t, foodWords)).toDouble()
                if (food < 2) 0.0 else food * 0.6 + min(10, matches(t, "(?m)(\\$|€|£|¥|₹)\\s?\\d|\\d+[.,]\\d{2}\\s*$")) * 0.3 - hits(t, financeWords) * 1.5 - shot
            }
            Kind.FACE -> if (s.faces == 1) 3.0 else (if (s.faces > 1) 1.0 else 0.0) - shot * 2 - (if (words > 20) 1.0 else 0.0)
            Kind.PEOPLE -> (if (s.faces > 0) 3.0 else 0.0) - shot * 2 - (if (words > 20) 1.0 else 0.0)
            Kind.CODE -> if (s.codes > 0) 3.0 else 0.0
            Kind.SCREENSHOT -> if (s.screenshot) 3.0 else 0.0
            Kind.PHOTO -> if (s.screenshot) 0.0 else THRESHOLD
        }
    }

    /** The table score from what the reader found: where each word stands (pixels) and the grey picture's ruled lines. */
    fun tableScore(words: List<TableShape.Word>, imgW: Int, imgH: Int, grey: IntArray?, gw: Int, gh: Int): Double {
        val w = imgW.coerceAtLeast(1).toDouble(); val h = imgH.coerceAtLeast(1).toDouble()
        val pieces = TableShape.pieces(words)
        val boxes = pieces.map { TableShape.Box(it.x / w, it.y / h, it.w / w, it.h / h) }
        val lines = if (grey != null) TableShape.ruledLines(grey, gw, gh) else TableShape.Lines(0, 0)
        return TableShape.score(boxes, lines)
    }
}

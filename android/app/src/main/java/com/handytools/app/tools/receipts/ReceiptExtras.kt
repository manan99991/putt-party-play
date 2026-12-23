package com.handytools.app.tools.receipts

/** What else a receipt says, for the Excel file's columns (the iPhone's SmartReceipts): the money it's in, how it was paid, its number and a plain category. */
object ReceiptExtras {
    const val HEADER = "Date,Merchant,Total,Tax,Currency,Payment,Category,Receipt #,From"

    fun currency(t: String): String = when {
        Regex("\\bCAD\\b|CA\\$|C\\$").containsMatchIn(t) -> "CAD"; Regex("\\bAUD\\b|AU\\$|A\\$").containsMatchIn(t) -> "AUD"
        t.contains('€') || Regex("\\bEUR\\b").containsMatchIn(t) -> "EUR"; t.contains('£') || Regex("\\bGBP\\b").containsMatchIn(t) -> "GBP"
        t.contains('₹') || Regex("\\bINR\\b").containsMatchIn(t) -> "INR"; t.contains('¥') || Regex("\\bJPY\\b").containsMatchIn(t) -> "JPY"
        Regex("\\bRM\\b|\\bMYR\\b").containsMatchIn(t) -> "MYR"; t.contains('$') || Regex("\\bUSD\\b").containsMatchIn(t) -> "USD"; else -> ""
    }
    fun payment(t: String): String {
        val card = Regex("(?i)\\b(visa|master ?card|amex|american express|discover|debit|credit)\\b").find(t)?.value?.lowercase()
        val name = when { card == null -> null; card.startsWith("visa") -> "Visa"; card.startsWith("master") -> "Mastercard"; card.startsWith("am") -> "Amex"; card == "discover" -> "Discover"; card == "debit" -> "Debit card"; else -> "Credit card" }
        val last = Regex("(?:[*xX•.#]{2,}[ -]*)(\\d{4})\\b").find(t)?.groupValues?.get(1)
        return when { name != null -> name + (last?.let { " $it" } ?: ""); Regex("(?i)\\b(apple pay|google pay|paypal)\\b").containsMatchIn(t) -> Regex("(?i)\\b(apple pay|google pay|paypal)\\b").find(t)!!.value
            Regex("(?i)\\b(cash|tendered)\\b").containsMatchIn(t) -> "Cash"; else -> "" }
    }
    fun number(t: String): String = Regex("(?i)\\b(?:receipt|invoice|order|trans(?:action)?|check|ticket)\\s*(?:no\\.?|number|num|id|#)?\\s*[:#]?\\s*#?([A-Z]{0,4}-?\\d[\\w-]{1,15})\\b").findAll(t).map { it.groupValues[1] }.firstOrNull { s -> s.count { it.isDigit() } >= 3 && !Regex("\\d{4}-\\d{2}-\\d{2}").matches(s) } ?: ""

    /** A category an accountant expects, from the shop's name and what was bought. Whole words only: "inn" isn't in "dinner". */
    fun category(text: String): String {
        val t = text.lowercase()
        fun has(vararg w: String) = w.any { Regex("(^|[^\\p{L}])" + Regex.escape(it) + "($|[^\\p{L}])").containsMatchIn(t) }
        return when {
            has("shell", "chevron", "exxon", "mobil", "bp", "speedway", "marathon", "citgo", "sunoco", "valero", "fuel", "gasoline", "unleaded", "diesel", "petrol") -> "Fuel"
            has("parking", "parkwhiz", "spothero", "garage", "meter", "toll", "ipass", "e-zpass") -> "Parking & tolls"
            has("hotel", "inn", "marriott", "hilton", "hyatt", "airbnb", "motel", "resort", "lodging") -> "Lodging"
            has("airline", "airlines", "delta", "united", "southwest", "uber", "lyft", "taxi", "amtrak", "metra", "train", "boarding") -> "Travel"
            has("restaurant", "cafe", "café", "coffee", "starbucks", "dunkin", "pizza", "grill", "bar", "kitchen", "diner", "bistro", "burger", "taco", "sushi", "mcdonald", "chipotle", "subway", "panera", "tip", "gratuity", "server") -> "Meals"
            has("office depot", "officemax", "staples", "paper", "printer", "ink", "toner", "postage", "usps", "fedex", "ups store", "envelope") -> "Office & shipping"
            has("jewel", "mariano", "kroger", "safeway", "whole foods", "trader joe", "aldi", "grocery", "grocer", "market", "produce", "milk", "eggs", "bread") -> "Groceries"
            has("home depot", "lowe's", "lowes", "menards", "ace hardware", "hardware", "lumber", "tools") -> "Supplies & hardware"
            has("apple", "best buy", "verizon", "at&t", "t-mobile", "comcast", "xfinity", "software", "subscription", "internet", "phone bill") -> "Phone, internet & software"
            has("pharmacy", "walgreens", "cvs", "clinic", "medical", "dental", "optical") -> "Health"
            else -> "Other"
        }
    }
}

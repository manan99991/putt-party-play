package com.handytools.app.tools.shield

import com.handytools.app.I18n
import java.util.Locale

/**
 * Scam Check's 24 Dec upgrades (the iPhone's ScamSender.swift and ScamAnalyzer.joined/after): several screenshots read as one talk,
 * the addresses and numbers in a message looked at, and what to do when something already happened. Nothing is looked up: it says what
 * can be seen from the number or the address itself, and no more. Pure, apart from the words being translated.
 */
object ScamTalk {
    data class Sender(val value: String, val isEmail: Boolean, val note: String, val bad: Boolean)

    val freeMail = setOf("gmail.com", "googlemail.com", "outlook.com", "hotmail.com", "live.com", "msn.com", "yahoo.com", "ymail.com", "aol.com", "icloud.com", "me.com", "proton.me", "protonmail.com", "gmx.com", "gmx.net", "gmx.de",
        "web.de", "mail.com", "mail.ru", "yandex.com", "yandex.ru", "zohomail.com", "tutanota.com", "libero.it", "orange.fr", "wanadoo.fr", "uol.com.br", "qq.com", "163.com", "yahoo.co.uk", "yahoo.co.in", "yahoo.co.jp")
    private val twoPart = setOf("co.uk", "org.uk", "gov.uk", "ac.uk", "com.au", "gov.au", "com.br", "co.in", "gov.in", "co.jp", "com.mx", "co.nz", "co.za", "com.cn", "com.tr", "com.sg", "com.ar")

    /** amazon.co.uk from mail.amazon.co.uk. */
    fun owner(host: String): String {
        val l = host.lowercase().split('.').filter { it.isNotEmpty() }
        return if (l.takeLast(2).joinToString(".") in twoPart) l.takeLast(3).joinToString(".") else l.takeLast(2).joinToString(".")
    }

    private val codes = mapOf("7" to "RU", "20" to "EG", "27" to "ZA", "30" to "GR", "31" to "NL", "32" to "BE", "33" to "FR", "34" to "ES", "36" to "HU", "39" to "IT", "40" to "RO", "41" to "CH", "43" to "AT", "44" to "GB",
        "45" to "DK", "46" to "SE", "47" to "NO", "48" to "PL", "49" to "DE", "51" to "PE", "52" to "MX", "53" to "CU", "54" to "AR", "55" to "BR", "56" to "CL", "57" to "CO", "58" to "VE", "60" to "MY", "61" to "AU",
        "62" to "ID", "63" to "PH", "64" to "NZ", "65" to "SG", "66" to "TH", "81" to "JP", "82" to "KR", "84" to "VN", "86" to "CN", "90" to "TR", "91" to "IN", "92" to "PK", "94" to "LK", "95" to "MM", "98" to "IR",
        "212" to "MA", "216" to "TN", "221" to "SN", "225" to "CI", "229" to "BJ", "233" to "GH", "234" to "NG", "237" to "CM", "254" to "KE", "255" to "TZ", "256" to "UG", "351" to "PT", "353" to "IE", "355" to "AL",
        "358" to "FI", "359" to "BG", "370" to "LT", "371" to "LV", "372" to "EE", "380" to "UA", "381" to "RS", "385" to "HR", "420" to "CZ", "421" to "SK", "852" to "HK", "855" to "KH", "856" to "LA", "880" to "BD",
        "886" to "TW", "961" to "LB", "962" to "JO", "966" to "SA", "971" to "AE", "972" to "IL", "974" to "QA", "977" to "NP", "994" to "AZ", "995" to "GE", "998" to "UZ")
    /** Look like a US number, but the call goes to another country and is charged as one. */
    private val island = setOf("232", "264", "268", "284", "345", "441", "473", "649", "658", "664", "721", "758", "767", "784", "809", "829", "849", "868", "869", "876")

    private val emailRe = Regex("""[A-Z0-9._%+-]+@([A-Z0-9-]+(?:\.[A-Z0-9-]+)+)""", RegexOption.IGNORE_CASE)
    private val phoneRe = Regex("""(?<![\w@.])\+?\(?\d[\d ().\-]{5,}\d(?![\w@])""")

    /** [claims]: the message speaks for a company or an office and wants something. */
    fun senders(text: String, claims: Boolean, region: String = Locale.getDefault().country.ifEmpty { "US" }): List<Sender> {
        val out = mutableListOf<Sender>()
        val emailSpans = mutableListOf<IntRange>()
        for (m in emailRe.findAll(text)) {
            emailSpans += m.range
            val v = m.value.lowercase(); val own = owner(m.groupValues[1])
            if (out.any { it.value == v }) continue
            val first = own.split('.')[0]
            val brand = ScamAnalyzer.trustedBrands.firstOrNull { b -> first.split('-').any { it == b } || first.startsWith(b) && b.length > 4 }
            out += when {
                own in freeMail -> Sender(v, true, if (claims) I18n.t("A free address anyone can make. A company or an office writes from its own.") else I18n.t("A free address anyone can make. Be sure you know who it is."), claims)
                own in ScamAnalyzer.legitDomains -> Sender(v, true, I18n.f("%@ is their real address. A sender can still be faked, so open their app yourself.", own), false)
                brand != null && first != brand -> Sender(v, true, I18n.f("Made to look like %@, but the address belongs to %@.", brand.replaceFirstChar { it.uppercase() }, own), true)
                else -> Sender(v, true, I18n.f("The address belongs to %@. Is that the company's own site?", own), false)
            }
        }
        for (m in phoneRe.findAll(text)) {
            if (emailSpans.any { m.range.first in it }) continue
            val p = m.value.trim(); val digits = p.filter { it.isDigit() }; val plus = p.startsWith("+")
            if (digits.length !in 7..15 || out.any { !it.isEmail && it.value.filter(Char::isDigit) == digits }) continue
            // A date or an amount isn't a number to call.
            if (Regex("""^\d{1,4}[./-]\d{1,2}[./-]\d{1,4}$""").matches(p)) continue
            val us = region in setOf("US", "CA")
            val nanp = (plus && digits.startsWith("1") && digits.length == 11) || (!plus && us && (digits.length == 10 || digits.length == 11 && digits.startsWith("1")))
            val area = if (nanp) digits.takeLast(10).take(3) else ""
            fun add(n: String, bad: Boolean) { out += Sender(p, false, n, bad) }
            val country = if (plus && !nanp) listOf(3, 2, 1).firstNotNullOfOrNull { codes[digits.take(it)] } else null
            when {
                area == "900" || (region == "GB" && (digits.startsWith("09") || digits.startsWith("070") || digits.startsWith("4470") || digits.startsWith("449"))) -> add(I18n.t("Calling this number costs extra."), true)
                area in island -> add(I18n.t("Looks like a US number, but it's abroad, and calling it can cost a lot."), true)
                country != null && country != region -> add(I18n.f("A number in %@.", Locale("", country).getDisplayCountry(Locale(I18n.lang)).ifEmpty { country }) + if (claims) " " + I18n.t("Would they really write from there?") else "", claims)
                else -> add(I18n.t("Look up the number on your card or their own site before you call."), false)
            }
        }
        return out.take(8)
    }

    /** Screenshots of one talk, in order, as one text: lines at the end of one that are at the start of the next are there once. Pure. */
    fun joined(shots: List<List<String>>): String {
        fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val out = mutableListOf<String>()
        for (s in shots) {
            val new = s.filter { key(it).isNotEmpty() }
            if (new.isEmpty()) continue
            var same = 0
            for (n in minOf(out.size, new.size) downTo 1) if (out.takeLast(n).zip(new.take(n)).all { (a, b) -> key(a) == key(b) }) { same = n; break }
            // One short line ("OK") at the seam isn't an overlap.
            if (same == 1 && key(new[0]).length < 8) same = 0
            out += new.drop(same)
        }
        return out.joinToString("\n")
    }

    /** It already happened: what to do now, first things first. General steps, not legal advice. */
    enum class Already(val title: String, val steps: List<String>) {
        CARD("Gave my card", listOf("Call the number on the back of your card now. Ask them to block it and send a new one.", "Ask to dispute any charge you didn't make.", "Look at the card's charges every day for the next weeks.")),
        TRANSFER("Sent money", listOf("Call your bank or open the payment app's help now. Say it was fraud and ask them to stop or recall it. The first hours matter most.", "Write down the time, the amount and who it went to.", "Don't send more to \"get it back\". That is the next step of the scam.")),
        GIFT_CARD("Bought gift cards", listOf("Call the gift card company right away and say the card was used in a scam. Unused money can sometimes be frozen.", "Keep the card and the receipt.", "Tell the shop where you bought it.")),
        CRYPTO("Sent crypto", listOf("Tell the exchange you sent it from. Give them the address and the transaction number.", "Expect messages from people who \"recover\" crypto for a fee. They are scams too.")),
        CODE("Gave a code or password", listOf("Change that password now, in the real app or site, not through the message.", "Change it everywhere else you use the same one.", "Turn on two-step sign-in, and sign out all other devices.", "If it was your bank's code, call the bank on the number on your card.")),
        IDENTITY("Gave my ID details", listOf("Freeze your credit, or ask for a fraud alert, with the credit bureaus in your country.", "Watch for accounts or loans you didn't open.", "If it was a passport, licence or tax number, tell the office that issued it.")),
        // Android's own wording where the iPhone names its Settings.
        APP("Installed an app", listOf("Turn on Airplane Mode, then delete the app.", "In Settings › Security, remove any device admin app you didn't put there.", "From another device, change the passwords of your bank and email.", "Call your bank if they saw your screen while you were in its app.")),
        LINK("Only tapped the link", listOf("Close the page. Tapping a link alone rarely does harm on a phone that's up to date.", "If you typed anything in, choose that above too.", "Update your phone in Settings › System › Software update.")),
    }

    /** The steps for everything that happened, in a fixed order, each once, then the two that always follow. English; shown through I18n.t. */
    fun after(happened: Collection<Already>): List<String> {
        val out = mutableListOf<String>()
        for (a in Already.entries) if (a in happened) for (s in a.steps) if (s !in out) out += s
        return if (out.isEmpty()) emptyList() else out + listOf("Keep the messages and take screenshots before you block the sender.", "Report it to the police or your country's fraud office. Your bank may ask for the report.")
    }
}

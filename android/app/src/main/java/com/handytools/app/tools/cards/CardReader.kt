package com.handytools.app.tools.cards

import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date

/**
 * A business card's text → a contact (the iPhone's DataGrab.card and CardKit, ported 14 Dec): name, title, company,
 * phones, emails, website and address, two sides merged, "is this really a card?", the note saved with it, a vCard and a
 * LinkedIn search. Pure, so a JVM test holds the same real cards the iPhone's tests use.
 */
object CardReader {
    data class Card(
        val name: String = "", val title: String = "", val company: String = "",
        val phones: List<String> = emptyList(), val emails: List<String> = emptyList(), val website: String = "", val address: String = "",
    )

    private data class Cell(val row: Int, val col: Int, val text: String)

    private fun cells(text: String): List<Cell> {
        val out = ArrayList<Cell>()
        text.lines().filter { it.isNotEmpty() }.forEachIndexed { r, line ->
            val parts = when { line.contains('\t') -> line.split('\t'); line.contains('|') -> line.split('|'); else -> line.split("  ") }
            var c = 0
            for (p in parts) {
                val t = p.trim().trim { it in "+•·|*~–—-" || it.isWhitespace() }
                if (t.isEmpty()) continue
                out.add(Cell(r, c, t)); c++
            }
        }
        return out
    }

    /** Phone numbers as printed (7 to 15 digits), the way the iPhone's detector finds them. */
    fun phoneNumbers(text: String): List<String> {
        val out = ArrayList<String>()
        for (line in text.lines()) {
            for (m in Regex("""(?<![\w@./])\+?\(?\d[\d ().\-]{5,}\d(?![\w@])""").findAll(line)) {
                val v = m.value.trim()
                val d = v.count { it.isDigit() }
                if (d !in 7..15) continue
                // A street number with a ZIP, or a date, isn't a phone: phones are mostly digits and separators.
                if (Regex("""\d{1,2}[./-]\d{1,2}[./-]\d{2,4}$""").matches(v)) continue
                out.add(v)
            }
        }
        return out.distinctBy { it.filter { c -> c.isDigit() } }
    }

    private val emailRE = Regex("""[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}""", RegexOption.IGNORE_CASE)
    private val siteRE = Regex("""(?:https?://)?(?:www\.)?[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:com|net|org|io|co|ai|app|dev|uk|ca|au|de|fr|in|jp|us|biz|info|me)(?:/\S*)?""", RegexOption.IGNORE_CASE)
    private val titleWords = Regex("""\b(ceo|cto|cfo|coo|cmo|vp|svp|evp|president|chair|chairman|chairwoman|manager|director|head|lead|engineer|sales|consultant|founder|co-founder|partner|agent|realtor|designer|developer|attorney|lawyer|specialist|analyst|associate|officer|owner|principal|creative|artist|photographer|architect|accountant|broker|advisor|adviser|coach|therapist|editor|writer|producer|executive|account|dentist|doctor|physician|surgeon|nurse|pediatric|paediatric|professor|lecturer|teacher|chef|technician|administrator|assistant|representative|coordinator|supervisor|secretary|treasurer|recruiter|marketing|operations|strategist|scientist|researcher|pharmacist|veterinarian|counselor|counsellor|paralegal|notary|planner|stylist|trainer|instructor|controller|investor|curator|translator|interpreter|journalist|reporter|programmer|nutritionist|dietitian|optometrist|chiropractor|physiotherapist|psychologist|electrician|plumber|contractor|inspector|surveyor|appraiser|underwriter|banker|auditor|cashier|clerk|receptionist|ambassador|evangelist|intern|fellow|manager)\b""", RegexOption.IGNORE_CASE)
    private val street = Regex("""(?:\d{1,6}|\d{1,3}(?:st|nd|rd|th)) [A-Za-z0-9 .,'-]{2,40}\b(?:Street|St|Avenue|Ave|Road|Rd|Boulevard|Blvd|Lane|Ln|Drive|Dr|Way|Suite|Ste|Floor|Court|Ct|Place|Pl|Square|Sq|Park|Marg|Nagar|Calle|Strasse|Straße|Rue|Via)\b|\b(?:Calle|Rue|Via|Avenida|Av\.) [A-Za-z0-9 .'-]{2,40}\d""")
    private val cityLine = Regex("""^[A-Za-z .'-]+,\s*[A-Z]{2}\s+\d{5}(?:-\d{4})?$|^[A-Za-z .'-]{3,30},?\s+\d{6}$|^[A-Za-z .'-]{3,30},?\s+[A-Z]{1,2}\d[A-Z\d]?\s?\d[A-Z]{2}$|^\d{5}\s+[A-Za-z .'-]{3,30}$""")
    private val companyWord = Regex("""\b(inc|llc|llp|plc|ltd|limited|gmbh|ag|sa|corp|corporation|incorporated|co\.|company|group|studio|studios|labs|partners|agency|solutions|technologies|technology|consulting|robotics|systems|bank|university|college|school|academy|institute|hospital|clinic|dental|medical|health|healthcare|pharmacy|design|media|realty|properties|law|associates|& co|enterprises|holdings|industries|international|global|services|ventures|capital|foods|motors|builders|construction|restaurant|cafe|café|bakery|salon|spa|fitness|foundation|church|hotel|travel|insurance|logistics|electric|plumbing|auto|automotive|software|networks|analytics|digital|marketing|communications|productions|records|publishing|press|architects|engineering|energy|pharma|biotech|bio)\b""", RegexOption.IGNORE_CASE)
    private val personLike = Regex("""^(?:dr\.?\s+|mr\.?\s+|mrs\.?\s+|ms\.?\s+)?[A-Z][a-zA-Z'’.-]+(?: [A-Z][a-zA-Z'’.-]+){1,3}(?:,?\s+(?:phd|ph\.d\.|md|m\.d\.|dds|dmd|esq\.?|cpa|mba|rn|jr\.?|sr\.?|ii|iii|pe|pmp|cfa))*$""")

    /** Words on a card that are nobody's name and no company: a social handle, a label, a template's own filler ("Company Name"), a slogan (the iPhone's rule). */
    private enum class Noise { HANDLE, LABEL, FILLER, SLOGAN }
    private val talk = setOf("your", "you", "we", "our", "us", "we're", "you're", "that", "is", "are", "every", "always", "where", "when", "because", "makes", "making", "it", "it's", "just", "never", "more", "than", "since", "with")
    private fun noise(raw: String): Noise? {
        val t = raw.trim(); fun has(p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(t)
        val net = "(?:instagram|insta|ig|facebook|fb|twitter|tiktok|linkedin|snapchat|youtube|pinterest|behance|dribbble|whatsapp|wechat|telegram|skype|threads|github)"
        if ((t.contains("@") && !t.contains(" ")) || has("^@\\s*\\S+") || has("^$net\\s*[:/@|-]") || has("^$net\\s+\\S+$") || has("^$net$")) return Noise.HANDLE
        if (!t.contains(" ") && (has("^/?[a-z0-9.]*_[a-z0-9._]*$") || has("^/[a-z0-9._-]{3,}$") || Regex("^[a-z.]{4,}\\d{1,4}$").matches(t))) return Noise.HANDLE
        if (has("^(?:tel|telephone|phone|mobile|mob|cell|office|direct|fax|e-?mail|web|website|address|addr|p|t|m|f|e|w|a|scan me|scan here|follow us|find us|visit us|call us|contact|contact us|hours|open)\\s*[:.]?$")) return Noise.LABEL
        if (has("\\blorem\\b|\\bipsum\\b|\\b(?:goes|go) here\\b|^(?:insert|enter|add)\\s+(?:your|company|name|logo|text)") ||
            (has("^(?:your|the|my)?\\s*(?:company|business|brand|studio|full|first|last|sur|sample|client|job|position|tag\\s*line|slogan|motto|logo|real|website|street|city|state|address)\\s*(?:name|title|tagline|slogan|logo|position|address|line\\s*\\d?|here|text|state|zip)?(?:\\s+(?:here|surname|tagline|slogan|text))?$") &&
                has("name|title|slogan|tag\\s*line|motto|logo|here|position|address|\\btext\\b")) ||
            has("^(?:your|name)\\s+(?:name|surname|here|last\\s*name|company|business|logo|slogan|tagline)(?:\\s+(?:here|name))?$")) return Noise.FILLER
        val words = t.lowercase().split(Regex("[^\\p{L}'’]+")).filter { it.isNotEmpty() }
        if (words.size < 3) return if (has("^(?:since|est\\.?|established)\\s+\\d{4}$")) Noise.SLOGAN else null
        if (has("\\b(?:inc|llc|llp|ltd|limited|gmbh|corp|plc)\\b\\.?$")) return null
        if (words.any { it in talk } || t.endsWith("!") || t.endsWith("?") || (t.endsWith(".") && words.size >= 4)) return Noise.SLOGAN
        return if (t.startsWith("\"") || t.startsWith("“") || (t.startsWith("'") && t.endsWith("'"))) Noise.SLOGAN else null
    }

    fun card(read: String): Card {
        val text = com.handytools.app.tools.Emails.mended(read)
        val cs = cells(text)
        val emails = emailRE.findAll(text).map { it.value }.toList().distinct()
        val phones = phoneNumbers(text)
        var noEmails = text
        for (e in emails) noEmails = noEmails.replace(e, " ")
        val sites = siteRE.findAll(noEmails).map { it.value }.toList()
        val social = Regex("""(linkedin|facebook|instagram|twitter|x|tiktok|youtube)\.com""", RegexOption.IGNORE_CASE)
        val own = sites.filter { !social.containsMatchIn(it) }
        // "www." makes it a site whatever comes after the last dot.
        val website = own.firstOrNull { it.lowercase().startsWith("www.") || it.lowercase().startsWith("http") } ?: Regex("""(?i)\bwww\.[a-z0-9-]+(?:\.[a-z0-9-]+)+""").find(noEmails)?.value ?: own.firstOrNull() ?: sites.firstOrNull() ?: ""
        val used = (emails + phones + listOf(website)).filter { it.isNotEmpty() }.toSet()
        fun isContact(t: String) = used.any { t.contains(it) } || Regex("""^\+?[\d\s().-]{7,}$""").matches(t) || t.lowercase().startsWith("www.") || t.contains("@")
        // The address: the street cell, plus the city line under it in the same column.
        val addressCells = HashSet<Int>()
        var address = ""
        val si = cs.indexOfFirst { street.containsMatchIn(it.text) }
        if (si >= 0) {
            var addr = cs[si].text; addressCells.add(si)
            val ci = cs.indexOfFirst { it.row == cs[si].row + 1 && it.col == cs[si].col }
            if (ci >= 0 && (Regex("""\d{5}|,\s*[A-Z]{2}\b""").containsMatchIn(cs[ci].text) || cityLine.containsMatchIn(cs[ci].text))) { addr += " " + cs[ci].text; addressCells.add(ci) }
            address = addr
        } else {
            val ci = cs.indexOfFirst { cityLine.containsMatchIn(it.text) }
            if (ci >= 0) { address = cs[ci].text; addressCells.add(ci) }
        }
        // A slogan-shaped line is still the company when it spells the company's own web or email address.
        fun bare(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val ownNames = (emails.map { it.substringAfterLast('@') } + website.lowercase().replace(Regex("^(?:https?://)?(?:www\\.)?"), "")).map { bare(it.substringBefore('.')) }.filter { it.length >= 4 }
        fun noisy(t: String) = when (noise(t)) { null -> false; Noise.SLOGAN -> bare(t) !in ownNames; else -> true }
        val candidates = cs.indices.filter { it !in addressCells && !isContact(cs[it].text) && cs[it].text.count { c -> c.isLetter() } >= 2 && !noisy(cs[it].text) }
        fun cell(i: Int) = cs[i].text
        fun person(t: String) = personLike.containsMatchIn(t)
        // The company usually matches the email address: sarah@brightpath.co → "BrightPath".
        val generic = setOf("gmail", "yahoo", "outlook", "hotmail", "icloud", "aol", "proton", "protonmail", "live", "msn", "me", "mac", "gmx", "mail")
        var domainCompany: List<Int> = emptyList()
        val domain = emails.firstOrNull()?.substringAfter('@')?.substringBefore('.')?.lowercase()?.replace("-", "")
        if (domain != null && domain !in generic && domain.length >= 3) {
            fun squash(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
            search@ for (start in candidates.indices) {
                var joined = ""
                for (len in 1..3) {
                    if (start + len > candidates.size) break
                    val idx = candidates[start + len - 1]
                    if (len > 1 && cs[idx].row != cs[candidates[start + len - 2]].row + 1) break
                    joined += squash(cell(idx))
                    val looksLikeAPerson = person(cell(idx)) && !companyWord.containsMatchIn(cell(idx))
                    // …unless someone else is named on the card: "Brightwave Solar" over "Maria Lopez" at brightwave.com.
                    val someoneElse = candidates.any { it != idx && person(cell(it)) && !titleWords.containsMatchIn(cell(it)) && !companyWord.containsMatchIn(cell(it)) }
                    if (looksLikeAPerson && len == 1 && !((joined == domain || (domain.length >= 5 && joined.startsWith(domain))) && someoneElse)) continue
                    if (joined == domain || (len == 1 && domain.length >= 5 && joined.startsWith(domain))) {
                        domainCompany = candidates.subList(start, start + len); break@search
                    }
                }
            }
        }
        val ti = candidates.firstOrNull { (it !in domainCompany && titleWords.containsMatchIn(cell(it)) && cell(it).split(' ').size <= 6) ||
            (it !in domainCompany && Regex("""^(?:senior|sr\.?|junior|jr\.?|chief|head of|vice)\b""", RegexOption.IGNORE_CASE).containsMatchIn(cell(it))) }
        val title = ti?.let { cell(it) } ?: ""
        var ci: Int? = domainCompany.firstOrNull() ?: candidates.firstOrNull { it != ti && companyWord.containsMatchIn(cell(it)) }
        if (ci == null) ci = candidates.firstOrNull { it != ti && cell(it) == cell(it).uppercase() && cell(it).length > 3 && !personLike.containsMatchIn(cell(it)) }
        val companyParts = HashSet<Int>()
        var company = ""
        if (domainCompany.size > 1) { company = domainCompany.joinToString(" ") { cell(it) }; companyParts.addAll(domainCompany) }
        else if (ci != null) {
            var name = cell(ci); companyParts.add(ci)
            val k = ci
            val below = candidates.firstOrNull { cs[it].row == cs[k].row + 1 && cs[it].col == cs[k].col && it != ti }
            if (below != null && cell(below).split(' ').size <= 3 && cell(below).none { it.isDigit() } &&
                !(person(cell(below)) && !companyWord.containsMatchIn(cell(below)) && cell(below) != cell(below).uppercase()) &&
                !titleWords.containsMatchIn(cell(below))) { name += " " + cell(below); companyParts.add(below) }
            company = name
        }
        val rest = candidates.filter { it != ti && it !in companyParts }
        // The person: the line that agrees with their email address (sarah.oconnor@…) before any other name-shaped line.
        val mailbox = emails.firstOrNull()?.substringBefore('@')?.lowercase().orEmpty(); val letters = mailbox.filter { it.isLetter() }
        fun agrees(i: Int) = letters.length >= 3 && cell(i).lowercase().split(' ').map { w -> w.filter { it.isLetter() } }.any { it.length >= 3 && it in letters }
        val people = rest.filter { person(cell(it)) }; val plainName = Regex("^\\p{L}[\\p{L}'’.-]*(?: \\p{L}[\\p{L}'’.-]*){1,3}$"); val ordinary = Regex("(?i)\\b(?:the|of|and|to|in|for|a|an|on|at|by)\\b")
        var name = (people.firstOrNull(::agrees) ?: people.firstOrNull() ?: rest.firstOrNull { plainName.containsMatchIn(cell(it)) && !ordinary.containsMatchIn(cell(it)) }
            ?: rest.firstOrNull { cell(it).split(' ').size <= 5 && agrees(it) })?.let { cell(it) }.orEmpty()
        if (name.isEmpty()) {
            // No readable name printed: first.last@ spells it, unless it's a shared mailbox.
            val parts = mailbox.split('.', '_').filter { it.isNotEmpty() }
            val shared = setOf("info", "hello", "contact", "sales", "support", "office", "admin", "team", "mail", "hi", "help", "billing", "service", "your", "name", "first", "last")
            if (parts.size == 2 && parts.all { p -> p.length >= 2 && p.all { it.isLetter() } && p !in shared }) name = parts.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        }
        return Card(name, title, company, phones, emails, website, address)
    }

    /** Does the text read like a business card? A way to reach someone, few lines, not prose (a chat screenshot isn't). */
    fun looksLikeCard(text: String): Boolean {
        val c = card(text)
        val lines = text.lines().filter { it.isNotBlank() }
        val sentences = lines.count { it.trim().split(' ').size >= 7 }
        return (c.phones.isNotEmpty() || c.emails.isNotEmpty()) && lines.size <= 18 && sentences <= 2
    }

    /** Several cards laid out in one photo: which lines are whose. Each side must be a card of its own, with its own person and its own phone or email. */
    fun apart(spots: List<com.handytools.app.tools.receipts.ReceiptRows.Spot>): List<List<com.handytools.app.tools.receipts.ReceiptRows.Spot>> {
        fun own(l: List<com.handytools.app.tools.receipts.ReceiptRows.Spot>): Card? = card(l.sortedBy { it.top }.joinToString("\n") { it.text }).takeIf { c -> l.size >= 3 && (c.emails.isNotEmpty() || c.phones.isNotEmpty()) && personLike.containsMatchIn(c.name) }
        return com.handytools.app.tools.receipts.ReceiptRows.split(spots, 6) { a, b, _ ->
            val x = own(a); val y = own(b)
            x != null && y != null && x.name != y.name && x.emails.none { it in y.emails } && x.phones.none { p -> y.phones.any { digits(it) == digits(p) } }
        }
    }

    fun digits(s: String) = s.filter { it.isDigit() }

    /** Front and back of one card: what the front lacks from the back, plus any extra numbers and emails. */
    fun merge(a: Card, b: Card): Card = a.copy(
        name = a.name.ifEmpty { b.name }, title = a.title.ifEmpty { b.title }, company = a.company.ifEmpty { b.company },
        website = a.website.ifEmpty { b.website }, address = a.address.ifEmpty { b.address },
        phones = a.phones + b.phones.filter { p -> a.phones.none { digits(it) == digits(p) } },
        emails = a.emails + b.emails.filter { e -> a.emails.none { it.equals(e, true) } })

    /** "Met at HIMSS, Chicago · 18 Nov 2026", saved with the contact. */
    fun metNote(place: String, on: Date = Date()): String {
        val whenS = DateFormat.getDateInstance(DateFormat.MEDIUM).format(on)
        val p = place.trim()
        return if (p.isEmpty()) com.handytools.app.I18n.f("Met %@ (card scanned with Tenzy)", whenS) else com.handytools.app.I18n.f("Met at %@ · %@", p, whenS)
    }

    fun linkedIn(c: Card): String? {
        val q = listOf(c.name, c.company).filter { it.isNotEmpty() }.joinToString(" ")
        if (q.isEmpty()) return null
        return "https://www.linkedin.com/search/results/people/?keywords=" + URLEncoder.encode(q, "UTF-8")
    }

    fun vcard(c: Card, note: String = ""): String = com.handytools.app.tools.VCard.of(c.name, c.company, c.title, c.phones, c.emails,
        if (c.website.isEmpty() || c.website.startsWith("http")) c.website else "https://" + c.website, c.address, note, ";TYPE=WORK,VOICE", ";TYPE=WORK", "\r\n")

    /** Given and family name for a new contact ("JANE R. DOE" → "JANE", "R. DOE"). */
    fun nameParts(name: String): Pair<String, String> {
        val p = name.split(' ').filter { it.isNotEmpty() }
        return (p.firstOrNull() ?: "") to p.drop(1).joinToString(" ")
    }
}

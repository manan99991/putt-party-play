package com.handytools.app.tools.shield

/**
 * Explains *why* a message smells like a scam. Pure rules (urgency, payment rails, credential
 * asks, impersonation, link tricks, look-alike sender addresses) that run on the phone with no
 * network — each producing a human-readable finding, so the verdict is teachable, not a black box.
 *
 * Faithful Kotlin port of the iOS ScamAnalyzer, extended on Android to also judge bare links,
 * phone numbers and email sender addresses pasted on their own. Nothing is ever uploaded.
 */
object ScamAnalyzer {

    data class Finding(val title: String, val detail: String, val weight: Int) // 1 mild … 4 severe

    enum class Verdict(val label: String) {
        LIKELY_SCAM("Likely a scam"),
        SUSPICIOUS("Suspicious"),
        LOW_RISK("Looks low-risk"),
    }

    data class LinkCheck(val url: String, val host: String, val issues: List<String>, /** The same in English, for the rules that read them. */ val english: List<String> = issues)
    data class Report(val score: Int, val verdict: Verdict, val findings: List<Finding>, val links: List<LinkCheck>, val senders: List<ScamTalk.Sender> = emptyList())

    private fun hit(lower: String, patterns: List<String>): List<String> =
        patterns.filter { Regex(it).containsMatchIn(lower) }

    fun analyze(raw: String): Report {
        val text = raw.trim()
        val lower = text.lowercase()
        val f = ArrayList<Finding>()

        // 1. urgency / threats
        val urgency = hit(lower, listOf(
            """\bimmediately\b""", """\b(within|in) (24|48|\d{1,3}|one|two|three|a few) (hours?|minutes?|mins?)\b""", """\bby (today|tonight|end of day|\d{1,2}/\d{1,2})\b""", """\b(to )?avoid (a |additional |late |further )?(fees?|penalt|charges?|suspension|shut ?off|disconnection|return|losing)""", """\bimmediate action\b""", """\bmust (call|act|respond|reply|contact)\b""", """\bdelays? (may|will|could) result\b""", """\bact now\b""", """\burgent""",
            """\bfinal (notice|warning)\b""", """\bsuspend(ed)?\b""",
            """\bwill be (closed|locked|terminated|deactivated)\b""", """\blast chance\b""",
            """\bexpires? (today|soon|in)\b""", """\blegal action\b""", """\barrest""", """\bwarrant\b""",
        ))
        if (urgency.isNotEmpty()) f.add(Finding(
            "Pressure to act fast",
            "Scams manufacture urgency so you don't stop to check. Real companies give you time and a way to verify.",
            if (urgency.size > 1) 3 else 2,
        ))

        // 1b. legal / authority threats — only when paired with pressure or a demand to act.
        val threat = hit(lower, listOf(
            """\barrest""", """\bwarrant\b""", """\blegal (action|consequences|proceedings)\b""", """\blawsuit\b""", """\bpolice\b""",
            """\bprosecut""", """\bcourt (date|case|summons|hearing)\b""",
            """\b(ssn|social security)\b(\s+\w+){0,5}\s+suspend""",
            """\bsuspend(\s+\w+){0,5}\s+(ssn|social security)\b""", """\bdeport""",
            """\bface (arrest|charges|prosecution|a fine)\b""",
        ))
        val callToAction = hit(lower, listOf(
            """\bcall (now|immediately|us|this number|back|the)\b""", """\bpress \d\b""", """\bpay\b""",
            """\bclick\b""", """\btap\b""", """\bverify\b""", """\bconfirm\b""", """\brespond\b""",
            """\breply\b""", """\bdo not ignore\b""", """\bact now\b""", """\bclaim\b""",
        ))
        if (threat.isNotEmpty() && (urgency.isNotEmpty() || callToAction.isNotEmpty())) f.add(Finding(
            "Threatens you with legal trouble",
            "Real agencies send letters and never threaten arrest by text or demand you act on the spot. This is pure pressure.",
            3,
        ))

        // 2. payment rails — only alarming when a payment is actually being demanded.
        val demand = hit(lower, listOf(
            """\b(pay|send|transfer|deposit|wire|load|reload|settle|owe|owed|buy|purchase|pick up|get me)\b""", """\bpayment\b""",
            """\b(processing |small |admin(istration)?|release |activation )?fee\b""",
            """\bbalance (due|outstanding)\b""",
        ))
        val hasDemand = demand.isNotEmpty()
        val railHard = hit(lower, listOf(
            """gift ?cards?""", """\bitunes\b""", """\bgoogle play card""", """\bsteam card""",
            """\bwire transfer\b""", """\bwestern union\b""", """\bmoneygram\b""", """\bprepaid (debit |visa |mastercard )?cards?\b""", """\bbitcoin (atm|machine)\b""",
        ))
        val railSoft = hit(lower, listOf(
            """\bzelle\b""", """\bcash ?app\b""", """\bvenmo\b""", """\bprepaid\b""", """\bbitcoin\b""",
            """\bcrypto""", """\busdt\b""", """\bwallet address\b""",
        ))
        val railHit = railHard.isNotEmpty() || (railSoft.isNotEmpty() && hasDemand)
        if (railHit) {
            val w = if ((railHard.isNotEmpty() && (hasDemand || urgency.isNotEmpty())) || (railSoft.isNotEmpty() && hasDemand)) 4 else 2
            f.add(Finding(
                "Asks for an untraceable payment",
                "Gift cards, crypto, wire transfers and payment apps can't be reversed. No government agency, utility or tech company takes payment that way.",
                w,
            ))
        }

        // 3. credentials / codes / personal data — the scam is SOLICITING these, not mentioning them.
        // "Never share this code" is the bank protecting you, not asking — take those warnings out before looking.
        val lowerNoWarnings = lower.replace(Regex("""\b(never|don'?t|do not|not to|won'?t|will never)\s+(ever\s+)?(share|send|give|tell|forward|read)\b[^.\n]*"""), " ")
        val codeSolicit = hit(lowerNoWarnings, listOf(
            """\b(send|share|read|tell|give|provide|confirm|enter|type|forward|repeat)\b(\s+\w+){0,4}\s+code\b""",
            """\b(sent|texted|emailed) (you )?(a|the|your) code\b""",
            """\bcode (we|i|they) (sent|texted|emailed)\b""",
            """\bcode\b(\s+\w+){0,3}\s+(back|to me|to us)\b""",
            """\bwhat('?s| is| was)?( the)? code\b""",
            """\bcode you (just )?(got|received)\b""",
        ))
        val credAsk = hit(lower, listOf(
            """\b(enter|confirm|verify|update|provide|re-?enter|submit|validate) your (password|pin|ssn|social security|card number|cvv|cvc|billing|payment|bank|account|identity|details|information|credentials)\b""",
            """\bverify your (account|identity)\b""",
            """\bconfirm your (account|identity)\b""",
            """\byour (password|account) (has|is|will)\b(\s+\w+){0,4}\s+(expired?|suspend(ed)?|lock(ed)?|disabled?|compromis(ed)?)""",
            """\bupdate your (billing|payment) (details|information|method)\b""",
            """\b(confirm|verify|provide|enter|update|send)\b[^.\n]{0,40}\b(medicare|social security|ssn|bank account|routing|card) (number|#)\b""",
            """\b(confirm|verify|provide|enter|send)\b[^.\n]{0,40}\b(date of birth|dob|mother'?s maiden name)\b""",
        ))
        val creds = codeSolicit + credAsk
        if (codeSolicit.isNotEmpty()) f.add(Finding(
            "Wants a code, password or personal details",
            "Nobody legitimate asks you to read back a one-time code or type your password into a link they sent. Codes are the keys to your accounts.",
            4,
        )) else if (credAsk.isNotEmpty()) f.add(Finding(
            "Pushes you to \"verify\" your account",
            "Being told to confirm or verify your account through a message is how fake login pages get filled in. Open the app or type the site address yourself instead.",
            3,
        ))

        // Employment / "task" scam signals — computed up front so the impersonation check can use them
        // (an "Amazon hiring team" job offer IS impersonation). Require a real hiring phrase, not a lone
        // word like "positions"/"openings" that turns up in ordinary text (an itinerary, a newsletter).
        val jobContext = hit(lower, listOf(
            """\b(now hiring|we('?| a)re hiring|hiring (now|immediately|today|team)|hiring team|job offer|job opening|positions? (available|open|currently available)|vacanc(y|ies) (available|open)|recruit(ing|ment)|work[\s-]?from[\s-]?home|working remotely|remote (job|position|opportunity|work)|no experience (needed|required|necessary)|training (is )?provided|daily pay|weekly pay|be your own boss|side (gig|hustle)|earn (money )?from home)\b""",
        ))
        val hasBigPay = Regex("""\${'$'}\s?\d{3,}""").containsMatchIn(lower) ||
            Regex("""\${'$'}\s?\d{1,3},\d{3}""").containsMatchIn(lower)
        val payPeriod = hit(lower, listOf(
            """\b(daily|/\s?day|per day|a day|weekly|per week|a week|hourly|per hour|an hour|monthly|per month|a month)\b""",
        )).isNotEmpty()
        val applyByText = Regex(
            """\b(text|txt|sms|message|whats\s?app|telegram|dm|reply|respond)\b[^.\n]{0,40}\bto\s+\+?\d[\d\s().\-]{5,}"""
        ).containsMatchIn(lower)
        // A full phone number (10+ digits) to "apply" — not a 5–6 digit marketing short code.
        val applyByPhone = Regex(
            """\b(text|txt|sms|message|whats\s?app|telegram|dm)\b[^.\n]{0,40}\bto\s+\+?(\d[\s().\-]*){10,}"""
        ).containsMatchIn(lower)
        // Contact on a chat app or a personal number instead of an interview ("message us on WhatsApp +1 …").
        val chatAppContact = Regex("""\b(whats\s?app|telegram|signal|we\s?chat|line app|kik)\b[^\n]{0,40}(\+?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4}|@\w+|t\.me/)""").containsMatchIn(lower)
        // Task scams: paid to "rate hotels", "like videos", "review products".
        val taskScam = hit(lower, listOf(
            """\b(rat(e|ing)|review(ing)?|lik(e|ing)|boost(ing)?|optimi[sz](e|ing)) (hotels?|products?|apps?|videos?|movies?|orders?|data)\b[^\n]{0,60}\b(earn|income|commission|pay|paid|\${'$'})""",
            """\b(earn|income|commission|paid)\b[^\n]{0,60}\b(rat(e|ing)|review(ing)?|lik(e|ing)) (hotels?|products?|apps?|videos?)\b""",
            """\b(remote|online|part[\s-]?time) task (role|job|position)\b""",
        )).isNotEmpty()
        val jobScam = (jobContext.isNotEmpty() || taskScam || (hasBigPay && payPeriod && lower.contains("remote"))) && ((hasBigPay && payPeriod) || applyByText || chatAppContact || taskScam)
        val jobScamStrong = jobScam && (((hasBigPay && payPeriod) && (applyByText || chatAppContact)) || taskScam)

        // 4. impersonation of institutions — fires on urgency/creds/payment OR a job scam that names a brand.
        val brands = hit(lower, listOf(
            """\b(irs|hmrc|ato|cra|social security administration|medicare|dmv|usps|ups|fedex|dhl|royal mail|amazon|apple|apple pay|apple id|icloud|google pay|microsoft|paypal|venmo|zelle|cash app|netflix|bank|chase|wells fargo|bank of america|citi|capital one|barclays|hsbc|coinbase|geek squad|best buy|norton|mcafee|walmart|costco|verizon|at&t|t-mobile|comcast|xfinity)\b""",
        ))
        val genericGreeting = hit(lower, listOf(
            """^(dear (customer|user|member|account holder|sir|madam)|hello (customer|user|friend))""",
            """\bdear (customer|user|member|account holder)\b""",
        ))
        if (brands.isNotEmpty() && (urgency.isNotEmpty() || creds.isNotEmpty() || railHit || jobScam)) f.add(Finding(
            "Claims to be a well-known organization",
            "Impersonating a bank, delivery firm, tax office, retailer or tech company is the standard opener. A real employer or company reaches you through official channels — go to their own website or app, never a number or keyword in the message.",
            if (jobScam) 3 else 2,
        ))
        // 4b. Fake charge, "call this number" — the callback scam (the iPhone's, 10 Dec: Manan's fake Apple Pay text).
        val phoneNumber = Regex("""(\+?1[\s.\-]?)?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4}""").containsMatchIn(lower)
        val fakeCharge = hit(lower, listOf(
            """\b(unrecognized|unauthori[sz]ed|unusual|suspicious) (transaction|payment|charge|purchase|activity|order|sign[\s-]?in|login)\b""",
            """\b(transaction|payment|charge|purchase|order|invoice|subscription|renewal) (summary|details|confirmation|amount|of)\b""",
            """\b(payment|order|invoice|charge) (has been|was) (made|placed|processed|approved|charged)\b""",
            """\bif you did ?n[o']t (make|authori[sz]e|place|recogni[sz]e|approve)\b""",
            """\b(reference|order|invoice|transaction) (id|no|number|#)\b""", """\bauto[\s-]?renew""",
        ))
        val callUs = hit(lower, listOf(
            """\b(call|ring|phone|contact|dial|reach)\b[^.\n]{0,60}(\+?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4})""",
            """\b(report|cancel|dispute|stop|refund)\b[^\n]{0,60}(immediately|now|today)?[^\n]{0,10}:?\s*\+?1?\s?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4}""",
            """\b(support|security|fraud|billing|helpline|help desk|customer care) (team|department|line|desk)\b""",
        ))
        val callbackScam = fakeCharge.isNotEmpty() && phoneNumber && callUs.isNotEmpty()
        if (callbackScam) f.add(Finding(
            "A charge you didn't make, and a number to call",
            com.handytools.app.I18n.t("This is a callback scam. A real Apple, Google, bank or shop alert never asks you to phone a number in the message — the charge shows in your own app. The person who answers wants your card, a code or remote access to \"refund\" you."),
            4,
        ))
        val lossThreat = hit(lower, listOf(
            """\bpermanent(ly)? (loss|lose|closed|locked|suspended)""", """\b(restricted|limited|suspended|frozen|locked) (account|access)\b""",
            """\baccount (will be |may be )?(restricted|limited|suspended|frozen|locked|closed)\b""", """\bprotect your (funds|money|account)\b""",
            """\b(lose|loss of) (your )?(funds|money|access|coverage|benefits)\b""",
            """\b(will be|to be|being) (disconnected|shut ?off|cut off|permanently deleted|deleted)\b""", """\bpermanently (deleted|disabled|removed)\b""",
        ))
        if (lossThreat.isNotEmpty()) f.add(Finding(
            "Threatens you'll lose money or your account",
            "Fear of losing your money is used to rush you into calling or paying. A real company fixes a problem without a countdown.",
            if (callbackScam) 3 else 2,
        ))
        val shame = hit(lower, listOf("""\b(porn|pornhub|onlyfans|xxx|adult (site|content|website)|dating site|escort|casino|betting|gambl)"""))
        if (shame.isNotEmpty() && (callbackScam || fakeCharge.isNotEmpty())) f.add(Finding(
            "Uses embarrassment so you act alone",
            "Naming an adult or gambling site makes you rush to cancel it without telling anyone — exactly what the scammer wants.",
            3,
        ))
        if (callbackScam && brands.isNotEmpty() && f.none { it.title == "Claims to be a well-known organization" }) f.add(Finding(
            "Claims to be a well-known organization",
            "Impersonating a bank, delivery firm, tax office, retailer or tech company is the standard opener. A real employer or company reaches you through official channels — go to their own website or app, never a number or keyword in the message.",
            3,
        ))
        val typos = hit(lower, listOf("""\b(tunds|acount|accout|verfy|verifiy|recieve|recieved|securty|immediatly|immidiately|transcation|paymnet|refundd)\b"""))
        if (typos.isNotEmpty() && (callbackScam || brands.isNotEmpty())) f.add(Finding(
            "Spelling mistakes in an \"official\" alert",
            "Real company alerts are checked before they go out. Typos are a common sign the message was thrown together.",
            1,
        ))
        if (genericGreeting.isNotEmpty()) f.add(Finding(
            "Generic greeting",
            "\"Dear customer\" means they don't know your name — a mass-sent message.",
            1,
        ))

        // 5. too good to be true / advance fee / romance / job
        val lottery = hit(lower, listOf(
            """\byou('ve| have) (won|been selected|been chosen)\b""", """\bcongratulations\b""",
            """\blottery\b""", """\bprize\b""", """\binheritance\b""", """\bclaim your\b""",
            """\bfree (iphone|gift|money|reward)\b""", """\bguaranteed (returns?|profits?|income|payouts?)\b""", """\byou('ve| have)? overpaid\b""", """\bunclaimed (funds|money|refund|package)\b""",
            """\bdouble your\b""", """\bearn \${'$'}?\d{3,}.{0,20}(day|week|hour)\b""",
            """\bwork from home\b.{0,40}\${'$'}""", """\bprocessing fee\b""", """\bsmall fee\b""",
            """\bunlock (the )?funds\b""",
        ))
        if (lottery.isNotEmpty()) f.add(Finding(
            "Too good to be true",
            "Prizes you didn't enter, guaranteed returns, and fees to release money are the oldest tricks in the book.",
            3,
        ))

        // 5b. employment / "task" scams — the finding, from the signals computed above. A blatant job
        // scam stacks (job offer + impersonation + apply-by-phone) so it reads "Likely a scam", not "low-risk".
        if (jobScam) {
            f.add(Finding(
                "Job offer that's too good to be true",
                "Hundreds a day with no experience, and \"text a word to this number to apply\", is the signature of a job or task scam. Real employers interview you and never promise that kind of pay up front or hire over a text keyword.",
                if (jobScamStrong) 4 else 3,
            ))
            if (applyByPhone) {
                f.add(Finding(
                    "Says to apply by texting a keyword to a number",
                    "Real employers interview you — they don't hire by having you text a word to a phone number. That number only starts the scam conversation.",
                    3,
                ))
            }
        }

        // 5a. Investment hype.
        val hype = hit(lower, listOf(
            """\bguaranteed (returns?|profits?|income|payouts?)\b""", """\bturn \${'$'}\s?\d[\d,]* into \${'$'}\s?\d[\d,]*""",
            """\babout to (explode|skyrocket|moon)\b""", """\b(insiders?|whales?) (say|know|are buying)\b""",
            """\b(vip|signal|pump) (group|channel|club)\b""", """\b\d{2,4}% (returns?|profit|gains?) (a|per|every) (day|week|month)\b""",
        ))
        if (hype.isNotEmpty() && (hype.size > 1 || railSoft.isNotEmpty() || lower.contains("t.me") || lower.contains("telegram") || lower.contains("whatsapp"))) f.add(Finding(
            "Promises big, fast profits",
            com.handytools.app.I18n.t("Guaranteed returns and \"turn \$500 into \$5,000\" are how investment and crypto scams hook you. Real investments never promise a profit."),
            3,
        ))

        // 5c. "Hi Mum, it's me, new number" — a family member on an unknown number who needs money now.
        val newNumber = hit(lower, listOf("""\b(lost|broke|dropped|smashed) my phone\b""", """\b(this is|it'?s) my new (number|phone)\b""", """\bnew number\b""", """\bphone (is )?(broken|dead|lost)\b""")).isNotEmpty()
        val familyCall = hit(lower, listOf("""\b(hi|hey|hello)?\s*(mom|mum|mommy|dad|daddy|grandma|grandpa|granny|nana|papa|auntie|uncle)\b""", """\bit'?s (your|me,? your) (son|daughter|grandson|granddaughter|nephew|niece|kid|child)\b""")).isNotEmpty()
        val needsMoney = hasDemand || hit(lower, listOf("""\${'$'}\s?\d""", """\b(money|cash|bail|hospital bill|rent|a bill)\b""")).isNotEmpty()
        if ((newNumber || familyCall) && needsMoney && (newNumber || railHit || urgency.isNotEmpty() || lower.contains("accident") || lower.contains("jail") || lower.contains("hospital"))) f.add(Finding(
            "\"It's me, I need money\" from a number you don't know",
            "Scammers pose as a child or grandchild with a new phone or an emergency. Call the person on the number you already have before sending anything.",
            4,
        )) else if (newNumber && familyCall) f.add(Finding(
            "\"It's me, new number\" — check before you reply",
            "\"Hi Mom, I lost my phone\" is how family-emergency scams begin; the money request comes next. Call or text the number you already have for them first.",
            3,
        ))

        // 5d. Pay, sign in or "fix" something through a link that isn't the company's own site.
        val linkAsk = hit(lower, listOf("""\b(pay|settle|verify|confirm|update|claim|reactivate|restore|unlock|cancel|refund|redeliver|reschedule|release|appeal|activate|secure|protect|submit|process)\b""")).isNotEmpty()
        val strangeLinks = linkChecks(text).filter { l ->
            val labels = l.host.split(".")
            labels.takeLast(2).joinToString(".") !in legitDomains && labels.takeLast(3).joinToString(".") !in legitDomains
        }
        var outsideLinks = lower
        for (l in strangeLinks) outsideLinks = outsideLinks.replace(l.host, " ")
        outsideLinks = outsideLinks.replace("-", "")
        val dressed = Regex("""(pay|verify|secure|account|login|billing|update|service|center|support|restore|claim|refund|track|reship|customs|relief)""")
        val skipParts = setOf("com", "net", "org", "www", "pay", "app", "secure", "login", "account", "update", "info", "online", "service", "services", "support", "center", "help")
        val namedBrand = strangeLinks.any { l ->
            (l.host.contains("-") || dressed.containsMatchIn(l.host)) &&
                l.host.split('.', '-').any { part -> part.length >= 3 && outsideLinks.contains(part) && part !in skipParts }
        }
        if (linkAsk && strangeLinks.isNotEmpty()) f.add(Finding(
            "Wants you to pay or sign in through their link",
            "Real companies send you to their own app or the site you already know. A link to pay a toll or fee, \"update\" details or unlock an account is where cards and passwords get stolen. Open the company's app yourself instead.",
            if (namedBrand || urgency.isNotEmpty()) 4 else 3,
        ))
        if (hit(lower, listOf("""\breply (y|yes|1)\b[^\n]{0,60}\b(reopen|re-?open|open (the|this) (sms|message|text) again|activate the link)""", """\b(exit|close) the (sms|message|text)[^\n]{0,40}(open|activate)""")).isNotEmpty()) f.add(Finding(
            "Says to reply so a link will work",
            "Your phone switches links off in texts from unknown senders. \"Reply Y and reopen\" is the scammer getting around that protection — and confirms your number is active.",
            4,
        ))

        // 6. secrecy / isolation
        val secrecy = hit(lower, listOf(
            """\b(do not|don'?t|please don'?t) (tell|share this with) (anyone|anybody|your family|your (wife|husband|kids|son|daughter)|the bank|mom|mum|dad|grandpa|grandma|anyone at the bank)\b""",
            """\bkeep (this|it) (confidential|secret|between us)\b""",
            """\bdo not (hang up|disconnect)\b""", """\bstay on the (line|phone)\b""",
        ))
        if (secrecy.isNotEmpty()) f.add(Finding(
            "Tells you to keep it secret",
            "Isolation keeps you from the one friend or family member who'd say \"that's a scam\".",
            4,
        ))

        // 7. wrong-number / relationship openers
        val openers = hit(lower, listOf(
            """^(hi|hello|hey)[,!.]? (is this|are you) [a-z]+\??${'$'}""",
            """\bwrong number\b""", """\bsorry,? who is this\b""", """\blong time no see\b""",
        ))
        if (openers.isNotEmpty() && text.length < 160) f.add(Finding(
            "Wrong-number opener",
            "\"Is this Sarah?\" from an unknown number is how long-con investment and romance scams start a conversation.",
            2,
        ))

        // 8. unsolicited attachments / remote access
        val remote = hit(lower, listOf(
            """\b(anydesk|teamviewer|remote (access|desktop)|screen ?share|install (this|the) app)\b""",
            """\brefund\b.{0,60}\b(form|install|download)\b""",
        ))
        if (remote.isNotEmpty()) f.add(Finding(
            "Wants remote access or an install",
            "Remote-access tools hand over your whole phone or computer. Refund and tech-support scams depend on this step.",
            4,
        ))

        // 9. links
        val links = linkChecks(text)
        val linkIssues = links.flatMap { it.issues }
        if (linkIssues.isNotEmpty()) f.add(Finding(
            "Link looks wrong",
            linkIssues.take(3).joinToString(" "),
            3,
        )) else if (links.isNotEmpty() && (creds.isNotEmpty() || urgency.isNotEmpty())) f.add(Finding(
            "Link plus pressure",
            "A link you didn't ask for, paired with urgency, is the phishing formula. Type the site address yourself instead.",
            2,
        ))

        // 9b. email sender look-alikes (Android extension)
        val emailDomains = Regex("""[a-z0-9._%+\-]+@([a-z0-9.\-]+\.[a-z]{2,})""").findAll(lower).map { it.groupValues[1] }.toList()
        for (dom in emailDomains) {
            val labels = dom.split(".")
            val registrable = labels.takeLast(2).joinToString(".")
            if (registrable in legitDomains) continue   // a real brand subdomain (e.g. notifications.googleapis.com) is not a fake
            // Whole-label match: "amazon" in amazon-support.com, not a substring of googleapis.com.
            val brand = trustedBrands.firstOrNull { b -> labels.any { it == b || it.startsWith("$b-") || it.endsWith("-$b") } && !registrable.startsWith("$b.") }
            if (brand != null) {
                f.add(Finding(
                    com.handytools.app.I18n.t("Sender's address is faked"),
                    com.handytools.app.I18n.f("The address contains \"%@\" but the real domain is %@ — a look-alike built to pass a glance.", brand, registrable),
                    3,
                ))
                break
            } else if (registrable in freeMailHosts && brands.isNotEmpty()) {
                f.add(Finding(
                    com.handytools.app.I18n.t("Brand message from a free email account"),
                    com.handytools.app.I18n.f("A message claiming to be a company but sent from a free %@ address is almost always fake.", registrable),
                    2,
                ))
                break
            }
        }

        // 9b. who it says to call or write to
        val from = ScamTalk.senders(text, claims = brands.isNotEmpty() && (urgency.isNotEmpty() || creds.isNotEmpty() || railHit || fakeCharge.isNotEmpty() || linkAsk))
        from.firstOrNull { it.bad && it.isEmail }?.let { f.add(Finding("The address doesn't fit who it says it is", it.value + ": " + it.note, 3)) }
        from.firstOrNull { it.bad && !it.isEmail }?.let { f.add(Finding("The number doesn't fit who it says it is", it.value + ": " + it.note, 2)) }

        // 10. spelling / shouting (mild)
        val caps = text.count { it.isUpperCase() }
        val letters = text.count { it.isLetter() }
        if (letters > 40 && caps.toDouble() / letters.toDouble() > 0.45) f.add(Finding(
            "Shouting",
            "Lots of capitals and exclamation marks are a pressure tactic.",
            1,
        ))

        // Corroboration: real scams stack several signals. A lone soft keyword should not alarm.
        val strongTitles = setOf(
            "The address doesn't fit who it says it is", "Asks for an untraceable payment", "Tells you to keep it secret",
            "Wants remote access or an install", "Wants a code, password or personal details",
            "Link looks wrong", "Threatens you with legal trouble",
            "Job offer that's too good to be true", com.handytools.app.I18n.t("Sender's address is faked"),
            "Says to apply by texting a keyword to a number",
            "A charge you didn't make, and a number to call", "Uses embarrassment so you act alone",
            "\"It's me, I need money\" from a number you don't know", "Wants you to pay or sign in through their link",
            "Says to reply so a link will work", "Promises big, fast profits", "\"It's me, new number\" — check before you reply",
        )
        val hasStrong = f.any { it.title in strongTitles && it.weight >= 3 }
        var score = minOf(100, f.sumOf { it.weight * 12 })
        if (f.size <= 1 && !hasStrong) score = minOf(score, 18)
        else if (!hasStrong && (f.maxOfOrNull { it.weight } ?: 0) <= 2) score = minOf(score, 32)
        // One severe sign is enough on its own; a lone "is this Sarah?" from a stranger is worth a pause.
        if (f.any { it.weight >= 4 }) score = maxOf(score, 70)
        if (f.size == 1 && f[0].title == "Wrong-number opener") score = maxOf(score, 30)
        val verdict = if (score >= 55) Verdict.LIKELY_SCAM else if (score >= 30) Verdict.SUSPICIOUS else Verdict.LOW_RISK
        return Report(score, verdict, f.sortedByDescending { it.weight }, links, from)
    }

    // MARK: links

    internal val trustedBrands = listOf(
        "paypal", "apple", "amazon", "microsoft", "google", "netflix", "chase", "wellsfargo",
        "barclays", "hsbc", "usps", "fedex", "ups", "dhl", "irs", "coinbase", "facebook",
        "instagram", "whatsapp",
    )
    private val shorteners = setOf(
        "bit.ly", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd", "buff.ly", "cutt.ly",
        "rb.gy", "shorturl.at", "tiny.cc", "rebrand.ly",
    )
    private val scamTlds = setOf("zip", "mov", "top", "xyz", "click", "link", "gq", "tk", "ml", "cf", "buzz")
    private val freeMailHosts = setOf(
        "gmail.com", "outlook.com", "hotmail.com", "yahoo.com", "proton.me", "protonmail.com",
        "icloud.com", "aol.com", "gmx.com", "mail.com", "yandex.com",
    )
    // Registrable domains genuinely owned by a trusted brand (or common infrastructure), so a legitimate
    // subdomain like fonts.googleapis.com is never cried wolf over as a "look-alike".
    internal val legitDomains = setOf(
        "google.com", "googleapis.com", "gstatic.com", "withgoogle.com", "youtube.com", "ggpht.com", "goo.gl",
        "apple.com", "icloud.com", "mzstatic.com", "itunes.com", "cdn-apple.com",
        "amazon.com", "amazonaws.com", "media-amazon.com", "ssl-images-amazon.com", "primevideo.com",
        "microsoft.com", "live.com", "office.com", "outlook.com", "microsoftonline.com", "windows.net", "azureedge.net", "bing.com",
        "paypal.com", "paypalobjects.com", "netflix.com", "nflxext.com",
        "chase.com", "wellsfargo.com", "barclays.co.uk", "hsbc.com", "hsbc.co.uk",
        "usps.com", "fedex.com", "ups.com", "dhl.com", "irs.gov", "coinbase.com",
        "facebook.com", "fbcdn.net", "instagram.com", "cdninstagram.com", "whatsapp.com", "whatsapp.net",
        "cloudflare.com", "jsdelivr.net", "unpkg.com", "bootstrapcdn.com", "jquery.com", "fontawesome.com",
    )
    // Known TLDs: lets us treat a scheme-less token like "paypal.secure-login.top/verify" as a link
    // without flagging ordinary prose such as "Mr.Smith" or "etc.".
    private val knownTlds = setOf(
        "com", "net", "org", "io", "co", "gov", "edu", "info", "biz", "us", "uk", "ca", "de",
        "fr", "au", "in", "ru", "cn", "jp", "br", "it", "es", "nl", "se", "no", "me", "tv",
        "app", "dev", "online", "site", "shop", "live", "store", "pro", "xyz", "top", "click",
        "link", "zip", "mov", "gq", "tk", "ml", "cf", "buzz", "icu", "cc", "ws", "cyou", "sbs",
    )

    fun linkChecks(text: String): List<LinkCheck> {
        // Strip email addresses so their domains aren't mistaken for standalone links.
        val cleaned = Regex("""[a-z0-9._%+\-]+@[a-z0-9.\-]+\.[a-z]{2,}""", RegexOption.IGNORE_CASE).replace(text, " ")
        val urlRe = Regex("""(?i)\b(https?://)?([a-z0-9][a-z0-9.\-]*\.[a-z]{2,})(/[^\s]*)?""")
        val out = ArrayList<LinkCheck>()
        for (m in urlRe.findAll(cleaned)) {
            val scheme = m.groupValues[1].lowercase()
            val host = m.groupValues[2].lowercase().trimEnd('.')
            val path = m.groupValues[3]
            val labels = host.split(".")
            val tld = labels.last()
            val hadScheme = scheme.isNotEmpty()
            // Accept scheme-less tokens only when they really look like a domain.
            if (!hadScheme && !host.startsWith("www.") && tld !in knownTlds) continue
            if (labels.size < 2) continue

            val registrable = labels.takeLast(2).joinToString(".")
            val legit = registrable in legitDomains
            val issues = ArrayList<Pair<String, String>>()
            fun found(t: String, vararg a: String) { var e = t; for (x in a) e = e.replaceFirst("%@", x); issues.add(e to com.handytools.app.I18n.f(t, *a)) }
            if (scheme == "http://") found("Not encrypted (http://).")
            if (host.startsWith("xn--") || host.contains(".xn--")) found("Uses look-alike (punycode) characters in the address.")
            if (registrable in shorteners) found("A shortened link hides where it really goes.")
            if (Regex("""^\d{1,3}(\.\d{1,3}){3}${'$'}""").containsMatchIn(host)) found("Points at a bare IP address, not a company domain.")
            if (!legit) {
                // A brand look-alike means the brand name is a whole label in the host (apple-support.com,
                // paypal.secure-login.com) while the registrable domain isn't that brand's. A subdomain
                // such as fonts.googleapis.com is safe, because "google" is not a label there.
                for (b in trustedBrands) {
                    if (labels.any { it == b || it.startsWith("$b-") || it.endsWith("-$b") } && !registrable.startsWith("$b.")) {
                        found("\"%@\" appears in the address but the real site is %@ — a classic look-alike.", b, registrable)
                        break
                    }
                }
                if (labels.size >= 5) found("Unusually deep sub-domain — the real owner is %@.", registrable)
                if (tld in scamTlds) found("Ends in .%@, a domain ending heavily used by scammers.", tld)
                val pathLower = path.lowercase()
                if (hadScheme && Regex("""(login|verify|secure|account|update|confirm|wallet)""").containsMatchIn(pathLower)) {
                    val firstSeg = path.trimStart('/').split("/").firstOrNull().orEmpty().ifEmpty { "login" }
                    found("Path says \"%@\" — pages like this are where credentials get stolen.", firstSeg)
                }
            }
            out.add(LinkCheck(m.value, host, issues.distinct().sortedBy { it.first }.map { it.second }, issues.distinct().map { it.first }.sorted()))
        }
        return out
    }

    /** What to do next, matched to the findings. */
    fun advice(r: Report): List<String> {
        val a = ArrayList<String>()
        if (r.findings.any { it.title.startsWith("A charge you didn't make") }) {
            a.add("Don't call that number. Check the charge in your own Wallet, bank or card app — if it isn't there, it never happened.")
            a.add("If you already called: hang up, don't install anything, and call your bank on the number on the back of your card.")
        }
        if (r.findings.any { it.title.contains("code, password") }) a.add(com.handytools.app.I18n.t("Never read a code aloud or type it into a link. If you already did, change that password now and turn on two-factor."))
        if (r.findings.any { it.title.contains("untraceable") }) a.add(com.handytools.app.I18n.t("Stop before paying. If a payment was made, call the card issuer or app immediately — minutes matter."))
        if (r.findings.any { it.title.contains("well-known") || it.title.contains("faked") }) a.add(com.handytools.app.I18n.t("Contact the organization using the number on your card, statement or official app — not from this message."))
        if (r.links.isNotEmpty()) a.add(com.handytools.app.I18n.t("Don't tap the link. Open the site by typing its address yourself."))
        if (r.verdict == Verdict.LOW_RISK) a.add(com.handytools.app.I18n.t("Nothing obviously wrong, but if it asks for money or details later, run it through here again."))
        a.add("Reply nothing. Block and report the sender.")
        return if (r.verdict == Verdict.LOW_RISK) a.take(1) else a
    }
}

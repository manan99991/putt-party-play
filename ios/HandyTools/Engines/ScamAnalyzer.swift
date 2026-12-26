import Foundation

/// Explains *why* a message smells like a scam. Pure rules (urgency, payment rails, credential
/// asks, impersonation, link tricks) that run on the phone with no network, each producing a
/// human-readable finding — so the verdict is teachable, not a black box.
enum ScamAnalyzer {
    struct Finding: Identifiable, Equatable {
        let id = UUID()
        let title: String
        let detail: String
        let weight: Int          // 1 mild … 4 severe
        static func == (a: Finding, b: Finding) -> Bool { a.title == b.title && a.detail == b.detail }
    }
    enum Verdict: String { case likelyScam = "Likely a scam", suspicious = "Suspicious", lowRisk = "Looks low-risk" }
    struct Report { let score: Int; let verdict: Verdict; let findings: [Finding]; let links: [LinkCheck]; var senders: [Sender] = [] }
    struct LinkCheck: Identifiable, Equatable { let id = UUID(); let url: String; let host: String; let issues: [String]
        static func == (a: LinkCheck, b: LinkCheck) -> Bool { a.url == b.url && a.issues == b.issues } }

    static func analyze(_ raw: String) -> Report {
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let lower = text.lowercased()
        var f: [Finding] = []

        func hit(_ patterns: [String]) -> [String] { patterns.filter { lower.range(of: $0, options: .regularExpression) != nil } }

        // 1. urgency / threats
        let urgency = hit([#"\bimmediately\b"#, #"\b(within|in) (24|48|\d{1,3}|one|two|three|a few) (hours?|minutes?|mins?)\b"#, #"\bby (today|tonight|end of day|\d{1,2}/\d{1,2})\b"#, #"\b(to )?avoid (a |additional |late |further )?(fees?|penalt|charges?|suspension|shut ?off|disconnection|return|losing)"#, #"\bact now\b"#, #"\burgent"#, #"\bimmediate action\b"#, #"\bfinal (notice|warning)\b"#, #"\bsuspend(ed)?\b"#, #"\bwill be (closed|locked|terminated|deactivated)\b"#, #"\blast chance\b"#, #"\bexpires? (today|soon|in)\b"#, #"\blegal action\b"#, #"\barrest"#, #"\bwarrant\b"#, #"\bmust (call|act|respond|reply|contact)\b"#, #"\bdelays? (may|will|could) result\b"#])
        if !urgency.isEmpty { f.append(Finding(title: "Pressure to act fast", detail: "Scams manufacture urgency so you don't stop to check. Real companies give you time and a way to verify.", weight: urgency.count > 1 ? 3 : 2)) }

        // 1b. legal / authority threats — "arrest", "warrant", "SSN suspended". These words almost
        // never appear in a legitimate text, so a threat on its own is worth flagging.
        let threat = hit([#"\barrest"#, #"\bwarrant\b"#, #"\blegal (action|consequences|proceedings)\b"#, #"\blawsuit\b"#, #"\bpolice\b"#, #"\bprosecut"#, #"\bcourt (date|case|summons|hearing)\b"#, #"\b(ssn|social security)\b(\s+\w+){0,5}\s+suspend"#, #"\bsuspend(\s+\w+){0,5}\s+(ssn|social security)\b"#, #"\bdeport"#, #"\bface (arrest|charges|prosecution|a fine)\b"#])
        let callToAction = hit([#"\bcall (now|immediately|us|this number|back|the)\b"#, #"\bpress \d\b"#, #"\bpay\b"#, #"\bclick\b"#, #"\btap\b"#, #"\bverify\b"#, #"\bconfirm\b"#, #"\brespond\b"#, #"\breply\b"#, #"\bdo not ignore\b"#, #"\bact now\b"#, #"\bclaim\b"#])
        // A threat only counts when it is paired with pressure or a demand to act — a passing
        // mention ("jury duty packet arrived", "police charity drive") is not a scam.
        if !threat.isEmpty && (!urgency.isEmpty || !callToAction.isEmpty) { f.append(Finding(title: "Threatens you with legal trouble", detail: "Real agencies send letters and never threaten arrest by text or demand you act on the spot. This is pure pressure.", weight: 3)) }

        // 2. payment rails — only alarming when a payment is actually being demanded.
        // (A newsletter that mentions "bitcoin", or a friend naming "Venmo", is not a scam.)
        let demand = hit([#"\b(pay|send|transfer|deposit|wire|load|reload|settle|owe|owed|buy|purchase|pick up|get me)\b"#, #"\bpayment\b"#, #"\b(processing |small |admin(istration)?|release |activation )?fee\b"#, #"\bbalance (due|outstanding)\b"#])
        let hasDemand = !demand.isEmpty
        let railHard = hit([#"gift ?cards?"#, #"\bitunes\b"#, #"\bgoogle play card"#, #"\bsteam card"#, #"\bwire transfer\b"#, #"\bwestern union\b"#, #"\bmoneygram\b"#, #"\bprepaid (debit |visa |mastercard )?cards?\b"#, #"\bbitcoin (atm|machine)\b"#])
        let railSoft = hit([#"\bzelle\b"#, #"\bcash ?app\b"#, #"\bvenmo\b"#, #"\bprepaid\b"#, #"\bbitcoin\b"#, #"\bcrypto"#, #"\busdt\b"#, #"\bwallet address\b"#])
        let railHit = !railHard.isEmpty || (!railSoft.isEmpty && hasDemand)
        if railHit {
            let w = (!railHard.isEmpty && (hasDemand || !urgency.isEmpty)) || (!railSoft.isEmpty && hasDemand) ? 4 : 2
            f.append(Finding(title: "Asks for an untraceable payment", detail: "Gift cards, crypto, wire transfers and payment apps can't be reversed. No government agency, utility or tech company takes payment that way.", weight: w))
        }

        // 3. credentials / codes / personal data — the scam is SOLICITING these, not merely
        // mentioning them. A one-time code that is simply sent to you ("your code is 1234") is an
        // everyday message; being asked to hand a code back, or to "verify" via a message, is not.
        // "Never share this code" is the bank protecting you, not asking — take those warnings out before looking.
        let lowerNoWarnings = lower.replacingOccurrences(of: #"\b(never|don'?t|do not|not to|won'?t|will never)\s+(ever\s+)?(share|send|give|tell|forward|read)\b[^.\n]*"#, with: " ", options: .regularExpression)
        let codeSolicit = [#"\b(send|share|read|tell|give|provide|confirm|enter|type|forward|repeat)\b(\s+\w+){0,4}\s+code\b"#, #"\b(sent|texted|emailed) (you )?(a|the|your) code\b"#, #"\bcode (we|i|they) (sent|texted|emailed)\b"#, #"\bcode\b(\s+\w+){0,3}\s+(back|to me|to us)\b"#, #"\bwhat('?s| is| was)?( the)? code\b"#, #"\bcode you (just )?(got|received)\b"#].filter { lowerNoWarnings.range(of: $0, options: .regularExpression) != nil }
        let credAsk = hit([#"\b(enter|confirm|verify|update|provide|re-?enter|submit|validate) your (password|pin|ssn|social security|card number|cvv|cvc|billing|payment|bank|account|identity|details|information|credentials)\b"#, #"\bverify your (account|identity)\b"#, #"\bconfirm your (account|identity)\b"#, #"\byour (password|account) (has|is|will)\b(\s+\w+){0,4}\s+(expired?|suspend(ed)?|lock(ed)?|disabled?|compromis(ed)?)"#, #"\bupdate your (billing|payment) (details|information|method)\b"#, #"\b(confirm|verify|provide|enter|update|send)\b[^.\n]{0,40}\b(medicare|social security|ssn|bank account|routing|card) (number|#)\b"#, #"\b(confirm|verify|provide|enter|send)\b[^.\n]{0,40}\b(date of birth|dob|mother'?s maiden name)\b"#])
        let creds = codeSolicit + credAsk
        if !codeSolicit.isEmpty { f.append(Finding(title: "Wants a code, password or personal details", detail: "Nobody legitimate asks you to read back a one-time code or type your password into a link they sent. Codes are the keys to your accounts.", weight: 4)) }
        else if !credAsk.isEmpty { f.append(Finding(title: "Pushes you to \"verify\" your account", detail: "Being told to confirm or verify your account through a message is how fake login pages get filled in. Open the app or type the site address yourself instead.", weight: 3)) }

        // Employment / "task" scam signals — computed up front so the impersonation check can use them
        // (an "Amazon hiring team" job offer IS impersonation). Require a real hiring phrase, not a lone
        // word like "positions"/"openings" that turns up in ordinary text (an itinerary, a newsletter).
        let jobContext = hit([#"\b(now hiring|we('?| a)re hiring|hiring (now|immediately|today|team)|hiring team|job offer|job opening|positions? (available|open|currently available)|vacanc(y|ies) (available|open)|recruit(ing|ment)|work[\s-]?from[\s-]?home|working remotely|remote (job|position|opportunity|work)|no experience (needed|required|necessary)|training (is )?provided|daily pay|weekly pay|be your own boss|side (gig|hustle)|earn (money )?from home)\b"#])
        let hasBigPay = lower.range(of: #"\$\s?\d{3,}"#, options: .regularExpression) != nil || lower.range(of: #"\$\s?\d{1,3},\d{3}"#, options: .regularExpression) != nil
        let payPeriod = !hit([#"\b(daily|/\s?day|per day|a day|weekly|per week|a week|hourly|per hour|an hour|monthly|per month|a month)\b"#]).isEmpty
        let applyByText = lower.range(of: #"\b(text|txt|sms|message|whats\s?app|telegram|dm|reply|respond)\b[^.\n]{0,40}\bto\s+\+?\d[\d\s().\-]{5,}"#, options: .regularExpression) != nil
        // A full phone number (10+ digits) to "apply" — not a 5–6 digit marketing short code.
        let applyByPhone = lower.range(of: #"\b(text|txt|sms|message|whats\s?app|telegram|dm)\b[^.\n]{0,40}\bto\s+\+?(\d[\s().\-]*){10,}"#, options: .regularExpression) != nil
        // Contact on a chat app or a personal number instead of an interview ("message us on WhatsApp +1 …").
        let chatAppContact = lower.range(of: #"\b(whats\s?app|telegram|signal|we\s?chat|line app|kik)\b[^\n]{0,40}(\+?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4}|@\w+|t\.me/)"#, options: .regularExpression) != nil
        // Task scams: paid to "rate hotels", "like videos", "review products" (then asked to deposit to unlock earnings).
        let taskScam = !hit([#"\b(rat(e|ing)|review(ing)?|lik(e|ing)|boost(ing)?|optimi[sz](e|ing)) (hotels?|products?|apps?|videos?|movies?|orders?|data)\b[^\n]{0,60}\b(earn|income|commission|pay|paid|\$)"#, #"\b(earn|income|commission|paid)\b[^\n]{0,60}\b(rat(e|ing)|review(ing)?|lik(e|ing)) (hotels?|products?|apps?|videos?)\b"#, #"\b(remote|online|part[\s-]?time) task (role|job|position)\b"#]).isEmpty
        let jobScam = (!jobContext.isEmpty || taskScam || (hasBigPay && payPeriod && lower.contains("remote"))) && ((hasBigPay && payPeriod) || applyByText || chatAppContact || taskScam)
        let jobScamStrong = jobScam && ((hasBigPay && payPeriod) && (applyByText || chatAppContact) || taskScam)

        // 4. impersonation of institutions — fires on urgency/creds/payment OR a job scam that names a brand.
        let brands = hit([#"\b(irs|hmrc|ato|cra|social security administration|medicare|dmv|usps|ups|fedex|dhl|royal mail|amazon|apple|apple pay|apple id|icloud|microsoft|paypal|venmo|zelle|cash app|netflix|bank|chase|wells fargo|bank of america|citi|capital one|barclays|hsbc|coinbase|geek squad|best buy|norton|mcafee|walmart|costco|verizon|at&t|t-mobile|comcast|xfinity)\b"#])
        let genericGreeting = hit([#"^(dear (customer|user|member|account holder|sir|madam)|hello (customer|user|friend))"#, #"\bdear (customer|user|member|account holder)\b"#])
        if !brands.isEmpty && (!urgency.isEmpty || !creds.isEmpty || railHit || jobScam) { f.append(Finding(title: "Claims to be a well-known organisation", detail: "Impersonating a bank, delivery firm, tax office, retailer or tech company is the standard opener. A real employer or company reaches you through official channels — go to their own website or app, never a number or keyword in the message.", weight: jobScam ? 3 : 2)) }
        // 4b. Fake charge, "call this number" (10 Dec, Manan's real message: a fake Apple Pay charge with a number to ring).
        // The #1 scam right now: an invoice, order or payment you didn't make, and the only way out is to call THEIR
        // number. Real companies never put a number to call in a purchase alert — the charge shows in the app.
        let phoneNumber = lower.range(of: #"(\+?1[\s.\-]?)?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4}"#, options: .regularExpression) != nil
        let fakeCharge = hit([#"\b(unrecognized|unauthori[sz]ed|unusual|suspicious) (transaction|payment|charge|purchase|activity|order|sign[\s-]?in|login)\b"#,
                              #"\b(transaction|payment|charge|purchase|order|invoice|subscription|renewal) (summary|details|confirmation|amount|of)\b"#,
                              #"\b(payment|order|invoice|charge) (has been|was) (made|placed|processed|approved|charged)\b"#,
                              #"\bif you did ?n[o']t (make|authori[sz]e|place|recogni[sz]e|approve)\b"#,
                              #"\b(reference|order|invoice|transaction) (id|no|number|#)\b"#, #"\bauto[\s-]?renew"#])
        let callUs = hit([#"\b(call|ring|phone|contact|dial|reach)\b[^.\n]{0,60}(\+?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4})"#,
                          #"\b(report|cancel|dispute|stop|refund)\b[^\n]{0,60}(immediately|now|today)?[^\n]{0,10}:?\s*\+?1?\s?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4}"#,
                          #"\b(support|security|fraud|billing|helpline|help desk|customer care) (team|department|line|desk)\b"#])
        let callbackScam = !fakeCharge.isEmpty && phoneNumber && !callUs.isEmpty
        if callbackScam {
            f.append(Finding(title: "A charge you didn't make, and a number to call", detail: "This is a callback scam. A real Apple, bank or shop alert never asks you to phone a number in the message — the charge shows in your own app. The person who answers wants your card, a code or remote access to \"refund\" you.", weight: 4))
        }
        // Threat of losing money or your account — "permanent loss", "restricted access", "protect your funds".
        let lossThreat = hit([#"\bpermanent(ly)? (loss|lose|closed|locked|suspended)"#, #"\b(restricted|limited|suspended|frozen|locked) (account|access)\b"#, #"\baccount (will be |may be )?(restricted|limited|suspended|frozen|locked|closed)\b"#, #"\bprotect your (funds|money|account)\b"#, #"\b(lose|loss of) (your )?(funds|money|access|coverage|benefits)\b"#, #"\b(will be|to be|being) (disconnected|shut ?off|cut off|permanently deleted|deleted)\b"#, #"\bpermanently (deleted|disabled|removed)\b"#])
        if !lossThreat.isEmpty { f.append(Finding(title: "Threatens you'll lose money or your account", detail: "Fear of losing your money is used to rush you into calling or paying. A real company fixes a problem without a countdown.", weight: callbackScam ? 3 : 2)) }
        // Embarrassment as a lever: an adult or gambling "purchase" so you call fast and don't ask anyone.
        let shame = hit([#"\b(porn|pornhub|onlyfans|xxx|adult (site|content|website)|dating site|escort|casino|betting|gambl)"#])
        if !shame.isEmpty && (callbackScam || !fakeCharge.isEmpty) { f.append(Finding(title: "Uses embarrassment so you act alone", detail: "Naming an adult or gambling site makes you rush to cancel it without telling anyone — exactly what the scammer wants.", weight: 3)) }
        if callbackScam, !brands.isEmpty, !f.contains(where: { $0.title == "Claims to be a well-known organisation" }) {
            f.append(Finding(title: "Claims to be a well-known organisation", detail: "Impersonating a bank, delivery firm, tax office, retailer or tech company is the standard opener. A real employer or company reaches you through official channels — go to their own website or app, never a number or keyword in the message.", weight: 3))
        }
        // Odd spelling in what claims to be an official alert ("tunds", "acount", "verfy").
        let typos = hit([#"\b(tunds|fu?nds?d|acount|accout|verfy|verifiy|recieve|recieved|securty|immediatly|immidiately|transcation|paymnet|refundd)\b"#])
        if !typos.isEmpty && (callbackScam || !brands.isEmpty) { f.append(Finding(title: "Spelling mistakes in an \"official\" alert", detail: "Real company alerts are checked before they go out. Typos are a common sign the message was thrown together.", weight: 1)) }

        if !genericGreeting.isEmpty { f.append(Finding(title: "Generic greeting", detail: "\"Dear customer\" means they don't know your name — a mass-sent message.", weight: 1)) }

        // 5. too good to be true / advance fee / romance / job
        let lottery = hit([#"\byou('ve| have) (won|been selected|been chosen)\b"#, #"\bcongratulations\b"#, #"\blottery\b"#, #"\bprize\b"#, #"\binheritance\b"#, #"\bclaim your\b"#, #"\bfree (iphone|gift|money|reward)\b"#, #"\bguaranteed (returns?|profits?|income|payouts?)\b"#, #"\bturn \$\s?\d[\d,]* into \$\s?\d[\d,]*"#, #"\babout to (explode|skyrocket|moon)\b"#, #"\b(insiders?|whales?) (say|know|are buying)\b"#, #"\byou('ve| have)? overpaid\b"#, #"\bunclaimed (funds|money|refund|package)\b"#, #"\bdouble your\b"#, #"\bearn \$?\d{3,}.{0,20}(day|week|hour)\b"#, #"\bwork from home\b.{0,40}\$"#, #"\bprocessing fee\b"#, #"\bsmall fee\b"#, #"\bunlock (the )?funds\b"#])
        if !lottery.isEmpty { f.append(Finding(title: "Too good to be true", detail: "Prizes you didn't enter, guaranteed returns, and fees to release money are the oldest tricks in the book.", weight: 3)) }

        // 5a. Investment hype — "turn $500 into $5,000", "guaranteed returns", "about to explode", a VIP group.
        let hype = hit([#"\bguaranteed (returns?|profits?|income|payouts?)\b"#, #"\bturn \$\s?\d[\d,]* into \$\s?\d[\d,]*"#, #"\babout to (explode|skyrocket|moon)\b"#, #"\b(insiders?|whales?) (say|know|are buying)\b"#, #"\b(vip|signal|pump) (group|channel|club)\b"#, #"\b\d{2,4}% (returns?|profit|gains?) (a|per|every) (day|week|month)\b"#])
        if !hype.isEmpty && (hype.count > 1 || !railSoft.isEmpty || lower.contains("t.me") || lower.contains("telegram") || lower.contains("whatsapp")) {
            f.append(Finding(title: "Promises big, fast profits", detail: "Guaranteed returns and \"turn $500 into $5,000\" are how investment and crypto scams hook you. Real investments never promise a profit.", weight: 3))
        }

        // 5b. employment / "task" scams — the finding, from the signals computed above. A blatant job
        // scam stacks (job offer + impersonation + apply-by-phone) so it reads "Likely a scam", not "low-risk".
        if jobScam {
            f.append(Finding(title: "Job offer that's too good to be true", detail: "Hundreds a day with no experience, and \"text a word to this number to apply\", is the signature of a job or task scam. Real employers interview you and never promise that kind of pay up front or hire over a text keyword.", weight: jobScamStrong ? 4 : 3))
            if applyByPhone {
                f.append(Finding(title: "Says to apply by texting a keyword to a number", detail: "Real employers interview you — they don't hire by having you text a word to a phone number. That number only starts the scam conversation.", weight: 3))
            }
        }

        // 5c. "Hi Mum, it's me, new number" — a family member on an unknown number who needs money now.
        let newNumber = !hit([#"\b(lost|broke|dropped|smashed) my phone\b"#, #"\b(this is|it'?s) my new (number|phone)\b"#, #"\bnew number\b"#, #"\bphone (is )?(broken|dead|lost)\b"#]).isEmpty
        let familyCall = !hit([#"\b(hi|hey|hello)?\s*(mom|mum|mommy|dad|daddy|grandma|grandpa|granny|nana|papa|auntie|uncle)\b"#, #"\bit'?s (your|me,? your) (son|daughter|grandson|granddaughter|nephew|niece|kid|child)\b"#]).isEmpty
        let needsMoney = hasDemand || !hit([#"\$\s?\d"#, #"\b(money|cash|bail|hospital bill|rent|a bill)\b"#]).isEmpty
        if (newNumber || familyCall) && needsMoney && (newNumber || railHit || !urgency.isEmpty || lower.contains("accident") || lower.contains("jail") || lower.contains("hospital")) {
            f.append(Finding(title: "\"It's me, I need money\" from a number you don't know", detail: "Scammers pose as a child or grandchild with a new phone or an emergency. Call the person on the number you already have before sending anything.", weight: 4))
        } else if newNumber && familyCall {
            f.append(Finding(title: "\"It's me, new number\" — check before you reply", detail: "\"Hi Mum, I lost my phone\" is how family-emergency scams begin; the money request comes next. Call or text the number you already have for them first.", weight: 3))
        }

        // 5d. Pay, sign in or "fix" something through a link that isn't the company's own site.
        let linkAsk = !hit([#"\b(pay|settle|verify|confirm|update|claim|reactivate|restore|unlock|cancel|refund|redeliver|reschedule|release|appeal|activate|secure|protect|submit|process)\b"#]).isEmpty
        let strangeLinks = linkChecks(in: text).filter { l in
            let labels = l.host.split(separator: ".").map(String.init)
            return !Self.legitDomains.contains(labels.suffix(2).joined(separator: "."))
                && !Self.legitDomains.contains(labels.suffix(3).joined(separator: "."))
        }
        // A brand named in the message that also sits in a link it doesn't own (SunPass → sunpass-tolls-pay.com).
        var outsideLinks = lower
        for l in strangeLinks { outsideLinks = outsideLinks.replacingOccurrences(of: l.host, with: " ") }
        outsideLinks = outsideLinks.replacingOccurrences(of: "-", with: "")   // "E-ZPass" names ezpass
        let namedBrand = strangeLinks.contains { l in
            // Only a dressed-up address counts (sunpass-tolls-pay.com, amazon-restore-access.com) — a hospital's plain
            // mychart.nm.org naming "MyChart" in the text is just the real site.
            (l.host.contains("-") || l.host.range(of: #"(pay|verify|secure|account|login|billing|update|service|center|support|restore|claim|refund|track|reship|customs|relief)"#, options: .regularExpression) != nil) &&
            l.host.split(whereSeparator: { $0 == "." || $0 == "-" }).contains { part in part.count >= 3 && outsideLinks.contains(part) && !["com", "net", "org", "www", "pay", "app", "secure", "login", "account", "update", "info", "online", "service", "services", "support", "center", "help"].contains(String(part)) }
        }
        if linkAsk && !strangeLinks.isEmpty {
            f.append(Finding(title: "Wants you to pay or sign in through their link", detail: "Real companies send you to their own app or the site you already know. A link to pay a toll or fee, \"update\" details or unlock an account is where cards and passwords get stolen. Open the company's app yourself instead.", weight: namedBrand || !urgency.isEmpty ? 4 : 3))
        }
        // "Reply Y, then reopen the message to activate the link" — a trick to get around the phone's link blocking.
        if !hit([#"\breply (y|yes|1)\b[^\n]{0,60}\b(reopen|re-?open|open (the|this) (sms|message|text) again|activate the link)"#, #"\b(exit|close) the (sms|message|text)[^\n]{0,40}(open|activate)"#]).isEmpty {
            f.append(Finding(title: "Says to reply so a link will work", detail: "Your phone switches links off in texts from unknown senders. \"Reply Y and reopen\" is the scammer getting around that protection — and confirms your number is active.", weight: 4))
        }

        // 6. secrecy / isolation
        let secrecy = hit([#"\b(do not|don'?t|please don'?t) (tell|share this with) (anyone|anybody|your family|your (wife|husband|kids|son|daughter)|the bank|mom|mum|dad|grandpa|grandma|anyone at the bank)\b"#, #"\bkeep (this|it) (confidential|secret|between us)\b"#, #"\bdo not (hang up|disconnect)\b"#, #"\bstay on the (line|phone)\b"#])
        if !secrecy.isEmpty { f.append(Finding(title: "Tells you to keep it secret", detail: "Isolation keeps you from the one friend or family member who'd say \"that's a scam\".", weight: 4)) }

        // 7. wrong-number / relationship openers
        let openers = hit([#"^(hi|hello|hey)[,!.]? (is this|are you) [a-z]+\??$"#, #"\bwrong number\b"#, #"\bsorry,? who is this\b"#, #"\blong time no see\b"#])
        if !openers.isEmpty && text.count < 160 { f.append(Finding(title: "Wrong-number opener", detail: "\"Is this Sarah?\" from an unknown number is how long-con investment and romance scams start a conversation.", weight: 2)) }

        // 8. unsolicited attachments / remote access
        let remote = hit([#"\b(anydesk|teamviewer|remote (access|desktop)|screen ?share|install (this|the) app)\b"#, #"\brefund\b.{0,60}\b(form|install|download)\b"#])
        if !remote.isEmpty { f.append(Finding(title: "Wants remote access or an install", detail: "Remote-access tools hand over your whole phone or computer. Refund and tech-support scams depend on this step.", weight: 4)) }

        // 9. links
        let links = linkChecks(in: text)
        let linkIssues = links.flatMap(\.issues)
        if !linkIssues.isEmpty { f.append(Finding(title: "Link looks wrong", detail: linkIssues.prefix(3).joined(separator: " "), weight: 3)) }
        else if !links.isEmpty, !creds.isEmpty || !urgency.isEmpty { f.append(Finding(title: "Link plus pressure", detail: "A link you didn't ask for, paired with urgency, is the phishing formula. Type the site address yourself instead.", weight: 2)) }

        // 9b. who it says to call or write to
        let from = senders(in: text, claims: !brands.isEmpty && (!urgency.isEmpty || !creds.isEmpty || railHit || !fakeCharge.isEmpty || linkAsk))
        if let e = from.first(where: { $0.bad && $0.isEmail }) { f.append(Finding(title: "The address doesn't fit who it says it is", detail: e.value + ": " + e.note, weight: 3)) }
        if let e = from.first(where: { $0.bad && !$0.isEmail }) { f.append(Finding(title: "The number doesn't fit who it says it is", detail: e.value + ": " + e.note, weight: 2)) }

        // 10. spelling / shouting (mild)
        let caps = text.filter { $0.isUppercase }.count, letters = text.filter { $0.isLetter }.count
        if letters > 40, Double(caps) / Double(letters) > 0.45 { f.append(Finding(title: "Shouting", detail: "Lots of capitals and exclamation marks are a pressure tactic.", weight: 1)) }

        // Corroboration: real scams stack several signals. A lone, ordinary-sounding keyword
        // should not raise an alarm — that is the main source of false "it's a scam" calls.
        let strongTitles: Set<String> = ["The address doesn't fit who it says it is", "Asks for an untraceable payment", "Tells you to keep it secret", "Wants remote access or an install", "Wants a code, password or personal details", "Link looks wrong", "Threatens you with legal trouble", "Job offer that's too good to be true", "A charge you didn't make, and a number to call", "Uses embarrassment so you act alone", "\"It's me, I need money\" from a number you don't know", "Wants you to pay or sign in through their link", "Says to reply so a link will work", "Promises big, fast profits", "\"It's me, new number\" — check before you reply"]
        let hasStrong = f.contains { strongTitles.contains($0.title) && $0.weight >= 3 }
        var score = min(100, f.reduce(0) { $0 + $1.weight * 12 })
        if f.count <= 1 && !hasStrong { score = min(score, 18) }                            // one lone soft signal → low-risk
        else if !hasStrong && (f.map(\.weight).max() ?? 0) <= 2 { score = min(score, 32) }   // only mild signals → cap near the floor
        // One severe sign is enough on its own: asking for the code you just got, a charge with a number to call,
        // money for "your grandson" on a new number. Nobody legitimate does these.
        if f.contains(where: { $0.weight >= 4 }) { score = max(score, 70) }
        // A lone "is this Sarah?" from a stranger is worth a pause, not an all-clear.
        if f.count == 1, f[0].title == "Wrong-number opener" { score = max(score, 30) }
        let verdict: Verdict = score >= 55 ? .likelyScam : score >= 30 ? .suspicious : .lowRisk
        return Report(score: score, verdict: verdict, findings: f.sorted { $0.weight > $1.weight }, links: links, senders: from)
    }

    // MARK: links

    static let trustedBrands = ["paypal", "apple", "amazon", "microsoft", "google", "netflix", "chase", "wellsfargo", "barclays", "hsbc", "usps", "fedex", "ups", "dhl", "irs", "coinbase", "facebook", "instagram", "whatsapp"]
    static let shorteners: Set<String> = ["bit.ly", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd", "buff.ly", "cutt.ly", "rb.gy", "shorturl.at", "tiny.cc", "rebrand.ly"]
    /// Registrable domains that are genuinely owned by a trusted brand (or are common infrastructure),
    /// so a legitimate subdomain like fonts.googleapis.com is never cried wolf over as a "look-alike".
    static let legitDomains: Set<String> = [
        "google.com", "googleapis.com", "gstatic.com", "withgoogle.com", "youtube.com", "ggpht.com", "goo.gl",
        "apple.com", "icloud.com", "mzstatic.com", "itunes.com", "cdn-apple.com",
        "amazon.com", "amazonaws.com", "media-amazon.com", "ssl-images-amazon.com", "primevideo.com",
        "microsoft.com", "live.com", "office.com", "outlook.com", "microsoftonline.com", "windows.net", "azureedge.net", "bing.com",
        "paypal.com", "paypalobjects.com", "netflix.com", "nflxext.com",
        "chase.com", "wellsfargo.com", "barclays.co.uk", "hsbc.com", "hsbc.co.uk",
        "usps.com", "fedex.com", "ups.com", "dhl.com", "irs.gov", "coinbase.com",
        "facebook.com", "fbcdn.net", "instagram.com", "cdninstagram.com", "whatsapp.com", "whatsapp.net",
        "cloudflare.com", "jsdelivr.net", "unpkg.com", "bootstrapcdn.com", "jquery.com", "fontawesome.com"
    ]

    static func linkChecks(in text: String) -> [LinkCheck] {
        guard let det = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue) else { return [] }
        let ns = text as NSString
        var out: [LinkCheck] = []
        for m in det.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
            guard let u = m.url, let scheme = u.scheme?.lowercased(), scheme == "http" || scheme == "https", let host = u.host?.lowercased() else { continue }
            // Did the writer actually type a scheme, or did NSDataDetector infer "http://" for a bare
            // token? A bare word lifted out of prose or stray code (e.g. a JS access like "d.id") must
            // never be reported as an unencrypted link — the text never claimed it was one.
            let hadScheme = ns.substring(with: m.range).lowercased().contains("://")
            let labels = host.split(separator: ".").map(String.init)
            let registrable = labels.suffix(2).joined(separator: ".")
            let legit = Self.legitDomains.contains(registrable)
            var issues: [String] = []
            if scheme == "http" && hadScheme { issues.append("Not encrypted (http://).") }
            if host.hasPrefix("xn--") || host.contains(".xn--") { issues.append("Uses look-alike (punycode) characters in the address.") }
            if shorteners.contains(registrable) { issues.append("A shortened link hides where it really goes.") }
            if host.range(of: #"^\d{1,3}(\.\d{1,3}){3}$"#, options: .regularExpression) != nil { issues.append("Points at a bare IP address, not a company domain.") }
            if !legit {
                // A brand look-alike means the brand name is a whole label in the host (apple-support.com,
                // paypal.secure-login.com) while the registrable domain isn't that brand's. A subdomain
                // such as fonts.googleapis.com is safe, because "google" is not a label there.
                for b in trustedBrands where labels.contains(where: { $0 == b || $0.hasPrefix(b + "-") || $0.hasSuffix("-" + b) }) && !registrable.hasPrefix(b + ".") {
                    issues.append("\"\(b)\" appears in the address but the real site is \(registrable) — a classic look-alike.")
                    break
                }
                if labels.count >= 5 { issues.append("Unusually deep sub-domain — the real owner is \(registrable).") }
                if let tld = labels.last, ["zip", "mov", "top", "xyz", "click", "link", "gq", "tk", "ml", "cf", "buzz"].contains(tld) { issues.append("Ends in .\(tld), a domain ending heavily used by scammers.") }
                if hadScheme, u.path.lowercased().range(of: #"(login|verify|secure|account|update|confirm|wallet)"#, options: .regularExpression) != nil {
                    issues.append("Path says \"\(u.path.split(separator: "/").first.map(String.init) ?? "login")\" — pages like this are where credentials get stolen.")
                }
            }
            out.append(LinkCheck(url: u.absoluteString, host: host, issues: Array(Set(issues)).sorted()))
        }
        return out
    }

    /// What to do next, matched to the findings.
    static func advice(for r: Report) -> [String] {
        var a: [String] = []
        if r.findings.contains(where: { $0.title.hasPrefix("A charge you didn't make") }) {
            a.append("Don't call that number. Check the charge in your own Wallet, bank or card app — if it isn't there, it never happened.")
            a.append("If you already called: hang up, don't install anything, and call your bank on the number on the back of your card.")
        }
        if r.findings.contains(where: { $0.title.contains("code, password") }) { a.append("Never read a code aloud or type it into a link. If you already did, change that password now and turn on two-factor.") }
        if r.findings.contains(where: { $0.title.contains("untraceable") }) { a.append("Stop before paying. If a payment was made, call the card issuer or app immediately — minutes matter.") }
        if r.findings.contains(where: { $0.title.contains("well-known") }) { a.append("Call the organisation using the number on your card, statement or official app — not from this message.") }
        if !r.links.isEmpty { a.append("Don't tap the link. Open the site by typing its address yourself.") }
        if r.verdict == .lowRisk { a.append("Nothing obviously wrong, but if it asks for money or details later, run it through here again.") }
        a.append("Reply nothing. Block and report the sender.")
        return r.verdict == .lowRisk ? Array(a.prefix(1)) : a
    }
}

extension ScamAnalyzer {
    /// A plain verdict for one link (from a QR code, a paste, a message): who really owns it, any warning
    /// signs, and whether opening it deserves a second thought. On device; nothing is fetched.
    struct LinkVerdict: Equatable {
        let owner: String          // registrable domain, e.g. "paypal.com"
        let issues: [String]
        let knownSafe: Bool        // a well-known site's own domain
        var risky: Bool { !issues.isEmpty }
    }

    /// The verdict, worked out once per address and kept (5 Dec: LinkSafetyPanel and the QR preview ran the full check in
    /// their view body, on every redraw). Views call this; it is safe off the main thread.
    static func remembered(for url: URL) -> LinkVerdict {
        let key = url.absoluteString
        verdictLock.lock()
        if let v = verdictMemo[key] { verdictLock.unlock(); return v }
        verdictLock.unlock()
        let v = verdict(for: url)
        verdictLock.lock(); if verdictMemo.count > 200 { verdictMemo.removeAll() }; verdictMemo[key] = v; verdictLock.unlock()
        return v
    }
    nonisolated(unsafe) private static var verdictMemo: [String: LinkVerdict] = [:]
    private static let verdictLock = NSLock()

    static func verdict(for url: URL) -> LinkVerdict {
        let host = url.host?.lowercased() ?? ""
        let labels = host.split(separator: ".").map(String.init)
        let owner = labels.suffix(2).joined(separator: ".")
        let check = linkChecks(in: url.absoluteString).first
        var issues = check?.issues ?? []
        if let scheme = url.scheme?.lowercased(), scheme != "http", scheme != "https" {
            issues.append("Opens \(scheme): — not a normal web page.")
        }
        if url.user != nil {
            issues.append("Has an @ in the address — the part before it is a disguise; the real site is \(owner).")
        }
        return LinkVerdict(owner: owner.isEmpty ? host : owner, issues: Array(Set(issues)).sorted(), knownSafe: legitDomains.contains(owner))
    }
}

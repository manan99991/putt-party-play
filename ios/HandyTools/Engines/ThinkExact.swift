import Foundation

/// Questions with one right answer, worked out on the phone: days between dates, what to put aside, a loan's payment, renting against
/// buying, sums and units. Worked out before any model is asked, since a model can get a number wrong. And real answers, on every phone, for the
/// messages, preparations and time estimates people ask about most. Pure.
enum ThinkExact {
    typealias A = ThinkBrain.Answer
    private static func find(_ t: String, _ p: String) -> [String]? {
        guard let re = try? NSRegularExpression(pattern: p, options: .caseInsensitive), let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) else { return nil }
        return (0..<m.numberOfRanges).map { Range(m.range(at: $0), in: t).map { String(t[$0]) } ?? "" }
    }
    private static func has(_ t: String, _ p: String) -> Bool { t.range(of: p, options: [.regularExpression, .caseInsensitive]) != nil }
    /// "$20,000", "20k", "1.5 million".
    static func amount(_ s: String) -> Double? {
        let l = s.lowercased(), n = l.filter { $0.isNumber || $0 == "." }; guard let v = Double(n) else { return nil }
        return v * (l.contains("million") || l.hasSuffix("m") ? 1_000_000 : l.contains("k") || l.contains("thousand") ? 1_000 : 1)
    }
    private static let cash = #"(?:[$€£₹]\s?)?\d[\d,]*(?:\.\d+)?\s?(?:k\b|thousand|million)?"#
    static func money(_ v: Double, like s: String) -> String { let sign = s.first { "$€£₹".contains($0) }.map(String.init) ?? ""; return sign + QuickAnswer.fmt(v, max: 2, min: v.rounded() == v ? 0 : 2) }

    static func answer(_ raw: String, now: Date = Date(), cal: Calendar = .current) -> A? {
        let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return days(t, now, cal) ?? loan(t) ?? saving(t, now, cal) ?? rentOrBuy(t) ?? sums(t)
    }
    private static func made(_ t: String, _ headline: String, _ how: [String], more: String = "", follow: [String] = [], caution: String? = nil) -> A {
        A(kind: .question, understood: "You asked: \u{201C}\(t.prefix(160))\u{201D}", headline: headline, sections: how.isEmpty ? [] : [.init(title: "How it's worked out", bullets: how)], recommendation: more, followUps: follow, caution: caution)
    }

    // MARK: dates

    static func date(_ s: String, _ now: Date, _ cal: Calendar, past: Bool = false) -> Date? {
        let l = s.lowercased(), today = cal.startOfDay(for: now)
        if l.contains("today") || l.trimmingCharacters(in: .whitespaces) == "now" { return today }
        if l.contains("tomorrow") { return cal.date(byAdding: .day, value: 1, to: today) }
        if l.contains("yesterday") { return cal.date(byAdding: .day, value: -1, to: today) }
        for (n, m, d) in [("christmas eve", 12, 24), ("christmas", 12, 25), ("new year's eve", 12, 31), ("new years eve", 12, 31), ("new year", 1, 1), ("halloween", 10, 31), ("valentine", 2, 14)] where l.contains(n) { return next(m, d, today, cal) }
        let names = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
        let month = #"(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?"#
        if let m = find(l, month + #"\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s*(\d{4}))?"#) ?? find(l, #"(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?"# + month + #"(?:,?\s*(\d{4}))?"#).map({ [$0[0], $0[2], $0[1], $0[3]] }),
           let k = names.firstIndex(of: m[1]), let d = Int(m[2]), (1...31).contains(d) {
            return Int(m[3]).flatMap { exact($0, k + 1, d, cal) } ?? (past ? exact(cal.component(.year, from: today), k + 1, d, cal) : next(k + 1, d, today, cal))
        }
        if let m = find(l, #"\b(\d{4})-(\d{2})-(\d{2})\b"#), let y = Int(m[1]), let mo = Int(m[2]), let d = Int(m[3]) { return exact(y, mo, d, cal) }
        let week = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"]
        if let k = week.firstIndex(where: l.contains) { return cal.nextDate(after: today, matching: DateComponents(weekday: k + 1), matchingPolicy: .nextTime) }
        return nil
    }
    private static func exact(_ y: Int, _ m: Int, _ d: Int, _ cal: Calendar) -> Date? { cal.date(from: DateComponents(year: y, month: m, day: d)).flatMap { cal.component(.day, from: $0) == d ? $0 : nil } }
    private static func next(_ m: Int, _ d: Int, _ today: Date, _ cal: Calendar) -> Date? { (0...8).lazy.compactMap { exact(cal.component(.year, from: today) + $0, m, d, cal) }.first { $0 >= today } }
    private static func long(_ d: Date, _ cal: Calendar) -> String { var f = Date.FormatStyle(date: .complete, time: .omitted); f.timeZone = cal.timeZone; f.calendar = cal; return d.formatted(f) }

    private static func days(_ t: String, _ now: Date, _ cal: Calendar) -> A? {
        let today = cal.startOfDay(for: now)
        func apart(_ a: Date, _ b: Date) -> Int { cal.dateComponents([.day], from: a, to: b).day ?? 0 }
        func said(_ n: Int, _ unit: String) -> String {
            let w = n / 7, r = n % 7
            return unit.hasPrefix("week") ? (r == 0 ? "\(w) week\(w == 1 ? "" : "s")" : "\(w) week\(w == 1 ? "" : "s") and \(r) day\(r == 1 ? "" : "s")") : "\(n) day\(n == 1 ? "" : "s")"
        }
        if let m = find(t, #"\bhow many (days?|weeks?) (?:are )?(?:there )?(?:between|from) (.+?) (?:and|to|until) (.+)"#), let a = date(m[2], now, cal, past: true), var b = date(m[3], now, cal, past: true) {
            if b < a, !has(m[3], #"\d{4}"#) { b = cal.date(byAdding: .year, value: 1, to: b) ?? b }
            let n = abs(apart(a, b)); return made(t, said(n, m[1].lowercased()), ["From \(long(a, cal)) to \(long(b, cal)).", "The first day isn't counted; the last one is."])
        }
        if let m = find(t, #"\bhow (?:many (days?|weeks?)|long) (?:is it |are left |left |do i have )?(?:until|till|til|to|before) (.+)"#), let d = date(m[2], now, cal), d >= today {
            let n = apart(today, d); return made(t, n == 0 ? "That's today" : said(n, m[1].lowercased()), ["\(long(d, cal)) is the day.", "Counted from today, \(long(today, cal))."])
        }
        if let m = find(t, #"\b(\d{1,4}) (day|week|month|year)s? (from (?:today|now)|ago|after .+|before .+)"#), has(t, #"\b(what|which|when|date)\b"#), let n = Int(m[1]) {
            let back = m[3].lowercased().hasPrefix("ago") || m[3].lowercased().hasPrefix("before"), rest = m[3].replacingOccurrences(of: #"^(after|before)\s+"#, with: "", options: [.regularExpression, .caseInsensitive])
            let from = has(m[3], #"^(from|ago)"#) ? today : date(rest, now, cal, past: true)
            let c: Calendar.Component = m[2].lowercased() == "day" ? .day : m[2].lowercased() == "week" ? .weekOfYear : m[2].lowercased() == "month" ? .month : .year
            if let from, let d = cal.date(byAdding: c, value: back ? -n : n, to: from) { return made(t, long(d, cal), ["\(n) \(m[2].lowercased())\(n == 1 ? "" : "s") \(back ? "before" : "after") \(long(from, cal))."]) }
        }
        return nil
    }

    // MARK: money

    private static func loan(_ t: String) -> A? {
        guard has(t, #"\b(loan|mortgage|borrow|financ\w+|payment)\b"#), let r = find(t, #"(\d+(?:\.\d+)?)\s?(?:%|percent)"#), let rate = Double(r[1]), rate < 60, let y = find(t, #"(\d+(?:\.\d+)?)[ -]?(year|yr|month|mo)s?\b"#), let n = Double(y[1]),
              let c = find(t.replacingOccurrences(of: r[0], with: " ").replacingOccurrences(of: y[0], with: " "), cash), let p = amount(c[0]), p >= 100 else { return nil }
        let months = (y[2].lowercased().hasPrefix("y") ? n * 12 : n).rounded(); guard months >= 1, months <= 600 else { return nil }
        let i = rate / 1200, pay = i == 0 ? p / months : p * i / (1 - pow(1 + i, -months)), paid = pay * months
        return made(t, "\(money((pay * 100).rounded() / 100, like: c[0])) a month", ["\(money(p, like: c[0])) at \(QuickAnswer.fmt(rate)) % a year, paid back over \(Int(months)) months.", "You pay \(money((paid * 100).rounded() / 100, like: c[0])) in all; \(money(((paid - p) * 100).rounded() / 100, like: c[0])) of that is interest."],
                    more: "Ask for the total with every fee in it (the APR), and compare that number between lenders.", follow: ["What if I pay it back faster?"], caution: "The sum, not financial advice. Fees and insurance aren't in it.")
    }
    private static func saving(_ t: String, _ now: Date, _ cal: Calendar) -> A? {
        guard has(t, #"\b(save|saving|put aside|set aside)\b"#), !has(t, #"\b(save|saving)s? (time|space|battery|a file)\b"#), let c = find(t, cash + #"(?![\w%]*\s*(?:months?|weeks?|years?))"#), let goal = amount(c[0]), goal >= 10 else { return nil }
        var months: Double?, when = ""
        let rest = t.replacingOccurrences(of: c[0], with: " ")
        if let m = find(rest, #"(\d{1,3}) (month|week|year)s?"#), let n = Double(m[1]) { months = m[2].lowercased() == "week" ? n / 4.345 : m[2].lowercased() == "year" ? n * 12 : n; when = "over " + m[0].lowercased() }
        else if let m = find(rest, #"\b(?:by|before|until) (.+)"#) {
            let s = m[1], d = date(s, now, cal) ?? date(s + " 1", now, cal)
            if let d, d > now { months = Double(cal.dateComponents([.day], from: now, to: d).day ?? 0) / 30.44; when = "until \(long(d, cal))" }
        }
        guard let months, months > 0.2 else { return nil }
        let perWeek = goal / (months * 4.345)
        return made(t, months >= 1.5 ? "\(money((goal / months).rounded(.up), like: c[0])) a month" : "\(money(perWeek.rounded(.up), like: c[0])) a week",
                    ["\(money(goal, like: c[0])) \(when).", "That's \(money(perWeek.rounded(.up), like: c[0])) a week, or \(money((perWeek / 7 * 100).rounded(.up) / 100, like: c[0])) a day.", "Rounded up, without any interest."],
                    more: "Move it to a separate account on payday, before anything else is spent.", follow: ["Where can I cut to find that much?"])
    }
    private static func rentOrBuy(_ t: String) -> A? {
        guard let m = find(t, #"(rent|lease|subscri\w+|pay)\w*[^.?]{0,40}?("# + cash + #")\s*(?:a|per|/|each|every)\s*(month|week|year|mo\b)"#), let b = find(t, #"\b(buy|own|purchase)\w*[^.?]{0,40}?("# + cash + #")(?!\s*(?:a|per|/|each|every)\s*(?:month|week|year))"#),
              let r = amount(m[2]), let price = amount(b[2]), r > 0, price > r else { return nil }
        let monthly = m[3].lowercased() == "week" ? r * 4.345 : m[3].lowercased() == "year" ? r / 12 : r, even = price / monthly
        let how = even < 24 ? "\(Int(even.rounded(.up))) months" : "\(QuickAnswer.fmt(even / 12, max: 1)) years"
        var lines = ["\(money(price, like: b[2])) divided by \(money((monthly * 100).rounded() / 100, like: m[2])) a month."]
        if let y = find(t.replacingOccurrences(of: m[0], with: " ").replacingOccurrences(of: b[0], with: " "), #"(\d{1,2}) (year|month)s?"#), let n = Double(y[1]) {
            let mo = y[2].lowercased() == "year" ? n * 12 : n; lines.append("Over \(y[0].lowercased()): \(money((monthly * mo).rounded(), like: m[2])) paid monthly, \(money(price, like: b[2])) bought.")
        }
        lines.append("Not counted: repairs, insurance, and what you'd get when you sell it.")
        return A(kind: .decision, understood: "You're weighing paying monthly against buying.", headline: "Buying pays off after \(how)", sections: [.init(title: "How it's worked out", bullets: lines)],
                 recommendation: "If you'll surely use it longer than \(how), buying costs less. If you're not sure, paying monthly keeps you free to stop.", caution: "General guidance, not financial advice.")
    }
    private static func sums(_ t: String) -> A? {
        guard let q = QuickAnswer.answer(t) else { return nil }
        return made(t, q.line, q.detail.map { [$0] } ?? [])
    }

    // MARK: answered on every phone

    static func ready(_ raw: String, kind: ThinkBrain.Kind) -> A? {
        switch kind { case .message: return message(raw); case .prep: return prep(raw); case .estimate: return estimate(raw); default: return nil }
    }

    private struct Note { let when: String, name: String, short: String, warm: String, firm: String }
    private static let notes: [Note] = [
        .init(when: #"\b(sick|ill|unwell|not feeling well|day off|call(ing)? in)\b"#, name: "Not coming in today", short: "Hi [name], I'm unwell and won't be in today. I'll let you know about tomorrow by [time].", warm: "Hi [name], I'm sorry for the short notice. I'm not well and need to rest today. [Colleague] can help with anything urgent. I'll write this evening about tomorrow.", firm: "Hello [name], I am ill and unable to work today, [date]. I will confirm tomorrow's attendance by [time]."),
        .init(when: #"\b(resign|quit|notice|leaving my job)\b"#, name: "Handing in your notice", short: "Dear [name], I'm resigning from my position as [job]. My last day will be [date].", warm: "Dear [name], I've decided to move on, and my last day will be [date]. Thank you for everything I've learned here. I'll gladly help hand over my work.", firm: "Dear [name], please accept this as formal notice of my resignation as [job], effective [date], as required by my contract."),
        .init(when: #"\b(apolog|sorry|forgive)\w*"#, name: "Saying sorry", short: "I'm sorry I [what you did]. That wasn't fair to you, and I'll [what you'll change].", warm: "I've been thinking about [what happened]. I'm sorry I [what you did]. I can see it hurt you. You matter to me, and I want to put it right. Can we talk?", firm: "I apologise for [what happened]. It was my mistake. I have [what you've done to fix it], and it won't happen again."),
        .init(when: #"\b(refund|money back|complain\w*|broken|faulty|never arrived|wrong item)\b"#, name: "Asking for your money back", short: "Hello, my order [number] arrived [what's wrong]. Please refund [amount] to the card I paid with.", warm: "Hello, I was looking forward to this, but order [number] arrived [what's wrong]. Photos are attached. Could you refund [amount], please? Thank you for your help.", firm: "Order [number], [date]: the item is [what's wrong]. I am asking for a full refund of [amount] within 14 days. Please confirm in writing."),
        .init(when: #"\b(landlord|repair|heating|leak|deposit)\b"#, name: "Writing to your landlord", short: "Hi [name], the [what] at [address] has been broken since [date]. When can someone come and fix it?", warm: "Hi [name], I hope you're well. The [what] stopped working on [date], and it's hard without it. I'm home [days]. Could you send someone this week? Photos attached.", firm: "Dear [name], I reported that the [what] at [address] is broken on [date]. Please have it repaired by [date] and confirm the appointment in writing."),
        .init(when: #"\b(say no|decline|turn down|can'?t (come|make it)|cancel\w*|not coming)\b"#, name: "Saying no", short: "Thanks for asking! I can't make it this time.", warm: "Thank you so much for thinking of me. I can't this time, but I'd love to see you soon. How about [day]?", firm: "Thank you for the invitation. I won't be able to take this on."),
        .init(when: #"\b(raise|pay rise|more money|promotion|salary)\b"#, name: "Asking for more pay", short: "Hi [name], could we meet this week to talk about my pay?", warm: "Hi [name], I've enjoyed taking on [new work] this year. Could we find 20 minutes to talk about my role and pay?", firm: "Hi [name], since [date] I have [result, with a number]. I'd like to discuss raising my salary to [amount]. When could we meet?"),
        .init(when: #"\b(owe|owes|pay me back|lent|borrowed|invoice|overdue|unpaid)\b"#, name: "Asking for money you're owed", short: "Hi [name], could you send me the [amount] from [when] this week?", warm: "Hi [name], hope all's well! A small reminder about the [amount] from [when]. Whenever suits you this week is fine.", firm: "Hello [name], [amount] has been due since [date]. Please pay it by [date]. If something is in the way, tell me today."),
        .init(when: #"\b(thank|thanks|grateful)\b"#, name: "Saying thank you", short: "Thank you for [what]. It really helped.", warm: "I keep thinking about [what you did]. It meant a lot to me, because [why]. Thank you.", firm: "Thank you for your help with [what]. I appreciate your time."),
        .init(when: #"\b(condolence|passed away|died|loss|funeral)\b"#, name: "When someone has died", short: "I'm so sorry about [name]. I'm thinking of you.", warm: "I'm so sorry about [name]. I'll always remember [something about them]. You don't need to answer. I'll bring dinner on [day], if that's all right.", firm: "Please accept my deepest sympathy on the death of [name]."),
    ]
    private static func message(_ t: String) -> A? {
        guard has(t, #"^\s*(please\s+)?(help me\s+)?(write|draft|reply|respond|word|text|email|tell)\b"#), let n = notes.first(where: { has(t, $0.when) }) else { return nil }
        return A(kind: .message, understood: "You want to write: \(n.name.lowercased()).", headline: n.name, sections: [.init(title: "Before you send it", bullets: ["Fill in the words in [brackets].", "One thing in one message. The rest can wait."])], rewrite: n.warm,
                 followUps: [], variants: [.init(label: "Short", text: n.short), .init(label: "Warm", text: n.warm), .init(label: "Firm", text: n.firm)])
    }

    private static let preps: [(when: String, name: String, bring: [String], before: [String], tip: String)] = [
        (#"\binterview\b"#, "a job interview", ["Two printed copies of your CV", "The job advert, with the three things they stress marked", "Three questions of your own", "The address or link, and a phone number in case"], ["Find out who you'll meet and what the company sells", "Practise out loud: why this job, a hard thing you solved, a mistake and what you learned", "Lay out your clothes and test the camera or the route"], "Prepare three short true stories with a result. They answer most questions."),
        (#"\b(doctor|appointment|check-?up|specialist|hospital visit)\b"#, "a doctor's visit", ["Your medicines, or photos of the boxes with the doses", "Your insurance card and ID", "When it started, how often, what makes it better or worse", "Your three questions, the most important first"], ["Write down how you've been each day until then", "Ask if you should come without eating", "Ask someone to come along if it's a hard one"], "Say your main worry in the first minute. Repeat back what you heard at the end."),
        (#"\b(surgery|operation|procedure)\b"#, "an operation", ["ID, insurance card, the hospital's letter", "The list of your medicines and allergies", "Loose clothes, slippers, a long charging cable", "Someone's number who can be called"], ["Ask exactly when to stop eating and drinking, and which medicines to take or leave", "Arrange who drives you home and who stays the first night", "Make the bed, cook ahead, put what you need within reach"], "Follow the hospital's own instructions first; call them about anything unclear."),
        (#"\b(exam|test|finals)\b"#, "an exam", ["ID and your exam letter", "Two pens, and a calculator if it's allowed", "Water and a watch"], ["Do one old paper against the clock", "Write each topic on one page, from memory, then check it", "Sleep. A tired hour late at night costs more than it gives"], "Do the questions you can first, then go back."),
        (#"\b(trip|travel|flight|flying|vacation|holiday|packing)\b"#, "a trip", ["Passport or ID, tickets, a card and some cash", "Medicines in the hand luggage, with the prescription", "Chargers and an adapter", "One warm layer, even in summer"], ["Check in online and save the ticket on your phone", "Check the passport's end date: many countries want six months", "Tell the bank, and turn off the water at home"], "Pack, then take out a third."),
        (#"\b(first day|new job|new school)\b"#, "a first day", ["The letter or email that says where and when", "ID and your bank details", "A notebook for names", "Lunch, in case there's nowhere to buy it"], ["Do the journey once at the same time of day", "Lay out your clothes", "Find the name of the person to ask for"], "Write down three names on the first day. Ask questions early, while it's expected."),
        (#"\b(moving|move house|moving day)\b"#, "moving house", ["Keys, papers, medicines and chargers in a bag that stays with you", "Tape, a marker, bin bags, toilet paper", "Bedding in the last box in, first box out"], ["Change your address: bank, work, post, insurance", "Read the meters in both homes and photograph them", "Write the room on two sides of each box"], "Make the beds first. Everything else can wait until tomorrow."),
        (#"\b(baby|birth|due date)\b"#, "the baby", ["ID, insurance card, your notes", "Loose clothes, a long charging cable, snacks", "For the baby: two sets of clothes, a hat, a blanket, nappies", "The car seat, fitted before the day"], ["Save the hospital's number, and ask when to call", "Decide who looks after children and pets", "Pack the bag by week 36"], "Ask your midwife or doctor which signs mean: come now."),
    ]
    private static func prep(_ t: String) -> A? {
        guard let p = preps.first(where: { has(t, $0.when) }) else { return nil }
        return A(kind: .prep, understood: "You're getting ready for \(p.name).", headline: "Ready for \(p.name)", sections: [.init(title: "Take with you", bullets: p.bring)], steps: p.before.map { .init(text: $0, minutes: nil) }, recommendation: p.tip, followUps: ["What do people forget?"])
    }

    private static let times: [(String, String, String, String)] = [
        (#"\bpaint\w* (a |the |my )?(room|bedroom|living room|wall)"#, "A day, over two", "Two coats: about 1 hour of taping, 2 to 3 hours for each coat, 4 hours of drying in between.", "Do the ceiling first and open the window."),
        (#"\bassembl\w*|\bikea|\bflat ?pack|\bput together\b"#, "1 to 3 hours", "A bedside table takes about 45 minutes, a chest of drawers 2 hours, a wardrobe an afternoon for two people.", "Lay out and count every piece first."),
        (#"\bclean\w* (the |my |a )?(house|flat|apartment|home)"#, "2 to 4 hours", "About 30 to 45 minutes for each room, and an hour for the kitchen.", "Top to bottom, floors last."),
        (#"\b(mow|cut)\w* (the |my )?(lawn|grass)"#, "30 to 60 minutes", "For a garden of 200 to 400 square metres with an ordinary mower.", "Not when it's wet."),
        (#"\bpack\w* (up )?(the |my |a )?(house|flat|apartment|home)|\bmov(e|ing) (house|home)"#, "3 to 5 days of packing", "Roughly a day for each room, and the kitchen takes longest.", "Start with what you won't need this month."),
        (#"\blearn\w* (to )?(drive|driving)"#, "2 to 4 months", "Most people need 30 to 50 hours behind the wheel, at two or three hours a week.", "Little and often beats long lessons."),
        (#"\b(lose|losing) (\d+ )?(kg|kilos?|pounds?|lbs?|weight)"#, "It depends, and slowly is what lasts", "Health services commonly name about 0.5 to 1 kg (1 to 2 pounds) a week as a steady pace.", "Ask your doctor what's right for you before you start."),
        (#"\b(write|writing) (a |my |an )?(essay|paper|report)"#, "About 4 hours for 1,000 words", "1 hour to read and plan, 2 hours to write, 1 hour to correct after a break.", "Write badly first. Correct tomorrow."),
        (#"\b(do|doing|file|filing) (my |the )?tax(es)?"#, "2 to 4 hours", "Mostly finding the papers. With them all in one folder, a simple return takes about an hour.", "Gather first, fill in later."),
    ]
    private static func estimate(_ t: String) -> A? {
        guard let e = times.first(where: { has(t, $0.0) }) else { return nil }
        return A(kind: .estimate, understood: "You asked: \u{201C}\(t.prefix(160))\u{201D}", headline: e.1, sections: [.init(title: "Why", bullets: [e.2, "A usual range, not a promise. Add half again if it's your first time."])], recommendation: e.3)
    }
}

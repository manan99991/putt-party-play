import Foundation

/// Who a message says to call or write to, looked at on the phone: nothing is looked up, so it says what can be seen from the number or the
/// address itself, and no more.
extension ScamAnalyzer {
    struct Sender: Identifiable, Equatable { var id: String { value }; let value: String; let isEmail: Bool; let note: String; let bad: Bool }

    static let freeMail: Set<String> = ["gmail.com", "googlemail.com", "outlook.com", "hotmail.com", "live.com", "msn.com", "yahoo.com", "ymail.com", "aol.com", "icloud.com", "me.com", "proton.me", "protonmail.com", "gmx.com", "gmx.net", "gmx.de", "web.de", "mail.com", "mail.ru", "yandex.com", "yandex.ru", "zohomail.com", "tutanota.com", "libero.it", "orange.fr", "wanadoo.fr", "uol.com.br", "qq.com", "163.com", "yahoo.co.uk", "yahoo.co.in", "yahoo.co.jp"]
    private static let twoPart: Set<String> = ["co.uk", "org.uk", "gov.uk", "ac.uk", "com.au", "gov.au", "com.br", "co.in", "gov.in", "co.jp", "com.mx", "co.nz", "co.za", "com.cn", "com.tr", "com.sg", "com.ar"]
    /// amazon.co.uk from mail.amazon.co.uk.
    static func owner(_ host: String) -> String {
        let l = host.lowercased().split(separator: ".").map(String.init), two = l.suffix(2).joined(separator: ".")
        return twoPart.contains(two) ? l.suffix(3).joined(separator: ".") : two
    }
    /// Calling codes of countries, for "this number is in …".
    private static let codes: [String: String] = ["7": "RU", "20": "EG", "27": "ZA", "30": "GR", "31": "NL", "32": "BE", "33": "FR", "34": "ES", "36": "HU", "39": "IT", "40": "RO", "41": "CH", "43": "AT", "44": "GB", "45": "DK", "46": "SE", "47": "NO", "48": "PL", "49": "DE",
        "51": "PE", "52": "MX", "53": "CU", "54": "AR", "55": "BR", "56": "CL", "57": "CO", "58": "VE", "60": "MY", "61": "AU", "62": "ID", "63": "PH", "64": "NZ", "65": "SG", "66": "TH", "81": "JP", "82": "KR", "84": "VN", "86": "CN", "90": "TR", "91": "IN", "92": "PK", "94": "LK", "95": "MM", "98": "IR",
        "212": "MA", "216": "TN", "221": "SN", "225": "CI", "229": "BJ", "233": "GH", "234": "NG", "237": "CM", "254": "KE", "255": "TZ", "256": "UG", "351": "PT", "353": "IE", "355": "AL", "358": "FI", "359": "BG", "370": "LT", "371": "LV", "372": "EE", "380": "UA", "381": "RS", "385": "HR", "420": "CZ", "421": "SK", "852": "HK", "855": "KH", "856": "LA", "880": "BD", "886": "TW", "961": "LB", "962": "JO", "966": "SA", "971": "AE", "972": "IL", "974": "QA", "977": "NP", "994": "AZ", "995": "GE", "998": "UZ"]
    /// Look like a US number, but the call goes to another country and is charged as one.
    private static let island: Set<String> = ["232", "264", "268", "284", "345", "441", "473", "649", "658", "664", "721", "758", "767", "784", "809", "829", "849", "868", "869", "876"]

    /// `claims`: the message speaks for a company or an office and wants something.
    static func senders(in text: String, claims: Bool, region: String = Locale.current.region?.identifier ?? "US") -> [Sender] {
        var out: [Sender] = []
        let ns = text as NSString, all = NSRange(location: 0, length: ns.length)
        if let r = try? NSRegularExpression(pattern: #"[A-Z0-9._%+-]+@([A-Z0-9-]+(?:\.[A-Z0-9-]+)+)"#, options: .caseInsensitive) {
            for m in r.matches(in: text, range: all) {
                let v = ns.substring(with: m.range).lowercased(), own = owner(ns.substring(with: m.range(at: 1)))
                guard !out.contains(where: { $0.value == v }) else { continue }
                if freeMail.contains(own) { out.append(Sender(value: v, isEmail: true, note: claims ? L("A free address anyone can make. A company or an office writes from its own.") : L("A free address anyone can make. Be sure you know who it is."), bad: claims)) }
                else if legitDomains.contains(own) { out.append(Sender(value: v, isEmail: true, note: LF("%@ is their real address. A sender can still be faked, so open their app yourself.", own), bad: false)) }
                else if let b = trustedBrands.first(where: { b in own.split(separator: ".")[0].split(separator: "-").contains { $0 == b } || own.split(separator: ".")[0].hasPrefix(b) && b.count > 4 }), own.split(separator: ".")[0] != b { out.append(Sender(value: v, isEmail: true, note: LF("Made to look like %@, but the address belongs to %@.", b.capitalized, own), bad: true)) }
                else { out.append(Sender(value: v, isEmail: true, note: LF("The address belongs to %@. Is that the company's own site?", own), bad: false)) }
            }
        }
        if let d = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.phoneNumber.rawValue) {
            for m in d.matches(in: text, range: all) {
                guard let p = m.phoneNumber else { continue }
                let digits = p.filter(\.isNumber), plus = p.trimmingCharacters(in: .whitespaces).hasPrefix("+")
                guard digits.count >= 7, digits.count <= 15, !out.contains(where: { $0.value.filter(\.isNumber) == digits }) else { continue }
                let us = ["US", "CA"].contains(region), nanp = (plus && digits.hasPrefix("1") && digits.count == 11) || (!plus && us && (digits.count == 10 || digits.count == 11 && digits.hasPrefix("1")))
                let area = nanp ? String(digits.suffix(10).prefix(3)) : ""
                func add(_ n: String, _ bad: Bool) { out.append(Sender(value: p, isEmail: false, note: n, bad: bad)) }
                if area == "900" || (region == "GB" && (digits.hasPrefix("09") || digits.hasPrefix("070") || digits.hasPrefix("4470") || digits.hasPrefix("449"))) { add(L("Calling this number costs extra."), true) }
                else if island.contains(area) { add(L("Looks like a US number, but it's abroad, and calling it can cost a lot."), true) }
                else if plus, !nanp, let c = [3, 2, 1].lazy.compactMap({ codes[String(digits.prefix($0))] }).first, c != region { add(LF("A number in %@.", Locale.current.localizedString(forRegionCode: c) ?? c) + (claims ? " " + L("Would they really write from there?") : ""), claims) }
                else { add(L("Look up the number on your card or their own site before you call."), false) }
            }
        }
        return Array(out.prefix(8))
    }

    /// Screenshots of one talk, in order, as one text: lines at the end of one that are at the start of the next are there once. Pure.
    static func joined(_ shots: [[String]]) -> String {
        func key(_ s: String) -> String { s.lowercased().filter { $0.isLetter || $0.isNumber } }
        var out: [String] = []
        for s in shots {
            let new = s.filter { !key($0).isEmpty }
            guard !new.isEmpty else { continue }
            var same = 0
            for n in stride(from: min(out.count, new.count), to: 0, by: -1) where zip(out.suffix(n), new.prefix(n)).allSatisfy({ key($0) == key($1) }) { same = n; break }
            // One short line ("OK") at the seam isn't an overlap.
            if same == 1, key(new[0]).count < 8 { same = 0 }
            out += new.dropFirst(same)
        }
        return out.joined(separator: "\n")
    }

    /// It already happened: what to do now, first things first. General steps, not legal advice.
    enum Already: String, CaseIterable, Identifiable {
        case card, transfer, giftCard, crypto, code, identity, app, link
        var id: String { rawValue }
        var title: String {
            switch self {
            case .card: return "Gave my card"; case .transfer: return "Sent money"; case .giftCard: return "Bought gift cards"; case .crypto: return "Sent crypto"
            case .code: return "Gave a code or password"; case .identity: return "Gave my ID details"; case .app: return "Installed an app"; case .link: return "Only tapped the link"
            }
        }
        var steps: [String] {
            switch self {
            case .card: return ["Call the number on the back of your card now. Ask them to block it and send a new one.", "Ask to dispute any charge you didn't make.", "Look at the card's charges every day for the next weeks."]
            case .transfer: return ["Call your bank or open the payment app's help now. Say it was fraud and ask them to stop or recall it. The first hours matter most.", "Write down the time, the amount and who it went to.", "Don't send more to \"get it back\". That is the next step of the scam."]
            case .giftCard: return ["Call the gift card company right away and say the card was used in a scam. Unused money can sometimes be frozen.", "Keep the card and the receipt.", "Tell the shop where you bought it."]
            case .crypto: return ["Tell the exchange you sent it from. Give them the address and the transaction number.", "Expect messages from people who \"recover\" crypto for a fee. They are scams too."]
            case .code: return ["Change that password now, in the real app or site, not through the message.", "Change it everywhere else you use the same one.", "Turn on two-step sign-in, and sign out all other devices.", "If it was your bank's code, call the bank on the number on your card."]
            case .identity: return ["Freeze your credit, or ask for a fraud alert, with the credit bureaus in your country.", "Watch for accounts or loans you didn't open.", "If it was a passport, licence or tax number, tell the office that issued it."]
            case .app: return ["Turn on Airplane Mode, then delete the app.", "In Settings › General › VPN & Device Management, remove anything you didn't put there.", "From another device, change the passwords of your bank and email.", "Call your bank if they saw your screen while you were in its app."]
            case .link: return ["Close the page. Tapping a link alone rarely does harm on an iPhone that's up to date.", "If you typed anything in, choose that above too.", "Update your iPhone in Settings › General › Software Update."]
            }
        }
    }
    static func after(_ happened: [Already]) -> [String] {
        var out: [String] = []
        for a in Already.allCases where happened.contains(a) { for s in a.steps where !out.contains(s) { out.append(s) } }
        return out.isEmpty ? [] : out + ["Keep the messages and take screenshots before you block the sender.", "Report it to the police or your country's fraud office. Your bank may ask for the report."]
    }
}

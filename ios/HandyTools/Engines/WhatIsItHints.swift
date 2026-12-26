import Foundation

/// Clues from outside the picture, and what this person has taught the page (26 Dec, approved by Manan).
/// Neither ever makes an answer "sure": they only change which guesses come first, so the two buttons under an unsure answer
/// are the right two more often. Nothing here leaves the phone; what was taught is a few counts in the app's own settings,
/// cleared with `WhatIsItHints.forget()`.
enum WhatIsItHints {
    typealias Subject = WhatIsIt.Subject

    /// Words in a file's own name that say what it is ("Receipt_0412.jpg", "boarding-pass.pdf", "Rx label.png").
    static let named: [(String, Subject)] = [
        ("receipt", .receipt), ("quittung", .receipt), ("recibo", .receipt), ("ticket de caisse", .receipt), ("kassenbon", .receipt), ("scontrino", .receipt),
        ("invoice", .invoice), ("rechnung", .invoice), ("factura", .invoice), ("facture", .invoice), ("fattura", .invoice),
        ("statement", .statement), ("bill", .bill),
        ("boarding", .ticket), ("ticket", .ticket), ("billet", .ticket), ("eticket", .ticket), ("e-ticket", .ticket), ("pass", .ticket),
        ("menu", .menu), ("carta", .menu), ("speisekarte", .menu),
        ("rx", .medicineLabel), ("prescription", .medicineLabel), ("medicine", .medicineLabel), ("pill", .medicineLabel),
        ("business card", .businessCard), ("businesscard", .businessCard), ("visiting card", .businessCard), ("vcard", .businessCard),
        ("contract", .contract), ("agreement", .contract), ("lease", .contract), ("vertrag", .contract), ("contrato", .contract),
        ("resume", .cv), ("résumé", .cv), ("cv", .cv), ("lebenslauf", .cv),
        ("form", .form), ("application", .form), ("passport", .id), ("licence", .id), ("license", .id), ("recipe", .recipe), ("homework", .homework),
        ("whiteboard", .whiteboard), ("timetable", .timetable), ("schedule", .timetable), ("parking", .parkingSign), ("price", .priceTag),
    ]

    /// What the name says, or nil. Camera and phone names ("IMG_2041", "Screenshot 2026-…", "PXL_…") say nothing.
    static func fromName(_ name: String?) -> Subject? {
        guard var n = name?.lowercased(), !n.isEmpty else { return nil }
        if let dot = n.lastIndex(of: ".") { n = String(n[..<dot]) }
        n = n.replacingOccurrences(of: "_", with: " ").replacingOccurrences(of: "-", with: " ")
        let words = " " + n + " "
        return named.first { words.contains(" " + $0.0 + " ") || (($0.0.count >= 6) && words.contains($0.0)) }?.1
    }

    /// The likeliest kind after the clues: the name first, then what this person taught when the page guessed this way before.
    /// `taught` holds "was>now" counts ("poster>ticket": 3).
    static func apply(_ a: inout WhatIsIt.Answer, name: String?, taught: [String: Int]) {
        guard !a.sure, let top = a.subject ?? a.likely.first else { return }
        var pick: Subject?
        if let n = fromName(name), a.likely.prefix(4).contains(n) || a.maybe.contains(n) { pick = n }
        if pick == nil {
            // Corrected from this guess at least twice, never the other way: the taught answer goes first.
            let mine = taught.compactMap { k, v -> (Subject, Int)? in
                let p = k.split(separator: ">").map(String.init); guard p.count == 2, p[0] == top.rawValue, let s = Subject(rawValue: p[1]), v >= 2 else { return nil }
                return (taught["\(s.rawValue)>\(top.rawValue)"] ?? 0) == 0 ? (s, v) : nil
            }.max { $0.1 < $1.1 }
            if let m = mine, a.likely.prefix(4).contains(m.0) || a.maybe.contains(m.0) { pick = m.0 }
        }
        guard let p = pick else { return }
        a.maybe = Array(([p] + ([top] + a.maybe).filter { $0 != p }).prefix(2))
        a.likely = [p] + a.likely.filter { $0 != p }
        a.subject = p
    }

    static let key = "whatisit.corrected"
    static func taught() -> [String: Int] { UserDefaults.standard.dictionary(forKey: key) as? [String: Int] ?? [:] }
    static func learned(_ now: Subject, was: Subject?) {
        guard now != was else { return }
        var d = taught(); d["\(was?.rawValue ?? "none")>\(now.rawValue)", default: 0] += 1
        UserDefaults.standard.set(d, forKey: key)
    }
    static func forget() { UserDefaults.standard.removeObject(forKey: key) }
    static var hasTaught: Bool { !taught().isEmpty }
}

/// Where a picture came from, from its own hidden details (26 Dec). Location fields are never read.
enum PictureOrigin: String, Sendable {
    case camera, screenshot, other
    /// `p` is the image's property dictionary (ImageIO keys as strings, so this also builds where ImageIO doesn't exist).
    static func of(_ p: [String: Any], png: Bool) -> PictureOrigin {
        let exif = p["{Exif}"] as? [String: Any] ?? [:], tiff = p["{TIFF}"] as? [String: Any] ?? [:]
        if let c = exif["UserComment"] as? String, c.lowercased().contains("screenshot") { return .screenshot }
        if tiff["Make"] != nil || exif["LensModel"] != nil || exif["ExposureTime"] != nil || exif["FNumber"] != nil { return .camera }
        if png, exif.isEmpty, tiff["Make"] == nil { return .other }
        return .other
    }
}

import SwiftUI

/// Three short flows the page needs that no ready-made one is: words straight into the calendar, a spreadsheet or the expenses.
enum OwnFlows {
    static let all: [Chain] = [
        Chain(id: "own-text-event", name: "Add to calendar", steps: [ChainStep(block: .calendarEvent)]),
        Chain(id: "own-text-table", name: "Put it in a spreadsheet", steps: [ChainStep(block: .makeTable)]),
        Chain(id: "own-text-expense", name: "Add to expenses", steps: [ChainStep(block: .expenseRow)])]
}

/// The picture and colour of a job, the same on the page, in the answer to "Tell me" and in the Share sheet.
enum OptionLook {
    @MainActor static func of(_ o: Guide.Option, kind: ChainKind) -> (String, Color) {
        switch o {
        case .tool(let id): return (TOOLS.first { $0.id == id }?.icon ?? "wrench.and.screwdriver.fill", ToolIconBadge.tint(for: id))
        case .chain(let c): let b = Guide.keyBlock(c, kind: kind); return (b.icon, b.tint)
        case .voices: return ("waveform.and.person.filled", Color(hex: 0x8B5CF6))
        }
    }
}

/// "Every time I …": the sentence goes to Home's box, where helpers are built.
@MainActor enum BuildThis { static var words: String? }
extension Notification.Name { static let buildThis = Notification.Name("handytools.buildThis") }

/// The page's jobs for one thing: what WhatIsItJobs names, less what this phone or this page can't do, never the same name twice.
@MainActor enum PageJobs {
    /// The option a name stands for, or nil when it isn't here for this thing.
    static func option(_ id: String, _ p: ChainPayload, mine: [Chain] = []) -> Guide.Option? {
        if id == "voices" { return p.kind == .audio ? .voices : nil }
        if id.hasPrefix("tool-") { let t = String(id.dropFirst(5)); return TOOLS.contains { $0.id == t } && ToolHandoff.takes(t, p) ? .tool(t) : nil }
        guard id.hasPrefix("chain-") else { return nil }
        let c = String(id.dropFirst(6)), k: ChainKind = p.kind == .photoFile ? .image : p.kind
        return (OwnFlows.all + mine + ChainTemplates.all).first { $0.id == c && $0.problem(starting: k) == nil && $0.unavailable == nil }.map { .chain($0) }
    }
    static func wordy(_ a: WhatIsIt.Answer) -> Bool {
        switch a.type {
        case .pdf: return a.state == .fine
        case .photo: return a.subject.map { [.letter, .contract, .cv, .bookPage, .recipe, .homework, .handwriting, .writing].contains($0) } ?? false
        case .text, .word: return a.subject.map { ![.phone, .webLink, .trackingNumber, .address, .code].contains($0) } ?? true
        default: return false
        }
    }
    /// Four to six, best first. `word`: with "Turn into Word", which no tool of its own does.
    static func list(_ a: WhatIsIt.Answer, _ p: ChainPayload, mine: [Chain] = [], word: Bool = true) -> [(id: String, title: String)] {
        var seen = Set<String>(), out: [(id: String, title: String)] = []
        for id in WhatIsItJobs.jobs(a) where option(id, p, mine: mine) != nil { let t = WhatIsItJobs.title(id, a); if !t.isEmpty, seen.insert(t).inserted { out.append((id, t)) } }
        if word, wordy(a) { out.insert(("word", "Turn into Word"), at: min(3, out.count)) }
        // Never a bare page: what every thing of this type can do fills it up to four.
        for id in all(a, p, mine: mine) where out.count < 4 { let t = WhatIsItJobs.title(id, a); if !t.isEmpty, seen.insert(t).inserted { out.append((id, t)) } }
        return Array(out.prefix(6))
    }
    /// Every job this thing can go to: the ones that fit, then all the rest. Nothing missing, nothing twice.
    static func all(_ a: WhatIsIt.Answer, _ p: ChainPayload, mine: [Chain] = []) -> [String] {
        let k: ChainKind = p.kind == .photoFile ? .image : p.kind, text: String? = { if case .text(let t) = p { return t }; return nil }()
        return WhatIsItJobs.once(WhatIsItJobs.jobs(a).filter { option($0, p, mine: mine) != nil } + ([.pdf, .image, .text].contains(k) ? ["word"] : [])
            + ToolHandoff.tools(for: p.kind).filter { t in t != "fileviewer" && TOOLS.contains { $0.id == t } }.map { "tool-" + $0 } + ChainStore.offers(for: k, mine: mine, last: nil, text: text).map { "chain-" + $0.id })
    }

    /// What the card says of several photos. Only what was counted: "5 receipts", "4 receipts, 1 other photo"; until then just how many there are.
    static func together(_ n: Int, receipts k: Int, reading: Bool, looked: Int, twice: Int = 0, answer a: WhatIsIt.Answer?, settled: Bool) -> String {
        if !reading, k > 0 {
            let others = looked - k - twice       // the same receipt photographed twice isn't another photo
            let first = LF(k == 1 ? "%d receipt" : "%d receipts", k)
            if looked < n { return first + ", " + LF("%1$d of %2$d looked at", looked, n) }
            return others <= 0 ? first : first + ", " + LF(others == 1 ? "%d other photo" : "%d other photos", others)
        }
        if settled, let a, a.sure, !a.marks.contains(.mixed) {
            if a.marks.contains(.samePaper) { return L("These look like pages of one paper") }
            if a.subject == .menu { return L("These look like pages of a menu") }
            if a.subject == .businessCard { return L("These look like business cards") }
        }
        return LF("%d photos", n)
    }
}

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

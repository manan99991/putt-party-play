import SwiftUI

/// Under each step in the editor: when it runs ("Always", "Only if it's over 2 MB") and, where it can, on every page or line.
struct StepRuleRow: View {
    @Binding var step: ChainStep
    let given: ChainKind
    @State private var typed = ""

    private struct Choice: Identifiable { let test: StepRule.Test; let not: Bool; let name: String; var id: String { test.rawValue + (not ? "-" : "+") } }
    private var choices: [Choice] {
        StepRule.tests(for: given).flatMap { t -> [Choice] in
            switch t {
            case .says: return [.init(test: t, not: false, name: "Only if it says…"), .init(test: t, not: true, name: "Unless it says…")]
            case .overMB: return [.init(test: t, not: false, name: "Only if it's over a size"), .init(test: t, not: true, name: "Only if it's under a size")]
            case .overPages: return [.init(test: t, not: false, name: "Only if it has more pages than…")]
            case .overWords: return [.init(test: t, not: false, name: "Only if it's long"), .init(test: t, not: true, name: "Only if it's short")]
            case .overSeconds: return [.init(test: t, not: false, name: "Only if it's longer than…"), .init(test: t, not: true, name: "Only if it's shorter than…")]
            case .tall: return [.init(test: t, not: false, name: "Only if it's tall"), .init(test: t, not: true, name: "Only if it's wide")]
            }
        }
    }
    private func pick(_ c: Choice) {
        let n = StepRule.start(c.test)
        step.only = StepRule(test: c.test, value: n > 0 ? Amount.typed(n) : "", not: c.not ? true : nil)
        typed = step.only?.value ?? ""
        HandyHaptics.light()
    }
    private var unit: String? {
        switch step.only?.test { case .overMB: return "MB"; case .overPages: return L("pages"); case .overWords: return L("words"); case .overSeconds: return L("seconds"); default: return nil }
    }
    /// The choice for pages shows only for a photo step that starts from, or is given, a PDF or nothing yet.
    private var eachName: String? {
        guard ChainStep.canRepeat(step.block) else { return nil }
        return step.block.takes == .image ? "Do it on every page of a PDF" : "Do it line by line"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Menu {
                Button(L("Always")) { step.only = nil; HandyHaptics.light() }
                ForEach(choices) { c in Button(L(c.name)) { pick(c) } }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: step.only == nil ? "arrow.down.circle" : "arrow.triangle.branch")
                    Text(step.only.map { $0.isBlank ? L("Only if…") : $0.label.prefix(1).uppercased() + $0.label.dropFirst() } ?? L("Always runs"))
                        .fixedSize(horizontal: false, vertical: true).multilineTextAlignment(.leading)
                    Image(systemName: "chevron.up.chevron.down").font(.nunito(size: 11))
                }.font(HandyFont.caption.weight(.semibold)).foregroundStyle(step.only == nil ? HandyColor.textSecondary : HandyColor.accent).frame(minHeight: 32)
            }.accessibilityIdentifier("step-when")
            if let r = step.only, r.test != .tall {
                HStack(spacing: 8) {
                    TextField(r.test == .says ? L("Word or phrase, like invoice") : "2", text: $typed)
                        .textFieldStyle(.handy).keyboardType(r.test == .says ? .default : .decimalPad).accessibilityIdentifier("step-when-value")
                        .onChange(of: typed) { _, t in
                            if r.test == .says { step.only?.value = String(t.prefix(60)) }
                            else if let n = Amount.parse(t), n >= 0 { step.only?.value = String(n) }      // kept with a dot, whatever the region
                        }
                    if let unit { Text(unit).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                }
            }
            if let eachName {
                Toggle(L(eachName), isOn: Binding(get: { step.each == true }, set: { step.each = $0 ? true : nil }))
                    .font(HandyFont.caption).tint(HandyColor.accent).accessibilityIdentifier("step-each")
            }
        }
        .onAppear { if let r = step.only { typed = r.test == .says ? r.value : Amount.typed(r.number) } }
    }
}

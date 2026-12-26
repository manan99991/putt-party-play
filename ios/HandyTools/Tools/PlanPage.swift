import SwiftUI

/// What "Describe it" read, waiting for a yes: opened over Home and Build your own alike.
struct Planned: Identifiable {
    let id = UUID()
    let ask: String
    let said: Describe.Said
}

/// What was understood, before anything exists: a numbered plan to agree to or change, one short question, the tool that already does it, or the
/// nearest there is. The same page as Android's PlanPage.kt (24 Dec). Nothing is saved or run until "Build it", and what is built is the plan shown.
struct PlanPage: View {
    /// The words typed or said, shown as they were.
    let ask: String
    /// Keeps it and opens it; false when that needs Pro, which is offered over the plan so nothing on it is lost.
    let onBuild: (Chain) -> Bool
    let onChange: (Chain, String?) -> Void
    let onOpen: (PlanCheck.BuiltIn) -> Void
    @State private var showPro = false
    @State private var said: Describe.Said
    /// The words that were read: an answer to the question says the request a clearer way.
    @State private var words: String
    @Environment(\.dismiss) private var dismiss

    init(_ p: Planned, onBuild: @escaping (Chain) -> Bool, onChange: @escaping (Chain, String?) -> Void, onOpen: @escaping (PlanCheck.BuiltIn) -> Void) {
        ask = p.ask; self.onBuild = onBuild; self.onChange = onChange; self.onOpen = onOpen
        _said = State(initialValue: p.said); _words = State(initialValue: p.ask)
    }

    /// The name a tool goes by on Home; nil when this phone doesn't have it.
    static func label(_ id: String) -> String? { id == "askstuff" ? L("Ask your stuff") : TOOLS.first { $0.id == id }.map { L(HomeShelves.jobName(id) ?? $0.name) } }

    var body: some View {
        ScrollViewReader { up in ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                switch said {
                case .ask(let q): which(q)
                case .plan(let p): PlanLines(plan: p, hint: hint(p), asked: asked, onBuild: { if !onBuild($0) { showPro = true } }, onChange: onChange, onOpen: open, onBack: { dismiss() }, toTop: { up.scrollTo("plan-top", anchor: .top) }).id(words)
                case .own(let id, let not, let near, let steps): own(id, not, near, steps)
                case .none(let cannot, let near, let maybe): closest(cannot, near, maybe)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(HandySpacing.gutter).id("plan-top")
        } }
        .background(HandyColor.bg)
        .toolbar { ToolbarItem(placement: .cancellationAction) { Button(L("Close")) { dismiss() }.accessibilityIdentifier("plan-close") } }
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $showPro) { PaywallView().environmentObject(StoreManager.shared) }
    }

    private var asked: String { String(format: L("You asked: %@"), ask) }
    private func open(_ id: String) { onOpen(PlanCheck.tool(id)) }
    private func head(_ title: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(HandyFont.title).foregroundStyle(HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true).accessibilityAddTraits(.isHeader)
            Text(asked).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("plan-asked")
        }
    }
    private var back: some View {
        Button { dismiss() } label: { Text(L("Say it another way")).frame(maxWidth: .infinity) }.textButton().accessibilityIdentifier("plan-back")
    }

    /// Said once under the plan, when there's something about it to know.
    private func hint(_ p: Describe.Plan) -> String? {
        if p.unlocks { return "It asks for your PDF's password when you use it. The new copy opens without one." }
        if !p.sure { return "That wasn't much to go on, so this is my best guess. Change, add or remove any step before you save." }
        // A condition that can't sit on any step isn't dropped in silence.
        if !p.chain.steps.contains(where: { $0.only != nil }), RuleReader.condition(PlannerWords.tidy(PlanReader.english(words))) != nil {
            return "Tenzy can't check that condition here, so these steps always run. Under each step you can choose when it runs."
        }
        return nil
    }

    // MARK: one short question

    @ViewBuilder private func which(_ q: Describe.Ask) -> some View {
        // "What should happen to page 3?" comes with its number already in it.
        head(L(q.question))
        if q.neutral {
            // Neither is the default: the words may forbid every step of this plan (main, 25 Dec).
            HStack(spacing: HandySpacing.s8) {
                Button { if let p = q.plans?.0 { said = .plan(p) } } label: { Text(L(q.first.0)).frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("which-first")
                Button { dismiss() } label: { Text(L(q.second.0)).frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("which-second")
            }
            back
        } else {
        Button { if let p = q.doubt ?? q.plans?.0 { said = .plan(p) } else { pick(q.first.1) } } label: { Text(L(q.first.0)).frame(maxWidth: .infinity) }.primaryButton().accessibilityIdentifier("which-first")
        // "Say it another way" is there already.
        if q.doubt == nil { Button { if let p = q.plans { said = .plan(p.1) } else { pick(q.second.1) } } label: { Text(L(q.second.0)).frame(maxWidth: .infinity) }.primaryButton().accessibilityIdentifier("which-second") }
        back
        }
    }
    private func pick(_ clearer: String) { words = clearer; said = Describe.read(clearer) }

    // MARK: a tool of Tenzy's own

    @ViewBuilder private func own(_ id: String, _ not: [String], _ near: [String], _ steps: Describe.Plan?) -> some View {
        // A tool that opens already set up (a backup every 30 days, receipts each evening) keeps that.
        let b = PlanCheck.builtIn(words).flatMap { $0.id == id ? $0 : nil } ?? PlanCheck.tool(id)
        head(L(b.cannot ?? "Based on what you asked, here's what Tenzy can do"))
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L(b.name)).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary).accessibilityIdentifier("builtin-name")
            Text(L(b.why)).font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s16)
        if !not.isEmpty { PlanLines.left(not); TellDeveloper(asked: words, missing: not) }
        Button { if b.id == "audiomix" { AudioMixView.wanted = AudioMixView.speed(in: words) }; onOpen(b) } label: { Label(b.action.map { L($0) } ?? L("Open it"), systemImage: "arrow.right.circle.fill").frame(maxWidth: .infinity) }
            .primaryButton().accessibilityIdentifier("builtin-open")
        if let steps {
            Button { said = .plan(steps) } label: { Text(L("See the steps instead")).frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("builtin-steps")
        }
        NearestTools(ids: near, open: open)
        back
    }

    // MARK: nothing does it

    @ViewBuilder private func closest(_ cannot: [String], _ near: [String], _ maybe: Describe.Plan?) -> some View {
        // Never empty-handed (25 Dec): when nothing came close, the two likeliest tools for the words, then "Tell me more".
        let given = near.filter { Self.label($0) != nil }
        let here = given.isEmpty ? Array(NearTools.ranked(ask).map(\.0).filter { Self.label($0) != nil }.prefix(2)) : given
        if here.isEmpty, maybe == nil {
            head(L("Tenzy can't do that yet"))
            TellDeveloper(asked: words, missing: cannot)
            Text(L("Say what you have (a photo, a PDF, a video, a recording, a link or some text) and what should happen to it.")).font(HandyFont.body)
                .fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("plan-none")
        } else {
            head(L(given.isEmpty && cannot.isEmpty ? "Not sure what you mean. Maybe one of these:" : "These tools come closest"))
            if !cannot.isEmpty {
                Text(String(format: L("No steps do this: %@."), cannot.map { L($0) }.joined(separator: ", "))).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
                    .fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("plan-none")
            }
            NearestTools(ids: here, title: nil, open: open)
            if !cannot.isEmpty { TellDeveloper(asked: words, missing: cannot) }
            if let maybe {
                Text(L("Or steps that may help:")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Button { said = .plan(maybe) } label: {
                    Text(Describe.lines(maybe.chain).map(\.text).joined(separator: ", ")).multilineTextAlignment(.center).frame(maxWidth: .infinity)
                }.secondaryButton().accessibilityIdentifier("builder-maybe")
            }
        }
        Button { dismiss() } label: { Text(L("Tell me more")).frame(maxWidth: .infinity) }.textButton().accessibilityIdentifier("plan-back")
    }
}

/// What was asked for and isn't in Tenzy yet goes to the developer in one tap, so it can come in an update.
struct TellDeveloper: View {
    let asked: String
    let missing: [String]
    var body: some View {
        let v = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""
        Button { if let u = Ask.tellDeveloper(asked, missing: missing, version: v) { UIApplication.shared.open(u) } } label: {
            Label(L("Tell the developer"), systemImage: "envelope").frame(maxWidth: .infinity)
        }.textButton().accessibilityIdentifier("plan-tell-dev")
    }
}

/// The nearest tools, each a tap away.
struct NearestTools: View {
    let ids: [String]
    var title: String? = "Not what you meant? Open one of these:"
    let open: (String) -> Void
    var body: some View {
        let here = ids.filter { PlanPage.label($0) != nil }
        if !here.isEmpty {
            if let title { Text(L(title)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).padding(.top, HandySpacing.s8) }
            ForEach(Array(here.enumerated()), id: \.offset) { i, id in
                Button { open(id) } label: { Text(PlanPage.label(id) ?? "").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("builder-near-\(i)")
            }
        }
    }
}

/// The plan itself: "This will: 1… 2…", what isn't in it, and the yes.
private struct PlanLines: View {
    let plan: Describe.Plan
    let hint: String?
    let asked: String
    let onBuild: (Chain) -> Void
    let onChange: (Chain, String?) -> Void
    let onOpen: (String) -> Void
    let onBack: () -> Void
    let toTop: () -> Void
    @State private var c: Chain
    /// "No, something else": the plan makes room for the other ways to go on, and is kept as it is for the way back.
    @State private var no = false
    /// The step whose choices are open. A password or words that aren't there yet are asked for straight away.
    @State private var open: Int?
    @ObservedObject private var store = StoreManager.shared

    init(plan: Describe.Plan, hint: String?, asked: String, onBuild: @escaping (Chain) -> Void, onChange: @escaping (Chain, String?) -> Void, onOpen: @escaping (String) -> Void, onBack: @escaping () -> Void, toTop: @escaping () -> Void) {
        self.toTop = toTop; self.plan = plan; self.hint = hint; self.asked = asked; self.onBuild = onBuild; self.onChange = onChange; self.onOpen = onOpen; self.onBack = onBack
        _c = State(initialValue: plan.chain); _open = State(initialValue: plan.chain.steps.firstIndex(where: Describe.waits))
    }

    static func left(_ not: [String]) -> some View {
        Text(String(format: L("Not included: %@."), not.map { L($0) }.joined(separator: ", "))).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
            .fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("plan-not")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) { if no { others } else { thePlan } }
            .onChange(of: no) { toTop() }
    }

    private func head(_ title: String, _ id: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(L(title)).font(HandyFont.title).foregroundStyle(HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true).accessibilityAddTraits(.isHeader).accessibilityIdentifier(id)
            Text(asked).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("plan-asked")
        }
    }

    /// Title, what was asked, the steps, what isn't in it, and two buttons: yes, or no.
    @ViewBuilder private var thePlan: some View {
        let lines = Describe.lines(c), nothing = c.steps.isEmpty && lines.allSatisfy { $0.what == .when }
        let problem = c.steps.isEmpty ? nil : c.problem(starting: c.startsWith ?? .image)
        let waits = c.steps.contains(where: Describe.waits)
        head(plan.sure ? "Based on what you asked, here's what Tenzy can do" : "Is this what you meant?", "plan-page")
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("This will:")).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary).accessibilityAddTraits(.isHeader)
            if nothing { Text(L("Nothing is left to do. Tap “No, something else” to change it or say it another way.")).font(HandyFont.body).accessibilityIdentifier("plan-empty") }
            ForEach(Array(lines.enumerated()), id: \.element.id) { n, l in
                if n > 0 { Divider() }
                row(n, l)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s16)
        if !plan.not.isEmpty {
            Self.left(plan.not)
            TellDeveloper(asked: asked, missing: plan.not)
            if let r = partOf, let name = PlanPage.label(r) {
                Button { onOpen(r) } label: { Text(String(format: L("For that part, open “%@”."), name)) }.textButton().accessibilityIdentifier("plan-elsewhere")
            }
        }
        // What was left out and a step does: one tap puts it in.
        ForEach(Array(offers.enumerated()), id: \.offset) { k, o in
            Button { withAnimation { c = o.with; open = o.with.steps.firstIndex(where: Describe.waits) } } label: {
                Label(String(format: L("Add: %@"), o.say), systemImage: "plus.circle.fill").frame(maxWidth: .infinity)
            }.secondaryButton().accessibilityIdentifier("plan-add-\(k)")
        }
        if let hint { Text(L(hint)).font(HandyFont.caption).foregroundStyle(HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("plan-hint") }
        if let problem { Text(problem).font(HandyFont.caption).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("plan-problem") }
        if waits, problem == nil {
            Text(L(c.steps.contains { $0.block == .pdfLock && Describe.waits($0) } ? "Type the password above to go on." : "Type your words above to go on."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).accessibilityIdentifier("plan-waits")
        }
        Button { onBuild(named) } label: { Text(L("Build it")).frame(maxWidth: .infinity) }.primaryButton()
            .disabled(nothing || problem != nil || waits).accessibilityIdentifier("plan-build")
        Button { no = true } label: { Text(L("No, something else")).frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("plan-no")
        Text(L("Nothing is saved or run until you tap Build it.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
    }

    /// In place of the plan: these steps changed, other words, the closest tools, or back. Each once.
    @ViewBuilder private var others: some View {
        head("What would you like instead?", "plan-else")
        Button { onChange(named, hint) } label: { Text(L("Change the steps")).frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("plan-edit")
        Button { onBack() } label: { Text(L("Say it another way")).frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("plan-back")
        NearestTools(ids: near, title: "Open one of these:", open: onOpen)
        Button { no = false } label: { Label(L("Back to the plan"), systemImage: "chevron.left").frame(maxWidth: .infinity) }.textButton().accessibilityIdentifier("plan-return")
    }

    /// The tool for the part that isn't in the plan: offered only when no step can be added for it.
    private var partOf: String? { offers.isEmpty ? plan.elsewhere : nil }
    private var near: [String] {
        var seen = Set<String>()
        return (plan.near + [plan.elsewhere].compactMap { $0 }).filter { $0 != partOf && seen.insert($0).inserted }
    }

    /// A plan changed on this page is named for what it does now.
    private var named: Chain { var n = c; if c != plan.chain { n.name = ChainPlanner.called(c) }; return n }
    private var offers: [(say: String, with: Chain)] {
        plan.more.filter { m in !c.steps.contains { $0.block == m.step.block } }.compactMap { m in
            PlanFill.put(c, m.chain.steps.first { $0.block == m.step.block } ?? m.step).map { (Describe.say(m.step), $0) }
        }
    }

    @ViewBuilder private func row(_ n: Int, _ l: Describe.Line) -> some View {
        Text("\(n + 1). \(l.text)").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("plan-line-\(n)")
        // Side by side; at the largest text sizes one under the other.
        ViewThatFits(in: .horizontal) { HStack(spacing: HandySpacing.s16) { choices(n, l) }; VStack(alignment: .leading, spacing: 0) { choices(n, l) } }
        .font(HandyFont.body).buttonStyle(.plain).foregroundStyle(HandyColor.accent)
        if let i = l.step, open == i, c.steps.indices.contains(i) {
            StepSettings(step: Binding(get: { c.steps.indices.contains(i) ? c.steps[i] : ChainStep(block: .cleanText) }, set: { if c.steps.indices.contains(i) { c.steps[i] = $0 } }),
                         page: { SampleAssets.receipt() })
            let others = Describe.instead(c, i)
            if !others.isEmpty {
                Menu {
                    ForEach(others) { b in Button { c.steps[i] = ChainStep(block: b, settings: Describe.defaults(b)) } label: { Label(L(b.title), systemImage: b.icon) } }
                } label: { Label(L("Do something else instead"), systemImage: "arrow.triangle.2.circlepath").font(HandyFont.body).frame(minHeight: 44) }
                    .accessibilityIdentifier("plan-swap-\(n)")
            }
        }
    }

    @ViewBuilder private func choices(_ n: Int, _ l: Describe.Line) -> some View {
        // Said here, not after "Build it".
        if let i = l.step, c.steps.indices.contains(i), c.steps[i].block.isProStep, !store.isPremium { ProTag() }
        if let i = l.step {
            Button { withAnimation { open = open == i ? nil : i } } label: { Text(L("Change")).fixedSize().frame(minHeight: 44) }
                .accessibilityLabel("\(L("Change")): \(l.text)").accessibilityIdentifier("plan-change-\(n)")
        }
        Button { withAnimation { open = nil; c = Describe.without(c, l) } } label: { Text(L("Remove")).fixedSize().frame(minHeight: 44) }
            .accessibilityLabel("\(L("Remove")): \(l.text)").accessibilityIdentifier("plan-remove-\(n)")
    }
}

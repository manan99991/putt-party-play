import SwiftUI

/// Answer check (5 Dec, Manan: "you need to test out the solutions coming from these tools"). The test machines can't
/// run Apple's AI, so this runs real, varied questions through Think it through on the phone itself and grades every
/// answer against the bar: Apple's AI answered (not the quick built-in), it understood the kind of help wanted, it
/// gives real options and a clear best choice, and it never just repeats the question back as a list. Share the
/// report and every weak answer is something concrete to fix.
struct AnswerCheckView: View {
    struct Case: Identifiable { let id: Int; let ask: String; let want: Set<ThinkBrain.Kind>; let needs: String }
    struct Result: Identifiable { let id: Int; let ask: String; let a: ThinkBrain.Answer; let why: String?; let secs: Double; let problems: [String] }

    static let cases: [Case] = [
        Case(id: 1, ask: "I need to take my son out for a live event today. I'm close to Lanefield but can travel to Chicago. Give me good options for games tonight and a nice vegetarian restaurant close by. Think it through and give me the best option.", want: [.places], needs: "places"),
        Case(id: 2, ask: "Should I take the job offer in Austin or stay at my current job? Austin pays 20% more but my family is here.", want: [.decision], needs: "options"),
        Case(id: 3, ask: "My landlord wants to raise rent by $300 and I'm not sure if I should negotiate or move out", want: [.decision], needs: "options"),
        Case(id: 4, ask: "I'm overwhelmed. Credit card debt, work deadlines and my mom is sick.", want: [.worry], needs: "plan"),
        Case(id: 5, ask: "How do I get my 6 year old to sleep earlier?", want: [.question], needs: "plan"),
        Case(id: 6, ask: "Plan a birthday party for my son's 7th birthday next Saturday, about 15 kids, budget $300", want: [.idea, .prep, .tasks], needs: "plan"),
        Case(id: 7, ask: "I want to start a side business selling handmade candles, where do I begin?", want: [.idea], needs: "plan"),
        Case(id: 8, ask: "What's the difference between a Roth IRA and a traditional IRA?", want: [.question], needs: "answer"),
        Case(id: 9, ask: "Reply to my boss saying I can't make the Friday meeting because of a doctor's appointment, keep it professional", want: [.message], needs: "message"),
        Case(id: 10, ask: "My friend texted me \"fine. whatever.\" after I cancelled dinner. Is she mad?", want: [.judge], needs: "answer"),
        Case(id: 11, ask: "I have eggs, spinach, rice and an onion. What can I make for dinner?", want: [.recipe], needs: "plan"),
        Case(id: 12, ask: "I have a job interview on Monday for a project manager role, help me get ready", want: [.prep], needs: "plan"),
        Case(id: 13, ask: "Should I buy a used Honda Civic for $14k or lease a new one for $299 a month?", want: [.decision], needs: "options"),
        Case(id: 14, ask: "We're going to Tokyo for 5 days in March with two kids, what should we do?", want: [.idea, .prep, .places, .question], needs: "plan"),
        Case(id: 15, ask: "call the dentist, pick up dry cleaning, email Sam about the invoice, pay rent friday", want: [.tasks], needs: "steps"),
        Case(id: 16, ask: "how long will it take to paint a 12 by 14 bedroom", want: [.estimate], needs: "answer"),
        Case(id: 17, ask: "I keep procrastinating on my tax return and the deadline is in 2 weeks", want: [.worry, .tasks, .prep], needs: "plan"),
        Case(id: 18, ask: "Is it worth paying off my car loan early at 6% or investing the money?", want: [.decision], needs: "options"),
        Case(id: 19, ask: "Explain how a heat pump works like I'm 10", want: [.question], needs: "answer"),
        Case(id: 20, ask: "Write a short thank-you note to my son's teacher for the end of the year", want: [.message], needs: "message"),
        Case(id: 21, ask: "I want to lose 10 pounds before my sister's wedding in 3 months", want: [.idea, .prep, .question, .tasks], needs: "plan"),
        Case(id: 22, ask: "Where can I find a good coffee shop to work from near me with wifi?", want: [.places], needs: "places"),
        Case(id: 23, ask: "My kid is being bullied at school, what should I do?", want: [.worry, .question], needs: "plan"),
        Case(id: 24, ask: "Help me decide between an iPhone 17 Pro and a Pixel 11 Pro", want: [.decision], needs: "options"),
        Case(id: 25, ask: "We need to move house in 6 weeks, how do we organise everything?", want: [.prep, .tasks, .idea], needs: "plan"),
    ]

    @State private var results: [Result] = []
    @State private var running = false
    @State private var current = 0

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(L("Runs 25 real questions through Think it through on this iPhone and grades every answer. Takes a few minutes; keep Tenzy open."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                if running {
                    ToolProgressBar(value: Double(current) / Double(Self.cases.count), label: "\(L("Checking")) \(current + 1) / \(Self.cases.count)…")
                } else {
                    Button { Task { await run() } } label: { Label(L(results.isEmpty ? "Run the answer check" : "Run it again"), systemImage: "checkmark.seal").frame(maxWidth: .infinity) }
                        .primaryButton().accessibilityIdentifier("answercheck-run")
                }
                if DescribeCheck.shown() { NavigationLink(value: "describecheck") { Text(verbatim: "Describe it check").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("describecheck") }
                if !results.isEmpty {
                    let good = results.filter(\.problems.isEmpty).count
                    Text("\(good) / \(results.count) \(L("answers meet the bar"))").font(HandyFont.title)
                    ShareButton(item: report()) { Label(L("Share the report"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                    ForEach(results) { r in
                        VStack(alignment: .leading, spacing: 4) {
                            Label(r.problems.isEmpty ? L("Good") : r.problems.joined(separator: " · "), systemImage: r.problems.isEmpty ? "checkmark.circle.fill" : "xmark.circle.fill")
                                .font(HandyFont.caption.weight(.semibold)).foregroundStyle(r.problems.isEmpty ? HandyColor.success : HandyColor.danger)
                            Text(r.ask).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                            Text(r.a.headline).font(HandyFont.bodyStrong)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
                    }
                }
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("Answer check"))
    }

    private func run() async {
        running = true; results = []
        for (i, c) in Self.cases.enumerated() {
            current = i
            let talk = ThinkBrain.Conversation()
            let t0 = Date()
            await talk.ask(c.ask)
            guard let a = talk.last else { continue }
            results.append(Result(id: c.id, ask: c.ask, a: a, why: talk.whyNoModel, secs: Date().timeIntervalSince(t0),
                                  problems: Self.grade(a, c)))
        }
        running = false
    }

    /// The bar every answer has to clear. Pure.
    static func grade(_ a: ThinkBrain.Answer, _ c: Case) -> [String] {
        var p: [String] = []
        if a.engine == .builtIn { p.append("not Apple's AI") }
        if !c.want.contains(a.kind) { p.append("read as \(a.kind.rawValue), wanted \(c.want.map(\.rawValue).sorted().joined(separator: "/"))") }
        if a.recommendation.trimmingCharacters(in: .whitespaces).count < 20 && c.needs != "message" { p.append("no clear bottom line") }
        switch c.needs {
        case "options": if a.options.count < 2 && a.sections.count < 2 { p.append("no real options") }
        case "places": if (a.places ?? []).isEmpty { p.append("no places") }
        case "plan": if a.steps.count < 3 && a.sections.count < 2 { p.append("no plan") }
        case "steps": if a.steps.count < 3 { p.append("list lost items") }
        case "message": if a.rewrite.count < 20 { p.append("no message written") }
        default: if a.sections.isEmpty && a.recommendation.count < 40 { p.append("thin answer") }
        }
        // Never the question chopped back as a list.
        let ask = c.ask.lowercased()
        if c.needs != "steps", a.steps.contains(where: { $0.text.count > 25 && ask.contains($0.text.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: ". "))) }) {
            p.append("repeats the question as steps")
        }
        return p
    }

    private func report() -> String {
        var out = ["Tenzy answer check — \(results.filter(\.problems.isEmpty).count)/\(results.count) good"]
        for r in results {
            out.append("")
            out.append("#\(r.id) \(r.problems.isEmpty ? "GOOD" : "WEAK: " + r.problems.joined(separator: "; ")) (\(Int(r.secs)) s, \(r.a.engine.rawValue)\(r.why.map { ", why: \($0)" } ?? ""))")
            out.append("Q: \(r.ask)")
            out.append(ThinkBoxView.plain(r.a))
        }
        return out.joined(separator: "\n")
    }
}

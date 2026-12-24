import SwiftUI

/// TestFlight only, reached from Answer check: the known sentences through the rules, the phone's model and Apple's private cloud, one small table to
/// photograph. The sentences are made up; nothing of the person's is read or kept.
struct DescribeCheckView: View {
    @State private var scores: [DescribeCheck.Score] = []
    @State private var at = 0
    @State private var job: Task<Void, Never>?
    private var all: [[String]] { DescribeCheck.sentences }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(verbatim: "\(all.count) known sentences, through the rules, this iPhone's model and Apple's private cloud. Keep Tenzy open; it can take an hour.").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                if job != nil { ToolProgressBar(value: Double(at) / Double(max(1, all.count)), label: "\(at) / \(all.count)"); StopJob { job?.cancel(); job = nil } }
                else { Button { job = Task { await run(); job = nil } } label: { Text(verbatim: "Run the check").frame(maxWidth: .infinity) }.primaryButton().accessibilityIdentifier("describecheck-run") }
                if !scores.isEmpty {
                    Grid(alignment: .leading, horizontalSpacing: HandySpacing.s12, verticalSpacing: HandySpacing.s8) {
                        GridRow { ForEach(["", "Right", "English", "Seconds"], id: \.self) { Text(verbatim: $0).font(HandyFont.caption) } }
                        ForEach(scores) { s in GridRow { Text(verbatim: s.who).font(HandyFont.bodyStrong); Text(verbatim: s.of == 0 ? "not there" : "\(s.right) of \(s.of)"); Text(verbatim: "\(s.english)"); Text(verbatim: String(format: "%.1f", s.seconds)) } }
                    }.font(HandyFont.body).monospacedDigit().frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s16)
                    Text(verbatim: "iOS \(UIDevice.current.systemVersion)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    ShareButton(item: DescribeCheck.table(scores)) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                }
            }.padding(HandySpacing.gutter)
        }
        .background(Ground()).navigationTitle(Text(verbatim: "Describe it check"))
        .onDisappear { job?.cancel() }
    }

    private func run() async {
        guard DescribeCheck.shown() else { return }
        let was = PlanModel.seconds; PlanModel.seconds = (30, 30); defer { PlanModel.seconds = was }
        var list = ["Rules", "Phone", "Cloud", "Rules + phone", "Rules + cloud"].map { DescribeCheck.Score(who: $0, right: 0, of: 0, english: 0, seconds: 0) }, silent = [0, 0]
        for (n, r) in all.enumerated() {
            if Task.isCancelled { return }
            let ask = r[1], plain = PlanReader.english(ask) == ask, rules = Describe.read(ask)
            func note(_ i: Int, _ s: Describe.Said, _ took: Double) {
                list[i].seconds = (list[i].seconds * Double(list[i].of) + took) / Double(list[i].of + 1); list[i].of += 1
                if case .right = DescribeCheck.judge(s, r[2]) { list[i].right += 1; if plain { list[i].english += 1 } }
            }
            note(0, rules, 0)
            for (k, who) in [PlanModel.Who.phone, .cloud].enumerated() where silent[k] < 10 {
                let t = Date(), m = await PlanModel.plan(ask, by: who), took = Date().timeIntervalSince(t)
                // Not there at all (no such model, or switched off): it answers at once with nothing, every time.
                if m == nil, took < 0.05 { silent[k] += 1; if silent[k] == 10 { list[1 + k].of = 0; list[1 + k].seconds = 0; list[3 + k].of = 0; list[3 + k].right = 0; list[3 + k].english = 0; continue } } else { silent[k] = 0 }
                note(1 + k, m.map { .plan($0) } ?? .none(cannot: [], near: [], maybe: nil), took)
                switch PlanModel.choose(ask, rules, m) { case .settled(let x), .open(let x): note(3 + k, x, took); case .between: note(3 + k, .ask(.init(question: "", first: ("", ""), second: ("", ""))), took) }
            }
            at = n + 1; if n % 5 == 4 || n == all.count - 1 { scores = list }
        }
        scores = list
    }
}

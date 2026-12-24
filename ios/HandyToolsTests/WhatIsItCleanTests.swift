import XCTest
@testable import HandyTools

/// One run over a set kept by someone else: every file, group and sentence goes through the app's own way in, and what the page would show is printed.
/// WHATCLEAN names a folder with files/ (everything), photos.jsonl (what .github/what-lab/look.swift saw in the photos: the simulator can't name what's in a
/// picture, a phone and a Mac can), groups.tsv (id, then file names) and sentences.tsv (id, file name or "-", sentence). Nothing here knows a right answer.
final class WhatIsItCleanTests: XCTestCase {
    private static var folder: URL? { ProcessInfo.processInfo.environment["WHATCLEAN"].map { URL(fileURLWithPath: $0) } }
    private struct Result { var answer: WhatIsIt.Answer; var payload: ChainPayload; var headline: String; var jobs: [String] }

    @MainActor private func one(_ name: String, _ looks: [String: WhatIsIt.Look]) async -> Result {
        let u = Self.folder!.appendingPathComponent("files/" + name), g = await Task.detached { FileLanding.given(for: [u]) }.value
        let id = (name as NSString).deletingPathExtension
        let a: WhatIsIt.Answer
        if g.fault == nil, let l = looks[name] ?? looks[id] { a = WhatIsIt.decide(l) } else { a = await WhatIsItEyes.see(g).answer }
        return Result(answer: a, payload: g.payload, headline: g.fault == nil ? WhatItIsCard.headline(a) : "\(g.fault!)", jobs: g.fault == nil ? PageJobs.list(a, g.payload).map(\.id) : [])
    }
    private func say(_ kind: String, _ id: String, _ r: Result) {
        print("CLEAN|\(kind)|\(id)|\(r.answer.type.rawValue)|\(r.answer.state.rawValue)|\(r.answer.subject?.rawValue ?? "-")|\(r.answer.sure)|\(String(format: "%.3f", r.answer.chance))|\(r.answer.maybe.map(\.rawValue).joined(separator: ","))|\(r.jobs.joined(separator: ","))|\(r.headline)")
    }
    private func rows(_ name: String) -> [[String]] {
        (try? String(contentsOf: Self.folder!.appendingPathComponent(name), encoding: .utf8))?.split(separator: "\n").map { $0.components(separatedBy: "\t") } ?? []
    }

    @MainActor func testTheCleanSet() async throws {
        try XCTSkipIf(Self.folder == nil, "no clean set here")
        XCTAssertNotNil(WhatIsItModel.shared); XCTAssertNotNil(Joining.shared)
        let looks = Dictionary(WhatIsItScoreTests.looks(at: Self.folder!.appendingPathComponent("photos.jsonl")).map { ($0.id, $0.look) }, uniquingKeysWith: { a, _ in a })
        let names = ((try? FileManager.default.contentsOfDirectory(atPath: Self.folder!.appendingPathComponent("files").path)) ?? []).sorted()
        var seen: [String: Result] = [:]
        for n in names { let r = await one(n, looks); seen[n] = r; say(looks[n] ?? looks[(n as NSString).deletingPathExtension] == nil ? "file" : "photo", n, r) }
        for g in rows("groups.tsv") where g.count > 2 {
            // As the page does it: every photo is looked at (up to thirty), and the receipts among them are counted by the row that reads them.
            let f = Array(g.dropFirst()), a = WhatIsIt.together(f.prefix(ManyReceipts.most).compactMap { seen[$0]?.answer }); guard let p = seen[f[0]]?.payload else { continue }
            let many = ManyReceipts(); many.start(f.compactMap { seen[$0]?.payload })
            let t = Date(); while many.reading, Date().timeIntervalSince(t) < 300 { try await Task.sleep(for: .milliseconds(200)) }
            say("group", g[0], Result(answer: a, payload: p, headline: PageJobs.together(f.count, receipts: many.count, reading: many.reading, looked: many.lookedAt, twice: many.twice, answer: a, settled: true), jobs: (many.count > 0 ? ["receipts-row"] : []) + PageJobs.list(a, p).map(\.id)))
        }
        for s in rows("sentences.tsv") where s.count >= 3 {
            let w: Wish
            if let r = seen[s[1]] { w = Wish.read(s[2], file: r.answer, kind: r.payload.kind, offered: PageJobs.all(r.answer, r.payload)) }
            else { w = Wish.read(s[2], tools: BuilderView.meaningHits(Wish.named(s[2]), flows: ChainTemplates.listed).filter { $0.kind == .tool }.map { "tool-" + $0.id }) }
            print("CLEAN|sentence|\(s[0])|\(w.want.rawValue)|\(w.jobs.prefix(4).joined(separator: ","))|\(w.sure)|\(w.plan.map { $0.steps.map(\.block.rawValue).joined(separator: "+") } ?? "")|\(w.answer ?? "")|\(w.cannot.isEmpty ? "" : "says it can't")")
        }
    }
}

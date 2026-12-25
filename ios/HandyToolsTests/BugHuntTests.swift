import XCTest
import AVFoundation
@testable import HandyTools

/// The nightly bug hunt (25 Dec, Manan: "there has to be a way that you identify all these formats and bugs before me").
/// Two whole-class sweeps that run without a person:
///  1. every file in the generated corpus (.github/tools/bughunt/make-corpus.py) through the one door every entry point uses
///     (FileLanding: Home tile, Open in, Share sheet, drop, paste) and the reader the file page shows;
///  2. the 1,243-request Ask set plus Manan's own requests through Home's "Tools that do this" list and Describe it.
/// Each failure prints one `BUGHUNT|` line; .github/tools/bughunt/report.py turns them into the short list.
/// Runs only in the bug hunt workflow (BUGHUNT=1), so the release suite is unchanged.
final class BugHuntTests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }
    private func onlyInHunt() throws { if env["BUGHUNT"] != "1" { throw XCTSkip("bug hunt only (BUGHUNT=1)") } }

    /// Words a person must never read: raw bytes, codes, Swift/Foundation internals.
    static func developerText(_ s: String) -> String? {
        let pats = [#"(?:\b[0-9A-Fa-f]{2}\s){6,}"#, #"0x[0-9A-Fa-f]{4,}"#, #"Error Domain="#, #"Optional\("#, #"\bNSError\b"#, #"\.swift\b"#,
                    #"\bCode=-?\d+"#, #"\bOSStatus\b"#, #"\bnil\b"#, #"\\\("#, #"\b[a-z]+[A-Z][A-Za-z]+\.[a-z]+[A-Z]\w*"#, #"\bAVFoundationErrorDomain\b"#,
                    #"\bfourcc\b|\bftyp\b|\bEBML\b"#, #"%@|%d\b"#]
        for p in pats where s.range(of: p, options: .regularExpression) != nil { return p }
        return nil
    }
    private static let damagedWords = #"(?i)damaged|corrupt|couldn.t be read|can.t be read|broken|only partly downloaded|matroska"#

    private func timed<T>(_ secs: Double, _ work: @escaping () -> T) -> T? {
        var out: T?; let done = DispatchSemaphore(value: 0)
        Thread.detachNewThread { out = work(); done.signal() }
        return done.wait(timeout: .now() + secs) == .timedOut ? nil : out
    }
    private func kindName(_ k: ChainKind) -> String { k.rawValue }
    private func readingName(_ r: FileReaders.Reading) -> (String, String) {
        switch r {
        case .quickLook: return ("quicklook", ""); case .table: return ("table", ""); case .text(_, let t): return ("text", t)
        case .book: return ("book", ""); case .comic: return ("comic", ""); case .webVideo: return ("webvideo", "")
        case .email: return ("email", ""); case .database: return ("database", ""); case .archive(_, let k): return ("archive", k)
        case .image: return ("image", ""); case .info(let k, let d, _): return ("info", k + " · " + d); case .notYet(let k): return ("notyet", k)
        case .convertible(let k): return ("convertible", k)
        }
    }
    private func fail(_ cls: String, _ what: String, _ why: String) {
        print("BUGHUNT|FAIL|\(cls)|\(what)|\(why.replacingOccurrences(of: "\n", with: " "))")
    }

    // MARK: 1. every file, every way in

    func testEveryCorpusFileOpensHonestly() throws {
        try onlyInHunt()
        let dir = URL(fileURLWithPath: try XCTUnwrap(env["BUGHUNT_CORPUS"], "BUGHUNT_CORPUS not set"))
        let lines = try String(contentsOf: dir.appendingPathComponent("manifest.tsv"), encoding: .utf8).split(separator: "\n")
        var bad = 0
        let wantKind: [String: Set<String>] = ["photo": ["image", "photoFile"], "video": ["video"], "audio": ["audio"], "pdf": ["pdf"]]
        for l in lines {
            let f = l.split(separator: "\t", omittingEmptySubsequences: false).map(String.init); guard f.count >= 4 else { continue }
            let (name, family, expect, real) = (f[0], f[1], f[2], f[3]), url = dir.appendingPathComponent(name)
            // Each file is handed over as a fresh copy, the way another app's Share sheet or Open in hands it.
            let given = dir.deletingLastPathComponent().appendingPathComponent("hunt-in-\(UUID().uuidString.prefix(6))")
            try? FileManager.default.createDirectory(at: given, withIntermediateDirectories: true)
            let copy = given.appendingPathComponent(name); try? FileManager.default.copyItem(at: url, to: copy)
            let t0 = Date()
            guard let page = timed(30, { FileLanding.given(for: [copy]) }) else { fail("hang", name, "the file page didn't come up in 30 s (\(expect))"); bad += 1; continue }
            let staged = page.source ?? page.files.first ?? copy
            let reading = timed(45, { FileReaders.read(staged) }), took = Date().timeIntervalSince(t0)
            let (how, says) = reading.map(readingName) ?? ("HANG", "")
            let kind = kindName(page.payload.kind), tools = ToolHandoff.tools(for: page.payload.kind)
            var why: [String] = []
            if reading == nil { why.append("Open didn't finish in 45 s") }
            for text in [page.label, page.name ?? "", says] { if let p = Self.developerText(text) { why.append("developer text on screen (\(p)): “\(text.prefix(80))”") } }
            switch expect {
            case "open", "renamed":
                if page.fault != nil { why.append("called \(page.fault!) but it's a readable \(real)") }
                if how == "info" || how == "notyet", says.range(of: Self.damagedWords, options: .regularExpression) != nil { why.append("says “\(says.prefix(90))” for a readable \(real)") }
                else if how == "info" || how == "notyet" { why.append("no way to see it: \(how) “\(says.prefix(80))”") }
                if let k = wantKind[family], !k.contains(kind) { why.append("opened as \(kind), not \(family) — its tools are missing") }
                if expect == "renamed", FileSniff.contradicts(name: staged.pathExtension, content: real) {
                    why.append("kept the wrong ending .\(staged.pathExtension) (it's \(real))")
                }
                if tools.isEmpty, family != "other" { why.append("no tools offered") }
            case "empty":
                if page.fault != .empty { why.append("an empty file wasn't called empty (got \(page.fault.map { "\($0)" } ?? "no fault"), \(how))") }
            default: // honest
                if how == "quicklook" || how == "image" || how == "webvideo", page.fault == nil, name.hasPrefix("random") { why.append("junk bytes shown as a real \(how) (player will be blank)") }
            }
            print("BUGHUNT|FILE|\(name)|\(expect)|kind=\(kind)|open=\(how)|fault=\(page.fault.map { "\($0)" } ?? "-")|tools=\(tools.count)|\(String(format: "%.1f", took))s")
            if took > 8, expect != "honest" { why.append(String(format: "took %.0f s to open", took)) }
            for w in why { fail(expect == "honest" || expect == "empty" ? "bad-file" : "format", name, w); bad += 1 }
            try? FileManager.default.removeItem(at: given)
        }
        XCTAssertEqual(bad, 0, "\(bad) file findings — see BUGHUNT|FAIL lines")
    }

    // MARK: 2. what people ask

    private struct Ask { let style, lang, ask: String; let tools: Set<String>; let blocks: Set<String>; let custom: Bool }
    private func asks() throws -> [Ask] {
        let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "bughunt-askset", withExtension: "tsv"))
        return try String(contentsOf: u, encoding: .utf8).split(separator: "\n").compactMap { l in
            let f = l.split(separator: "\t").map(String.init); guard f.count >= 5 else { return nil }
            let w = f[4].split(separator: "|").map(String.init)
            return Ask(style: f[0], lang: f[1], ask: f[3], tools: Set(w.filter { !$0.hasPrefix("+") && !$0.hasPrefix("@") }),
                       blocks: Set(w.filter { $0.hasPrefix("+") }.map { String($0.dropFirst()) }), custom: w.contains { $0.hasPrefix("@") })
        }
    }

    /// Home's "Tools that do this", the same way readyNow builds it (meaning hits, kinds filter, receipts filter, top 4).
    @MainActor private func homeList(_ q: String) -> [MeaningSearch.Hit] {
        let flows = ChainSame.unique(ChainTemplates.listed), named = ReadyNow.kinds(in: q)
        let hits = Array(BuilderView.meaningHits(q, flows: flows).filter { h in
            h.kind == .tool ? ReadyNow.fits(tool: h.id, kinds: named) : ReadyNow.fits(start: flows.first { $0.id == h.id }?.steps.first?.takes, kinds: named)
        }.prefix(4))
        return BuilderView.aboutReceipts(q) ? hits.filter { BuilderView.receiptJob($0, flows: flows) } : hits
    }

    @MainActor func testEveryRequestFindsOnlyRelevantTools() async throws {
        try onlyInHunt()
        let flows = ChainSame.unique(ChainTemplates.listed)
        var irrelevant = 0, missed = 0, describeMiss = 0, n = 0
        for a in try asks() where !a.custom {
            n += 1
            let list = homeList(a.ask)
            func relevant(_ h: MeaningSearch.Hit) -> Bool {
                if a.tools.contains(h.id) { return true }
                guard h.kind == .flow, let c = flows.first(where: { $0.id == h.id }) else { return false }
                return c.steps.contains { a.blocks.contains($0.block.rawValue) }
            }
            let off = list.filter { !relevant($0) }
            if !off.isEmpty {
                irrelevant += 1
                fail(relevant(list[0]) ? "request-extra" : "request-wrong-first", "\(a.lang)/\(a.style): \(a.ask)", "top list shows " + off.map { "\($0.kind == .tool ? "tool" : "flow") \($0.id)" }.joined(separator: ", ")
                     + "; wanted " + (a.tools.sorted() + a.blocks.sorted().map { "+" + $0 }).joined(separator: "|"))
            }
            if list.isEmpty || !list.contains(where: relevant) { missed += 1; fail("request-miss", "\(a.lang)/\(a.style): \(a.ask)", "no right tool in the top list (\(list.count) shown)") }
            // Describe it
            let tool = PlanCheck.builtIn(a.ask), plan = await ChainPlanner.plan(a.ask)
            let gotBlocks = Set(plan?.chain.steps.map { $0.block.rawValue } ?? [])
            if !(tool.map { a.tools.contains($0.id) } ?? false), gotBlocks.isDisjoint(with: a.blocks) {
                describeMiss += 1
                fail("describe-miss", "\(a.lang)/\(a.style): \(a.ask)", "Describe gave " + (tool.map { "@\($0.id)" } ?? "") + (plan.map { " " + $0.chain.steps.map { $0.block.rawValue }.joined(separator: "+") } ?? " nothing"))
            }
        }
        print("BUGHUNT|SUM|requests|\(n) asks · \(irrelevant) show an irrelevant tool · \(missed) miss the right one · Describe misses \(describeMiss)")
        XCTAssertEqual(irrelevant + missed, 0, "request findings — see BUGHUNT|FAIL lines")
    }
}

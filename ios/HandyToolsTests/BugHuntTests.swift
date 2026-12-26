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
        let pats = [#"(?:\b[0-9A-Fa-f]{2}\s){6,}"#, #"\b0x[0-9A-Fa-f]{4,}"#, #"Error Domain="#, #"Optional\("#, #"\bNSError\b"#, #"\.swift\b"#,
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

    // MARK: 3. is the answer right? (output audit on real photos)

    /// 25 Dec, Manan: What is this? called a woman in a sari "Plant 82%" with "About this breed"; trees came back "plant, search the web";
    /// Copy a table offered photos with no table. Real Commons photos by label (fetch-real.py); every answer printed, wrong ones flagged.
    func testRealPhotosGetTheRightAnswer() async throws {
        try onlyInHunt()
        guard let root = env["BUGHUNT_REAL"] else { throw XCTSkip("no real photos") }
        let dir = URL(fileURLWithPath: root)
        let rows = try String(contentsOf: dir.appendingPathComponent("real.tsv"), encoding: .utf8).split(separator: "\n").map { $0.split(separator: "\t").map(String.init) }
        let generic: Set<String> = ["plant", "tree", "flower", "foliage", "vegetation", "leaf", "grass", "shrub", "houseplant", "flowerpot", "branch", "nature", "outdoor", "sky"]
        var bad = 0
        for r in rows where r.count >= 2 {
            let (file, label) = (r[0], r[1])
            guard let img = UIImage(contentsOfFile: dir.appendingPathComponent(file).path) else { continue }
            let t0 = Date(), o = await Identifier.identify(img), took = Date().timeIntervalSince(t0)
            let top = o.guesses.first, name = top?.label.lowercased() ?? "", steps = Identifier.steps(top?.label ?? "", text: o.text, barcode: o.barcode).map(\.title)
            let seen = await PhotoFinder.look(at: img, modified: 0, screenshot: false, sharper: { _ in nil })
            let tableScore = seen.map { PhotoFinder.score($0, for: .document) } ?? 0
            print("BUGHUNT|AUDIT|\(label)|\(file)|subject=\(o.subject) cat=\(o.category) guesses=\(o.guesses.prefix(3).map { "\($0.label) \(Int($0.confidence * 100))%" }.joined(separator: ", ")) steps=\(steps) note=\(o.sceneNote != nil) table=\(String(format: "%.1f", tableScore)) \(String(format: "%.1fs", took))")
            var why: [String] = []
            if label.hasPrefix("person"), o.subject != .people, [.plant, .animal, .food].contains(o.category) { why.append("a photo of a person was called “\(top?.label ?? "")” (\(o.category))") }
            if ["tree", "houseplant", "flower"].contains(label) {
                if top == nil || generic.contains(name) { why.append("no real name — answer was “\(top?.label ?? "nothing")”") }
                if o.category != .plant { why.append("not treated as a plant (\(o.category))") }
            }
            if ["dog", "cat"].contains(label), o.subject != .animal { why.append("not recognised as a \(label) (\(top?.label ?? "nothing"))") }
            if label == "food", o.category != .food { why.append("food not recognised (\(top?.label ?? "nothing"), \(o.category))") }
            if steps.contains("About this breed"), o.category != .animal { why.append("“About this breed” offered for \(top?.label ?? "")") }
            if label == "no-table", tableScore >= PhotoFinder.threshold { why.append(String(format: "Copy a table would suggest this photo (score %.1f) but it has no table", tableScore)) }
            if label == "table", tableScore < PhotoFinder.threshold { why.append(String(format: "Copy a table wouldn't suggest this table (score %.1f)", tableScore)) }
            if took > 6 { why.append(String(format: "took %.0f s", took)) }
            for w in why { fail("wrong-answer", "What is this? / \(label) \(file)", w); bad += 1 }
        }
        XCTAssertEqual(bad, 0, "\(bad) wrong answers — see BUGHUNT|FAIL lines")
    }

    // MARK: 4. Meeting notes on real speech, every format and length

    private static func words(_ s: String) -> [String] { s.lowercased().split { !$0.isLetter && !$0.isNumber && $0 != "'" }.map(String.init) }
    /// Word error rate (edits / reference words).
    static func wer(_ ref: [String], _ hyp: [String]) -> Double {
        guard !ref.isEmpty else { return hyp.isEmpty ? 0 : 1 }
        var prev = Array(0...hyp.count)
        for i in 1...ref.count { var cur = [i] + Array(repeating: 0, count: hyp.count)
            if !hyp.isEmpty { for j in 1...hyp.count { cur[j] = min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ref[i - 1] == hyp[j - 1] ? 0 : 1)) } }
            prev = cur }
        return Double(prev[hyp.count]) / Double(ref.count)
    }

    func testMeetingNotesHearsEveryFormat() async throws {
        try onlyInHunt()
        guard let root = env["BUGHUNT_REAL"] else { throw XCTSkip("no audio") }
        let dir = URL(fileURLWithPath: root).deletingLastPathComponent().appendingPathComponent("speech")
        let rows = try String(contentsOf: dir.appendingPathComponent("truth.tsv"), encoding: .utf8).split(separator: "\n").map { $0.split(separator: "\t", maxSplits: 2).map(String.init) }
        var bad = 0
        for r in rows where r.count == 3 {
            let (file, secs, truth) = (r[0], Double(r[1]) ?? 0, r[2])
            let t0 = Date()
            let got = await MeetingNotes.transcribe(dir.appendingPathComponent(file), locale: Locale(identifier: "en-US"), progress: { _ in })
            let took = Date().timeIntervalSince(t0)
            var why: [String] = []
            switch got {
            case .failure(let p): why.append("failed: \(p)")
            case .success(let res):
                let e = Self.wer(Self.words(truth), Self.words(res.text))
                print("BUGHUNT|AUDIT|meeting|\(file)|\(Int(secs))s audio, \(Int(took))s to transcribe, WER \(Int(e * 100))%, \(Self.words(res.text).count)/\(Self.words(truth).count) words · “\(res.text.prefix(120))”")
                if res.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { why.append("no words at all") }
                else if e > 0.25 { why.append("\(Int(e * 100))% of words wrong or missing") }
            }
            if took > max(60, secs * 1.5) { why.append("took \(Int(took)) s for \(Int(secs)) s of audio") }
            for w in why { fail("wrong-answer", "Meeting notes / \(file)", w); bad += 1 }
        }
        XCTAssertEqual(bad, 0, "\(bad) meeting-notes findings")
    }

    // MARK: 5. Read a menu in Chinese, Japanese, Hindi, Spanish, English

    func testMenusInEveryLanguage() async throws {
        try onlyInHunt()
        guard let root = env["BUGHUNT_REAL"] else { throw XCTSkip("no menus") }
        let dir = URL(fileURLWithPath: root).deletingLastPathComponent().appendingPathComponent("menus")
        let truth = try String(contentsOf: dir.appendingPathComponent("truth.tsv"), encoding: .utf8).split(separator: "\n").map { $0.split(separator: "\t").map(String.init) }
        var bad = 0
        for file in Set(truth.map { $0[0] }).sorted() {
            guard let img = UIImage(contentsOfFile: dir.appendingPathComponent(file).path) else { continue }
            let want = truth.filter { $0[0] == file }, t0 = Date()
            let items = MenuReader.parse(MenuReader.lines(from: MenuReader.read(img))), took = Date().timeIntervalSince(t0)
            func norm(_ s: String) -> String { s.lowercased().filter { !$0.isWhitespace } }
            var found = 0, priced = 0
            for w in want {
                guard let it = items.first(where: { norm($0.name).contains(norm(w[2])) || norm(w[2]).contains(norm($0.name)) && $0.name.count >= 2 }) else { continue }
                found += 1
                let digits = w[3].filter(\.isNumber)
                if it.priceText.filter(\.isNumber).hasPrefix(digits.prefix(2)) { priced += 1 }
            }
            print("BUGHUNT|AUDIT|menu|\(file)|\(found)/\(want.count) dishes, \(priced) with the right price, \(items.count) items read, \(String(format: "%.1f", took))s · \(items.prefix(4).map { "\($0.name) \($0.priceText)" }.joined(separator: " | "))")
            if found < want.count * 8 / 10 { fail("wrong-answer", "Read a menu / \(file)", "found only \(found) of \(want.count) dishes"); bad += 1 }
            if priced < found * 8 / 10 { fail("wrong-answer", "Read a menu / \(file)", "\(found - priced) dishes got the wrong price or none"); bad += 1 }
            if took > 20 { fail("slow", "Read a menu / \(file)", "took \(Int(took)) s"); bad += 1 }
        }
        XCTAssertEqual(bad, 0, "\(bad) menu findings")
    }
}

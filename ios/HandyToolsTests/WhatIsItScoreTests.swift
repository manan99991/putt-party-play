import XCTest
@testable import HandyTools

/// Scores "what is this" on the test pictures, files, texts and sentences of .github/what-lab. The Mac job hands over what Apple's reader saw in
/// each picture (the simulator can't run the scene classifier), and this prints each recogniser's answer by the picture's name only.
final class WhatIsItScoreTests: XCTestCase {
    struct Shot { var id = ""; var lines: [DocEngine.OCRLine] = []; var plain = ""; var fast = ""; var labels: [(String, Double)] = []; var faces = 0; var codes = 0; var light = 0.5; var png = false; var w = 0.0; var h = 0.0 }

    static var folder: URL? { ProcessInfo.processInfo.environment["WHATSET"].map { URL(fileURLWithPath: $0) } }
    static func shots(_ name: String) -> [Shot] {
        guard let u = folder?.appendingPathComponent(name), let t = try? String(contentsOf: u, encoding: .utf8) else { return [] }
        return t.split(separator: "\n").compactMap { l in
            guard let j = try? JSONSerialization.jsonObject(with: Data(l.utf8)) as? [String: Any], let id = j["id"] as? String else { return nil }
            func read(_ k: String) -> [DocEngine.OCRLine] {
                (j[k] as? [[String: Any]] ?? []).map { o in let b = o["b"] as? [Double] ?? [0, 0, 0, 0]; return DocEngine.OCRLine(text: o["t"] as? String ?? "", box: CGRect(x: b[0], y: b[1], width: b[2], height: b[3])) }
            }
            return Shot(id: id, lines: read("lines"), plain: read("plain").map(\.text).joined(separator: "\n"), fast: (j["fast"] as? [String] ?? []).joined(separator: "\n"),
                        labels: (j["labels"] as? [[Any]] ?? []).compactMap { a in (a[0] as? String).map { ($0.replacingOccurrences(of: "_", with: " ").lowercased(), a[1] as? Double ?? 0) } },
                        faces: (j["faces"] as? [Double] ?? []).count, codes: (j["codes"] as? [[String: Any]] ?? []).count, light: j["light"] as? Double ?? 0.5, png: j["png"] as? Bool ?? false, w: j["w"] as? Double ?? 0, h: j["h"] as? Double ?? 0)
        }
    }
    /// The same read-out as the new engine sees it.
    static func looks(_ name: String) -> [(id: String, look: WhatIsIt.Look)] { folder.map { looks(at: $0.appendingPathComponent(name)) } ?? [] }
    static func looks(at u: URL) -> [(id: String, look: WhatIsIt.Look)] {
        guard let t = try? String(contentsOf: u, encoding: .utf8) else { return [] }
        func num(_ v: Any?) -> Double { (v as? NSNumber)?.doubleValue ?? 0 }
        return t.split(separator: "\n").compactMap { l in
            guard let j = try? JSONSerialization.jsonObject(with: Data(l.utf8)) as? [String: Any], let id = j["id"] as? String else { return nil }
            var k = WhatIsIt.Look(); k.width = num(j["w"]); k.height = num(j["h"]); k.screenshot = (j["png"] as? Bool ?? false) && max(k.width, k.height) / max(1, min(k.width, k.height)) >= 1.9
            k.pieces = (j["lines"] as? [[String: Any]] ?? []).map { o in let b = o["b"] as? [Any] ?? [0, 0, 0, 0]; return .init(text: o["t"] as? String ?? "", x: num(b[0]), y: num(b[1]), w: num(b[2]), h: num(b[3])) }
            for a in j["labels"] as? [[Any]] ?? [] { if let n = a[0] as? String { k.labels[n] = num(a[1]) } }
            k.faces = (j["faces"] as? [Any] ?? []).map(num); k.animals = (j["animals"] as? [[Any]] ?? []).map { num($0[1]) }
            k.codes = (j["codes"] as? [[String: Any]] ?? []).map { .init(kind: $0["kind"] as? String ?? "", says: $0["says"] as? String ?? "", area: num($0["area"])) }
            k.scam = ScamAnalyzer.analyze(k.pieces.map(\.text).joined(separator: "\n")).verdict == .likelyScam
            k.text = ChainRunner.rows(k.pieces.map { DocEngine.OCRLine(text: $0.text, box: CGRect(x: $0.x, y: $0.y, width: $0.w, height: $0.h)) }); k.adds = WhatIsItEyes.adds(k.text)
            return (id, k)
        }
    }
    static func rows(_ name: String) -> [[String]] {
        guard let u = folder?.appendingPathComponent(name), let t = try? String(contentsOf: u, encoding: .utf8) else { return [] }
        return t.split(separator: "\n").map { $0.components(separatedBy: "\t") }
    }
    private func say(_ who: String, _ id: String, _ a: String) { print("SCORE|\(who)|\(id)|\(a)") }

    @MainActor func testTodaysRecognisers() throws {
        try XCTSkipIf(Self.folder == nil, "no test set here")
        let tools = ToolHandoff.tools(for: .image).filter { id in id != "fileviewer" && TOOLS.contains { $0.id == id } }
        let chains = ChainStore.offers(for: .image, mine: [], last: nil)
        for s in Self.shots("real.jsonl") + Self.shots("made.jsonl") {
            let shot = s.png && max(s.w, s.h) / max(1, min(s.w, s.h)) >= 1.9
            var c = Guide.Clues(); c.text = s.fast; c.labels = s.labels.filter { $0.1 > 0.2 }.prefix(12).map(\.0); c.faces = s.faces; c.barcode = s.codes > 0; c.light = s.light; c.screenshot = shot
            let g = Guide.guess(c, kind: .image)
            say("page", s.id, "\(g?.tool ?? g?.block?.rawValue ?? "-")")
            // What the page puts in front of the person: the suggested job, then the first jobs behind its goal.
            let goals = Guide.sort(kind: .image, count: 1, tools: tools, chains: chains, voices: false)
            let under = goals.first { $0.goal == g?.goal }?.options ?? []
            let top = g.flatMap { Guide.pick($0, from: under) }
            say("jobs", s.id, ([top].compactMap { $0 } + under.filter { $0 != top }).prefix(4).map(\.id).joined(separator: ","))
            let seen = PhotoFinder.Seen(modified: 0, labels: s.labels.filter { $0.1 > 0.25 }.prefix(12).map(\.0), text: s.plain, faces: s.faces, codes: s.codes, screenshot: shot)
            say("home", s.id, ReadyForYou.kind(seen)?.rawValue ?? "-")
            let best = PhotoFinder.Kind.allCases.filter { ![.any, .photo].contains($0) }.map { ($0.rawValue, PhotoFinder.score(seen, for: $0)) }.max { $0.1 < $1.1 }
            say("finder", s.id, best.map { $0.1 >= PhotoFinder.threshold ? $0.0 : "-" } ?? "-")
            say("paper", s.id, Paper.classify(s.lines)?.kind.rawValue ?? "-")
            let text = s.lines.map(\.text).joined(separator: "\n")
            say("scan", s.id, text.isEmpty ? "-" : ScanSmart.read(text).kind.rawValue)
            say("grab", s.id, text.isEmpty ? "-" : DataGrab.detect(text).rawValue)
            say("receipts", s.id, DataGrab.looksLikeReceipt(text) ? "receipt" : "-")
        }
    }

    @MainActor func testTodaysFilesAndWords() async throws {
        try XCTSkipIf(Self.folder == nil, "no test set here")
        let dir = Self.folder!.appendingPathComponent("files")
        for u in ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []).sorted(by: { $0.path < $1.path }) where u.lastPathComponent != "files.json" {
            let g = await Task.detached { FileLanding.given(for: [u]) }.value
            let ext: String = { if case .file(_, let e) = g.payload { return e }; return "" }()
            say("file", u.lastPathComponent, "\(g.payload.kind.rawValue)|\(g.label)|\(ext)|\(g.fault.map { "\($0)" } ?? "fine")")
        }
        for r in Self.rows("texts.tsv") where r.count > 3 {
            let t = r[3].replacingOccurrences(of: "\\n", with: "\n").replacingOccurrences(of: "\\t", with: "\t"), g = Given.from(text: t)
            say("text", r[0], "\(g?.label ?? "-")|\(DataGrab.detect(t).rawValue)|\(ScamAnalyzer.analyze(t).verdict)")
        }
        let flows = ChainTemplates.listed
        for r in Self.rows("wishes.tsv") where r.count > 5 {
            let q = r[4], a = ChainPlanner.answer(q), hits = BuilderView.meaningHits(q, flows: flows).prefix(4).map(\.id).joined(separator: ",")
            say("wish", r[0], "\(QuickAnswer.answer(q) != nil ? "quick" : "-")|\(ReminderWords.isReminder(q) ? "reminder" : "-")|\(a.tool?.id ?? "-")|\(a.chain.map { $0.steps.map(\.block.rawValue).joined(separator: "+") } ?? "-")|\(hits)")
        }
    }

    // MARK: the one engine

    /// "photo", "restaurant-bill" → what the page would hold, said surely.
    static func held(_ k: String, _ marks: [String]) -> (WhatIsIt.Answer, ChainPayload)? {
        let one = UIGraphicsImageRenderer(size: CGSize(width: 20, height: 20)).image { _ in }
        let types: [String: (RealType, ChainPayload)] = ["photo": (.photo, .image(one)), "screenshot": (.photo, .image(one)), "video": (.video, .video(URL(fileURLWithPath: "/a.mov"))), "audio": (.audio, .file(Data(), ext: "m4a")),
            "pdf": (.pdf, .file(Data(), ext: "pdf")), "text": (.text, .text("Some words")), "link": (.link, .text("https://example.com/a")), "zip": (.zip, .file(Data(), ext: "zip")), "word": (.word, .file(Data(), ext: "docx")), "sheet": (.sheet, .file(Data(), ext: "csv"))]
        guard let (t, p) = types[k] else { return nil }
        var a = WhatIsIt.Answer(type: t)
        for m in marks { if let s = WhatIsIt.Subject(rawValue: m), a.subject == nil { a.subject = s; a.sure = true; a.chance = 1 } else if let x = WhatIsIt.Mark(rawValue: m) { a.marks.append(x) } }
        if marks.contains("speech") { a.marks.append(.speech) }
        if marks.contains("locked-pdf") { a.state = .locked }
        return (a, p)
    }

    @MainActor func testTheOneEngine() async throws {
        try XCTSkipIf(Self.folder == nil, "no test set here")
        XCTAssertNotNil(WhatIsItModel.shared); XCTAssertNotNil(Joining.shared)
        let photo = ChainPayload.image(UIGraphicsImageRenderer(size: CGSize(width: 20, height: 20)).image { _ in })
        for s in Self.looks("real.jsonl") + Self.looks("made.jsonl") {
            let a = WhatIsIt.decide(s.look), jobs = PageJobs.list(a, photo, word: false).map(\.id)
            say("newpage", s.id, "\(a.subject?.rawValue ?? "-")|\(a.sure)|\(String(format: "%.3f", a.chance))|\(a.maybe.map(\.rawValue).joined(separator: ","))|\(jobs.joined(separator: ","))|\(s.look.adds)")
        }
        let dir = Self.folder!.appendingPathComponent("files")
        for u in ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []).sorted(by: { $0.path < $1.path }) where u.lastPathComponent != "files.json" {
            let r = RealType.of(u); say("newfile", u.lastPathComponent, "\(r.type.rawValue)|\(r.ext)|\(r.state.rawValue)")
            let g = await Task.detached { FileLanding.given(for: [u]) }.value
            say("landed", u.lastPathComponent, "\(g.payload.kind.rawValue)|\(g.fault.map { "\($0)" } ?? "fine")")
        }
        for r in Self.rows("texts.tsv") where r.count > 3 {
            var k = WhatIsIt.Look(type: .text); k.text = r[3].replacingOccurrences(of: "\\n", with: "\n").replacingOccurrences(of: "\\t", with: "\t"); k.scam = ScamAnalyzer.analyze(k.text).verdict == .likelyScam
            let a = WhatIsIt.decide(k); say("newtext", r[0], "\(a.subject?.rawValue ?? "-")|\(a.sure)|\(String(format: "%.2f", a.chance))|\(a.maybe.map(\.rawValue).joined(separator: ","))|\(PageJobs.list(a, .text(k.text), word: false).map(\.id).joined(separator: ","))")
        }
    }

    @MainActor func testWhatTheyWant() throws {
        try XCTSkipIf(Self.folder == nil, "no test set here")
        func told(_ w: Wish) -> String { "\(w.want.rawValue)|\(w.jobs.joined(separator: ","))|\(w.sure)|\(w.plan.map { $0.steps.map(\.block.rawValue).joined(separator: "+") } ?? "")|\(w.answer ?? "")|\(w.cannot.joined(separator: "; "))" }
        for (file, first, marksAt) in [("wishes.tsv", 4, 3), ("withfile.tsv", 1, 0)] {
            for (i, r) in Self.rows(file).enumerated() where r.count > first + 1 {
                let p = r[0].split(separator: " ").map(String.init), id = marksAt == 3 ? r[0] : "f\(i)"
                let kind = marksAt == 3 ? r[2] : p[0], marks = marksAt == 3 ? (r[3] == "none" ? [] : [r[3]]) : Array(p.dropFirst(2))
                if let (a, load) = Self.held(kind, marks) { say("newwish", id, told(Wish.read(r[first], file: a, kind: load.kind, offered: PageJobs.all(a, load)))) }
                else { say("newwish", id, told(Wish.read(r[first], tools: BuilderView.meaningHits(Wish.named(r[first]), flows: ChainTemplates.listed).filter { $0.kind == .tool }.map { "tool-" + $0.id }))) }
            }
        }
    }
}

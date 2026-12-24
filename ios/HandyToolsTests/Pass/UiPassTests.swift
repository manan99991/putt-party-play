import XCTest
import UIKit
import AVFoundation
@testable import HandyTools

/// Goes through a list (encoded) and keeps what the page would show; some are run on real files, and the files kept to be opened.
@MainActor final class UiPassTests: XCTestCase {
    private func lines(_ n: String) throws -> [String] {
        let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: n, withExtension: "txt"))
        let d = try XCTUnwrap(Data(base64Encoded: String(contentsOf: u, encoding: .utf8), options: .ignoreUnknownCharacters))
        return String(decoding: d, as: UTF8.self).split(separator: "\n").map(String.init)
    }
    private var out: URL { URL(fileURLWithPath: ProcessInfo.processInfo.environment["SHOTS_DIR"] ?? NSTemporaryDirectory()) }
    private func keep(_ s: String, _ n: String) { try? Data(s.utf8).base64EncodedData().write(to: out.appendingPathComponent(n)) }

    private func say(_ p: Describe.Plan) -> String {
        let st = p.chain.steps.map { s in s.block.rawValue + "(" + s.settings.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" }.joined(separator: ",") + ")" }
        let adds = p.more.filter { m in !p.chain.steps.contains { $0.block == m.step.block } }.compactMap { m in PlanFill.put(p.chain, m.chain.steps.first { $0.block == m.step.block } ?? m.step).map { "ADD[\(Describe.say(m.step))] -> " + Describe.lines($0).map(\.text).joined(separator: " / ") } }
        return "PLAN " + Describe.lines(p.chain).map(\.text).joined(separator: " / ") + " | NOT " + p.not.joined(separator: "; ") + (p.elsewhere.map { " | FORTHAT @\($0) \(PlanPage.label($0) ?? "-")" } ?? "") + (adds.isEmpty ? "" : " | " + adds.joined(separator: " | "))
            + (p.unlocks ? " | UNLOCKS" : "") + (p.chain.steps.contains(where: Describe.waits) ? " | WAITS" : "") + " | NAME \(p.chain.name) | RAW \(st.joined(separator: "+")) combine=\(p.chain.combine == true) collage=\(p.chain.collage == true) gif=\(p.chain.gif == true) finish=\(p.chain.finish?.kind.rawValue ?? "-")"
            + " | PROBLEM \(p.chain.problem(starting: p.chain.startsWith ?? .image) ?? "-") | NEAR " + p.near.map { PlanPage.label($0) ?? $0 }.joined(separator: ", ")
    }
    private func say(_ s: Describe.Said, _ deep: Int = 0) -> String {
        switch s {
        case .plan(let p): return say(p)
        case .ask(let q):
            let one = q.doubt.map { "SEE " + say($0) } ?? q.plans.map { say($0.0) } ?? (deep > 0 ? "" : say(Describe.read(q.first.1), 1))
            let two = q.doubt != nil ? "SAY AGAIN" : q.plans.map { say($0.1) } ?? (deep > 0 ? "" : say(Describe.read(q.second.1), 1))
            return "ASK \(q.question) [1: \(q.first.0)] [2: \(q.second.0)]\n   1=> \(one)\n   2=> \(two)"
        case .own(let id, let not, let near, let steps): return "OWN @\(id) \(PlanPage.label(id) ?? "-") | NOT \(not.joined(separator: "; ")) | NEAR \(near.map { PlanPage.label($0) ?? $0 }.joined(separator: ", "))" + (steps.map { "\n   STEPS=> \(say($0))" } ?? "")
        case .none(let c, let near, let maybe): return "NONE \(c.joined(separator: "; ")) | NEAR \(near.map { PlanPage.label($0) ?? $0 }.joined(separator: ", "))" + (maybe.map { "\n   MAYBE=> \(say($0))" } ?? "")
        }
    }
    func testEach() throws {
        let all = try lines("up-list"); XCTAssertEqual(all.count, 80); var r = ""
        for (n, l) in all.enumerated() { r += "## \(n + 1) \(l)\n\(say(Describe.read(l)))\n" }
        keep(r, "each.dat")
    }
    func testOnFiles() async throws {
        executionTimeAllowance = 2400
        let all = try lines("up-list"); var r = ""
        for pair in try lines("up-pairs") {
            let p = pair.split(separator: " "), n = Int(p[0])!, name = String(p[1]) as NSString, l = all[n - 1]
            var plan: Describe.Plan?
            switch Describe.read(l) { case .plan(let x): plan = x; case .own(_, _, _, let x): plan = x; case .ask(let q): plan = q.doubt ?? q.plans?.0; if plan == nil, case .plan(let x) = Describe.read(q.first.1) { plan = x }; case .none(_, _, let x): plan = x }
            guard let c = plan?.chain, !c.steps.isEmpty else { r += "## \(n) no plan to run\n"; continue }
            let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: name.deletingPathExtension, withExtension: name.pathExtension)), d = try Data(contentsOf: u), ext = name.pathExtension
            var first: ChainPayload
            if ext == "mp4" { let t = FileManager.default.temporaryDirectory.appendingPathComponent("up-\(n).mp4"); try? FileManager.default.removeItem(at: t); try d.write(to: t); first = .video(t) }
            else if ext == "txt" { first = .text(String(decoding: d, as: UTF8.self)) }
            else if ext == "pdf" || ext == "mp3" { first = .file(d, ext: ext) }
            else { first = BigPhoto.open(d).map { .image($0) } ?? .file(d, ext: ext) }
            guard c.steps.first.map({ first.kind.feeds($0.block.takes) }) ?? false else { r += "## \(n) \(l)\n\(Describe.lines(c).map(\.text).joined(separator: " / "))\nWRONG KIND of file for the first step \(c.steps[0].block.rawValue)\n"; continue }
            if let i = c.steps.firstIndex(where: Describe.waits) { r += "## \(n) waits for words at step \(i + 1)\n"; continue }
            let t0 = Date(); var said = "", seen: URL?
            func save(_ x: ChainPayload, _ tag: String) {
                switch x {
                case .text(let t): try? Data(t.utf8).base64EncodedData().write(to: out.appendingPathComponent("r\(n)\(tag).txt64")); said += "text \(t.count) letters"
                case .image(let i): try? (i.cgImage?.alphaInfo == .none || i.cgImage?.alphaInfo == .noneSkipLast ? i.jpegData(compressionQuality: 0.8) : i.pngData())?.write(to: out.appendingPathComponent("r\(n)\(tag).img")); said += "image \(Int(i.size.width * i.scale))x\(Int(i.size.height * i.scale))"
                case .file(let f, let e): try? f.write(to: out.appendingPathComponent("r\(n)\(tag).\(e)")); said += "file .\(e) \(f.count) bytes"
                case .video(let v): seen = v; let size = (try? FileManager.default.attributesOfItem(atPath: v.path)[.size] as? Int) ?? 0; said += "video .\(v.pathExtension) \(size) bytes"
                    if size < 3_000_000 { let to = out.appendingPathComponent("r\(n)\(tag).\(v.pathExtension)"); try? FileManager.default.removeItem(at: to); try? FileManager.default.copyItem(at: v, to: to) }
                }
            }
            let left: ChainPayload = first, tool = c
            let came = await Deadline.run(420) { await ChainRunner.runKeepingBest(tool, input: left) }
            guard let came else { r += "NEVER CAME BACK in 420 s\n"; continue }
            switch came {
            case .done(let x): said = "DONE "; save(x, "")
            case .partial(let x, let f): said = "PARTIAL \(f) "; save(x, "p")
            case .failed(let f): said = "FAILED \(f)"
            }
            if let v = seen {
                let a = AVURLAsset(url: v), t = (try? await a.load(.duration).seconds) ?? 0, vt = (try? await a.loadTracks(withMediaType: .video)) ?? [], at = (try? await a.loadTracks(withMediaType: .audio)) ?? []
                let w = (try? await vt.first?.load(.naturalSize)) ?? .zero
                said += String(format: " lasts %.2f s, %.0fx%.0f, sound tracks %d", t, w.width, w.height, at.count)
                let g = AVAssetImageGenerator(asset: a); g.appliesPreferredTrackTransform = true; g.maximumSize = CGSize(width: 480, height: 480)
                if let f = try? await g.image(at: CMTime(seconds: t / 2, preferredTimescale: 600)).image { try? UIImage(cgImage: f).jpegData(compressionQuality: 0.6)?.write(to: out.appendingPathComponent("r\(n)-frame.img")) }
            }
            r += "## \(n) \(l)\n\(Describe.lines(c).map(\.text).joined(separator: " / "))\n\(said) in \(Int(Date().timeIntervalSince(t0))) s\n"; keep(r, "files.dat")
        }
        keep(r, "files.dat")
    }
    /// Tools put together by hand, on papers that aren't straight and on long things: is all of it there?
    func testLongAndCrooked() async throws {
        executionTimeAllowance = 5400; var r = ""
        func s(_ b: Block, _ x: [String: String] = [:]) -> ChainStep { ChainStep(block: b, settings: x) }
        let jobs: [(String, [ChainStep], String)] = [
            ("t0", [s(.readText), s(.makeTable)], "up-mat0.jpg"), ("t1", [s(.readText), s(.makeTable)], "up-mat1.jpg"), ("t2", [s(.readText), s(.makeTable)], "up-mat2.jpg"), ("t3", [s(.readText), s(.makeTable)], "up-table.png"),
            ("card", [s(.readText), s(.businessCard)], "up-dentist.jpg"), ("day", [s(.readText), s(.calendarEvent)], "up-poster.jpg"),
            ("lock", [s(.pdfLock, ["password": "Heron42"])], "up-lease.pdf"), ("scan", [s(.pdfText)], "up-scan.pdf"),
            ("loud", [s(.readAloud)], "up-long.txt"), ("again", [s(.rewrite)], "up-long.txt"),
            ("v25", [s(.voiceChange, ["voice": "deep"])], "up-25.m4a"), ("v40", [s(.voiceChange, ["voice": "deep"])], "up-40.m4a"), ("r25", [s(.voiceChange, ["voice": "robot"])], "up-25.m4a")]
        for (tag, steps, name) in jobs {
            let f = name as NSString, u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: f.deletingPathExtension, withExtension: f.pathExtension)), d = try Data(contentsOf: u), t0 = Date()
            let first: ChainPayload = f.pathExtension == "txt" ? .text(String(decoding: d, as: UTF8.self)) : ["pdf", "m4a"].contains(f.pathExtension) ? .file(d, ext: f.pathExtension) : (BigPhoto.open(d).map { .image($0) } ?? .file(d, ext: f.pathExtension))
            let c = Chain(id: UUID().uuidString, name: "Mine", steps: steps)
            func save(_ x: ChainPayload) async -> String {
                switch x {
                case .text(let t): try? Data(t.utf8).write(to: out.appendingPathComponent("\(tag).txt")); return "text \(t.count) letters"
                case .file(let f, let e):
                    let to = out.appendingPathComponent("\(tag).\(e)"); try? f.write(to: to)
                    let secs = ["m4a", "wav", "caf", "mp3"].contains(e) ? (try? await AVURLAsset(url: to).load(.duration).seconds) ?? 0 : 0
                    if f.count > 3_000_000 { try? FileManager.default.removeItem(at: to) }
                    return "file .\(e) \(f.count) bytes, \(Int(secs)) s"
                case .image, .video: return "a picture or a video"
                }
            }
            let left: ChainPayload = first, tool = c
            let came = await Deadline.run(420) { await ChainRunner.runKeepingBest(tool, input: left) }
            guard let came else { r += "NEVER CAME BACK in 420 s\n"; continue }
            switch came {
            case .done(let x): r += "\(tag) DONE \(await save(x))"
            case .partial(let x, let why): r += "\(tag) PARTIAL \(why) \(await save(x))"
            case .failed(let why): r += "\(tag) FAILED \(why)"
            }
            r += " in \(Int(Date().timeIntervalSince(t0))) s\n"; try? Data(r.utf8).write(to: out.appendingPathComponent("long.txt"))
        }
    }
}

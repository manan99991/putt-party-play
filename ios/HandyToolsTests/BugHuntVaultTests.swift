import XCTest
import AVFoundation
import CryptoKit
import UIKit
import QuickLook
@testable import HandyTools

/// Bug hunt, file sweep, the Vault door (26 Dec, Manan: a video kept in the Vault opened to a blank "Couldn't open this item.").
/// Every file in the bug-hunt corpus (.github/tools/bughunt/make-corpus.py) is locked into a test Vault the way the File and
/// Photo buttons lock it (with its own name's ending, right or wrong), the Vault is opened again as after a relaunch, and the
/// file is opened the way the viewer opens it. A readable file must reach its viewer (video/audio play, photos draw, PDFs and
/// text go to Quick Look); one iPhone can't play must get the plain reason with Export — never a blank sheet, a hang or a crash.
/// Runs only in the bug hunt (BUGHUNT=1); prints `BUGHUNT|` lines like the other sweeps.
@MainActor final class BugHuntVaultTests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }

    func testEveryCorpusFileOpensFromTheVault() async throws {
        if env["BUGHUNT"] != "1" { throw XCTSkip("bug hunt only (BUGHUNT=1)") }
        let dir = URL(fileURLWithPath: try XCTUnwrap(env["BUGHUNT_CORPUS"], "BUGHUNT_CORPUS not set"))
        let lines = try String(contentsOf: dir.appendingPathComponent("manifest.tsv"), encoding: .utf8).split(separator: "\n")
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("hunt-vault-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder); VaultOpen.clear() }
        let key = SymmetricKey(size: .bits256)
        var bad = 0
        for l in lines {
            let f = l.split(separator: "\t", omittingEmptySubsequences: false).map(String.init); guard f.count >= 4 else { continue }
            let (name, family, expect, real) = (f[0], f[1], f[2], f[3]), url = dir.appendingPathComponent(name)
            guard let size = (try? url.resourceValues(forKeys: [.fileSizeKey]))?.fileSize, size > 0, size < 400_000_000,
                  let data = try? Data(contentsOf: url, options: .mappedIfSafe) else { continue }
            let kind: VaultStore.Item.Kind = family == "photo" ? .photo : family == "video" ? .video : .document
            let store = VaultStore(folder: folder); await store.open(with: key)
            guard let id = store.addBlob(data, kind: kind, title: name, ext: url.pathExtension.isEmpty ? nil : url.pathExtension) else {
                print("BUGHUNT|FAIL|vault|\(name)|couldn't be locked in"); bad += 1; continue
            }
            store.lock()
            let again = VaultStore(folder: folder); await again.open(with: key)      // as after a relaunch
            guard let item = again.items.first(where: { $0.id == id }), let s = again.sealed(for: item) else {
                print("BUGHUNT|FAIL|vault|\(name)|gone after a relaunch"); bad += 1; continue
            }
            let t0 = Date()
            let r = await VaultOpen.prepare(sealed: s.url, key: s.key, storedExt: item.fileExt, id: id)
            var why: [String] = [], how = "?"
            switch r {
            case .failure(let e): how = "failed-\(e.code)"; if expect == "open" || expect == "renamed" { why.append("readable \(real) didn't open: \(e.code)") }
            case .success(let ok):
                how = "\(ok.show)-\(ok.ext)"
                if expect == "open" || expect == "renamed" {
                    switch family {
                    case "video", "audio":
                        let playable = (try? await AVURLAsset(url: ok.url).load(.isPlayable)) ?? false
                        // A kind iPhone can't play (WebM, MKV, OGG…) gets the explanation with Export: honest, not a finding.
                        if ok.show != .player { why.append("\(family) opened as \(ok.show) (.\(ok.ext))") }
                        else if !playable, !VaultOpen.unplayable.contains(ok.ext) { why.append("player can't play .\(ok.ext) and no reason is given") }
                        how += playable ? "-plays" : "-explained"
                    case "photo":
                        if ok.show != .picture { why.append("photo opened as \(ok.show) (.\(ok.ext))") }
                        else if UIImage(contentsOfFile: ok.url.path) == nil, !QLPreviewControllerShim.canPreview(ok.url) { why.append("photo .\(ok.ext) neither draws nor previews") }
                    case "pdf": if ok.ext != "pdf" { why.append("PDF kept the ending .\(ok.ext)") }
                    default: break
                    }
                    if expect == "renamed", FileSniff.contradicts(name: ok.ext, content: real) { why.append("kept the wrong ending .\(ok.ext) (it's \(real))") }
                }
            }
            let took = Date().timeIntervalSince(t0)
            if took > 10 { why.append(String(format: "took %.0f s to open", took)) }
            print("BUGHUNT|VAULT|\(name)|\(expect)|\(how)|\(String(format: "%.1f", took))s")
            for w in why { print("BUGHUNT|FAIL|vault|\(name)|\(w)"); bad += 1 }
            again.lock()
            try? FileManager.default.removeItem(at: folder); try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        }
        XCTAssertEqual(bad, 0, "\(bad) Vault findings — see BUGHUNT|FAIL|vault lines")
    }
}

private enum QLPreviewControllerShim { static func canPreview(_ u: URL) -> Bool { QLPreviewController.canPreview(u as NSURL) } }

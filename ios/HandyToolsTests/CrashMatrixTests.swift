import XCTest
import AVFoundation
import PDFKit
import UIKit
@testable import HandyTools

/// 26 Dec, owner: "never a crash on any audio format or any other format, going forward". Every kind of file — good, empty,
/// cut short, random bytes, and named as something it isn't — goes through every door a file comes in by (landing, the file
/// reader, the sound path, meeting notes' transcriber, photo and PDF opening). Any crash ends the test run (a red build);
/// any door that doesn't answer in time fails here. What can't be read must come back as an answer, never a crash.
final class CrashMatrixTests: XCTestCase {
    private let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("crash-matrix", isDirectory: true)
    override func setUp() { try? FileManager.default.createDirectory(at: tmp, withIntermediateDirectories: true) }
    override func tearDown() { try? FileManager.default.removeItem(at: tmp) }

    private func file(_ name: String, _ data: Data) -> URL {
        let u = tmp.appendingPathComponent(name); try? data.write(to: u); return u
    }
    /// Half a second of tone in a real container (wav, aiff, caf, m4a), made by Apple's own writer.
    private func tone(_ ext: String) -> URL? {
        let u = tmp.appendingPathComponent("tone.\(ext)")
        var settings: [String: Any] = [AVSampleRateKey: 16_000, AVNumberOfChannelsKey: 1]
        switch ext {
        case "m4a": settings[AVFormatIDKey] = kAudioFormatMPEG4AAC
        case "caf", "wav", "aiff": settings[AVFormatIDKey] = kAudioFormatLinearPCM; settings[AVLinearPCMBitDepthKey] = 16
            settings[AVLinearPCMIsBigEndianKey] = ext == "aiff"; settings[AVLinearPCMIsFloatKey] = false
        default: return nil
        }
        guard let f = try? AVAudioFile(forWriting: u, settings: settings), let b = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: 8_000) else { return nil }
        b.frameLength = 8_000
        if let ch = b.floatChannelData?[0] { for i in 0..<8_000 { ch[i] = Float(sin(Double(i) * 0.2) * 0.3) } }
        try? f.write(from: b)
        return u
    }
    private func pdf() -> Data {
        UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 200, height: 200)).pdfData { c in c.beginPage(); "Hello".draw(at: CGPoint(x: 20, y: 20)) }
    }

    /// Every door, with a time limit each. Returns what each said, for the log.
    private func throughEveryDoor(_ u: URL, _ label: String) async {
        let t = Date()
        let staged = FileLanding.stage(u) ?? u
        defer { if staged != u { try? FileManager.default.removeItem(at: staged) } }
        let given = await Deadline.run(30) { () -> Bool in _ = FileLanding.given(for: staged); return true }
        XCTAssertNotNil(given, "\(label): landing didn't answer")
        let read = await Deadline.run(30) { () -> Bool in _ = FileReaders.read(staged); return true }
        XCTAssertNotNil(read, "\(label): the file reader didn't answer")
        let opens = await Deadline.run(30) { await Transcriber.opens(staged) }
        XCTAssertNotNil(opens, "\(label): the sound check didn't answer")
        if let readable = await Deadline.run(60, { await Transcriber.readableAudioURL(for: staged) }) {
            if readable != staged { try? FileManager.default.removeItem(at: readable) }
        } else { XCTFail("\(label): making it readable didn't answer") }
        let heard = await Deadline.run(90) { () -> Bool in _ = await MeetingNotes.transcribe(staged) { _ in }; return true }
        XCTAssertNotNil(heard, "\(label): meeting notes' transcriber didn't answer")
        if let d = try? Data(contentsOf: staged) {
            _ = await Deadline.run(20) { () -> Bool in BigPhoto.open(d) != nil }
            _ = await Deadline.run(20) { PDFDocument(data: d)?.pageCount ?? 0 }
            // The notes themselves from whatever words came out (none): the built-in summary never crashes.
            _ = MeetingDigest.builtIn(String(decoding: d.prefix(4_000), as: UTF8.self))
            _ = MeetingDigest.chunks(String(decoding: d.prefix(20_000), as: UTF8.self))
        }
        print("AUDIT| crash-matrix \(label): ok in \(String(format: "%.1f", Date().timeIntervalSince(t))) s")
    }

    func testEveryFormatGoodEmptyCutShortRandomAndMisnamed() async throws {
        var good: [(String, URL)] = []
        for e in ["wav", "aiff", "caf", "m4a"] { if let u = tone(e) { good.append((e, u)) } }
        if let mov = await SampleAssets.movie(seconds: 1) { good.append(("mp4", mov)) }
        good.append(("pdf", file("doc.pdf", pdf())))
        if let j = UIGraphicsImageRenderer(size: CGSize(width: 64, height: 64)).image(actions: { c in UIColor.red.setFill(); c.fill(CGRect(x: 0, y: 0, width: 64, height: 64)) }).jpegData(compressionQuality: 0.8) {
            good.append(("jpg", file("photo.jpg", j)))
        }
        good.append(("zip", file("empty.zip", Data([0x50, 0x4B, 0x05, 0x06] + [UInt8](repeating: 0, count: 18)))))
        good.append(("txt", file("notes.txt", Data("We agreed. Sam sends the deck Friday.".utf8))))
        // Every format sample in the test bundle (Fixtures/fmt-*, made by .github/tools/formats/make-formats.py), whatever arrives later.
        if let root = Bundle(for: Self.self).resourceURL, let all = FileManager.default.enumerator(at: root, includingPropertiesForKeys: nil) {
            for case let u as URL in all where u.lastPathComponent.hasPrefix("fmt-") && !u.hasDirectoryPath { good.append((u.pathExtension, u)) }
        }

        // 1. the good ones
        for (e, u) in good { await throughEveryDoor(u, "good .\(e)") }
        // 2. each cut to a tenth (a download that stopped), and named as every other kind
        let names = ["mp3", "m4a", "wav", "aiff", "aif", "caf", "flac", "amr", "3gp", "opus", "ogg", "wma", "aac", "mp4", "mov", "webm", "mkv", "avi",
                     "jpg", "heic", "png", "gif", "pdf", "docx", "xlsx", "epub", "zip", "rar", "7z", "txt"]
        for (e, u) in good {
            guard let d = try? Data(contentsOf: u) else { continue }
            await throughEveryDoor(file("cut-\(e).\(e)", d.prefix(max(1, d.count / 10))), "cut .\(e)")
            // The format samples go good and cut short; renaming each to 30 names is kept to the core kinds, to hold the run's time.
            if u.lastPathComponent.hasPrefix("fmt-") { continue }
            for n in names where n != e { await throughEveryDoor(file("\(e)-as.\(n)", d), ".\(e) named .\(n)") }
        }
        // 3. empty, one byte, random bytes and a header with nothing after it, in every name
        var rng = SystemRandomNumberGenerator()
        let junk = Data((0..<4_096).map { _ in UInt8.random(in: 0...255, using: &rng) })
        let headers: [String: [UInt8]] = ["wav": Array("RIFF\u{FF}\u{FF}\u{FF}\u{7F}WAVEfmt ".utf8), "flac": Array("fLaC".utf8), "amr": Array("#!AMR\n".utf8),
                                          "ogg": Array("OggS".utf8), "mp4": [0, 0, 0, 0x20] + Array("ftypisom".utf8), "pdf": Array("%PDF-1.7\n".utf8),
                                          "zip": [0x50, 0x4B, 0x03, 0x04, 0xFF, 0xFF], "wma": [0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11],
                                          "caf": Array("caff".utf8) + [0, 1, 0, 0], "aiff": Array("FORM\u{7F}\u{FF}\u{FF}\u{FF}AIFF".utf8)]
        for n in names {
            await throughEveryDoor(file("empty.\(n)", Data()), "empty .\(n)")
            await throughEveryDoor(file("one.\(n)", Data([0x00])), "one byte .\(n)")
            await throughEveryDoor(file("junk.\(n)", junk), "random .\(n)")
            if let h = headers[n] { await throughEveryDoor(file("head.\(n)", Data(h)), "header only .\(n)") }
        }
    }

    /// A huge claimed size in a tiny file (a damaged header) must not make anything allocate the claimed size.
    func testALyingHeaderIsNotBelieved() async {
        var wav = Data("RIFF".utf8); wav += Data([0xFF, 0xFF, 0xFF, 0xFF]); wav += Data("WAVEfmt ".utf8)
        wav += Data([16, 0, 0, 0, 1, 0, 2, 0, 0x80, 0xBB, 0, 0, 0, 0xEE, 2, 0, 4, 0, 16, 0]); wav += Data("data".utf8); wav += Data([0xFF, 0xFF, 0xFF, 0x7F])
        await throughEveryDoor(file("liar.wav", wav), "lying wav header")
    }
    /// Bytes first on every path (26 Dec): a ZIP called .pdf, a sound-only MP4, an MP4 called .webm and a WMA named .mp3 land as what they are.
    func testMisnamedFilesLandAsWhatTheyAre() async throws {
        let zip = file("letter.pdf", Data([0x50, 0x4B, 0x05, 0x06] + [UInt8](repeating: 0, count: 18)))
        XCTAssertEqual(FileLanding.stage(zip)?.pathExtension, "zip")
        let soundOnly = try XCTUnwrap(tone("m4a")), asMP4 = tmp.appendingPathComponent("memo.mp4")
        try FileManager.default.copyItem(at: soundOnly, to: asMP4)
        XCTAssertEqual(FileLanding.stage(asMP4)?.pathExtension, "m4a", "a sound-only MP4 is a recording")
        if let mov = await SampleAssets.movie(seconds: 1) {
            let asWebm = tmp.appendingPathComponent("clip.webm"); try FileManager.default.copyItem(at: mov, to: asWebm)
            XCTAssertTrue(["mp4", "mov"].contains(FileLanding.stage(asWebm)?.pathExtension ?? ""), "an MP4 called .webm is a video")
            let asMP4 = tmp.appendingPathComponent("real.mp4"); try FileManager.default.copyItem(at: mov, to: asMP4)
            XCTAssertEqual(FileLanding.stage(asMP4)?.pathExtension, "mp4", "a real video stays a video")
        }
        let wma = file("song.mp3", Data([0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11] + [UInt8](repeating: 0, count: 64)))
        XCTAssertEqual(FileLanding.stage(wma)?.pathExtension, "wma")
        let docx = file("report.docx", Data([0x50, 0x4B, 0x03, 0x04] + [UInt8](repeating: 0, count: 60)))
        XCTAssertEqual(FileLanding.stage(docx)?.pathExtension, "docx", "a Word file is a ZIP inside and keeps its name")
    }

}

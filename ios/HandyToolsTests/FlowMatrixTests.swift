import XCTest
import Speech
import AVFoundation
import ImageIO
import PDFKit
import UniformTypeIdentifiers
@testable import HandyTools

/// Every ready-made flow and the common pairs of steps, run on a realistic file and judged on the FINISHED FILE: its
/// kind, size, which way up, length and words. Driven from ChainTemplates and Block, so a new flow or step is tested the
/// day it's added, and one with no check for its result fails here.
///
/// Lines printed as "MATRIX|" are what docs/TOOL-UPGRADES.md is filled in from. UNPROVEN is not a pass: it means this
/// machine can't do that step (no speech model, no translator…), so it still needs a real iPhone.
final class FlowMatrixTests: XCTestCase {

    /// Steps that need something a simulator may not have. If they do give a result, it's checked like any other.
    private static let needsAPhone: [Block: String] = [
        .speechText: "speech model", .videoCaptions: "speech model", .translate: "translation pack", .rewrite: "Apple Intelligence",
        .cutout: "subject lifting", .sticker: "subject lifting", .passportPhoto: "a real face", .emojiFaces: "a real face",
        .stamp: "a saved signature", .identify: "Apple's image model",
    ]

    // MARK: Realistic files

    /// A photo as an iPhone stores it: turned on its side with a flag, and with the place it was taken.
    private static func phonePhoto(_ img: UIImage) throws -> Data {
        let cg = try XCTUnwrap(img.cgImage), w = cg.width, h = cg.height
        let ctx = try XCTUnwrap(CGContext(data: nil, width: h, height: w, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpace(name: CGColorSpace.sRGB)!,
                                          bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue))
        ctx.translateBy(x: CGFloat(h), y: 0); ctx.rotate(by: .pi / 2)
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        let out = NSMutableData()
        let dest = try XCTUnwrap(CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil))
        let gps: [CFString: Any] = [kCGImagePropertyGPSLatitude: 41.8781, kCGImagePropertyGPSLatitudeRef: "N", kCGImagePropertyGPSLongitude: 87.6298, kCGImagePropertyGPSLongitudeRef: "W"]
        let props: [CFString: Any] = [kCGImagePropertyOrientation: 6, kCGImageDestinationLossyCompressionQuality: 0.92, kCGImagePropertyGPSDictionary: gps]
        CGImageDestinationAddImage(dest, try XCTUnwrap(ctx.makeImage()), props as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return out as Data
    }

    private static func words(for blocks: [Block]) -> String {
        if blocks.contains(.pullDetails) { return "Call Maya on +1 312 555 0199 or write to maya@northwind.example. See https://northwind.example/prices" }
        if blocks.contains(.cleanLinks) { return "https://www.example.com/shoes?utm_source=mail&utm_medium=a&id=42" }
        if blocks.contains(.scamCheck) { return "URGENT: your account is suspended. Verify at http://paypal.secure-login.top and pay the fee in gift cards." }
        if blocks.contains(.chatLink) { return "+1 312 555 0199" }
        if blocks.contains(.businessCard) || blocks.contains(.contactQr) { return "Maya Patel\nProduct Designer\nNorthwind Studio\n+1 312 555 0199\nmaya@northwind.example" }
        if blocks.contains(.wifiQr) { return "Network: CafeGuest\nPassword: latte2026" }
        if blocks.contains(.makeTable) { return "Item  Qty  Price\nPens  4  2.50\nPaper  2  7.25" }
        if blocks.contains(.actionItems) { return "Sam: send the budget by Friday\nJo: book the venue on Monday" }
        if blocks.contains(.calendarEvent) { return "Book swap night\nDecember 30, 2027 6:30 PM\nTown Hall, 22 High Street" }
        if blocks.contains(.pullReceipt) || blocks.contains(.expenseRow) || blocks.contains(.returnBy) { return "BLUE BOTTLE COFFEE\nCappuccino 4.75\nCroissant 5.25\nTotal 10.00" }
        if blocks.contains(.priceCompare) { return "Pasta A 500 g $2.49\nPasta B 1 kg $3.99" }
        return "The council met on Tuesday to discuss the new library. Work starts in March and should take ten months. "
            + "Residents asked for longer opening hours and a quiet room. The budget is two million dollars. A second meeting follows in May."
    }

    private static func input(_ chain: Chain) async throws -> ChainPayload {
        let blocks = chain.steps.map(\.block)
        switch try XCTUnwrap(blocks.first).takes {
        case .image, .photoFile:
            let img: UIImage
            if blocks.first == .readCode { img = try XCTUnwrap(ChainText.qr("https://www.example.com/menu")) }
            else if blocks.first == .readText { img = blocks.dropFirst().contains(.makeTable) ? SampleAssets.table() : SampleAssets.paper(for: blocks.dropFirst().first { $0 != .cleanText }) }
            else if blocks.first == .stamp || blocks.contains(.photoPdf) { img = SampleAssets.document() }
            else { img = SampleAssets.photo() }
            return .file(try phonePhoto(img), ext: "jpg")
        case .video:
            let made = await SampleAssets.movie(seconds: 4, size: CGSize(width: 1280, height: 720), withSound: true)
            return .video(try XCTUnwrap(made))
        case .audio: return .file(SampleAssets.tone(seconds: 3), ext: "wav")
        case .pdf: return .file(SampleAssets.pdf(), ext: "pdf")
        case .text: return .text(words(for: blocks))
        case .file: throw XCTSkip("no step starts from a plain file")
        }
    }

    // MARK: Judging the finished file

    private struct Media { var seconds = 0.0; var size = CGSize.zero; var sounds = 0; var pictures = 0 }
    private static func media(_ u: URL) async throws -> Media {
        let a = AVURLAsset(url: u); var m = Media()
        m.seconds = try await a.load(.duration).seconds
        let v = try await a.loadTracks(withMediaType: .video)
        m.pictures = v.count; m.sounds = try await a.loadTracks(withMediaType: .audio).count
        if let t = v.first {
            let r = CGRect(origin: .zero, size: try await t.load(.naturalSize)).applying(try await t.load(.preferredTransform))
            m.size = CGSize(width: abs(r.width), height: abs(r.height))
        }
        return m
    }

    /// Everything wrong with what came out, in words. Empty: the job was done.
    private static func faults(_ chain: Chain, given: ChainPayload, made: ChainPayload) async throws -> [String] {
        var bad: [String] = []
        let blocks = chain.steps.map(\.block), last = try XCTUnwrap(blocks.last)
        func setting(_ b: Block, _ k: String) -> String? { chain.steps.last { $0.block == b }?.settings[k] }
        if !made.kind.feeds(last.gives) && made.kind != last.gives { bad.append("promised \(last.gives.label), made \(made.kind.label)") }

        switch made {
        case .text(let t):
            if t.trimmingCharacters(in: .whitespacesAndNewlines).count < 3 { bad.append("no words came out") }
            switch last {
            case .pullReceipt, .expenseRow: if !t.contains("13.72") && !t.contains("10.00") && !t.contains("44.6") { bad.append("the total isn't in it") }
            case .pullDetails: for w in ["555", "maya@northwind.example", "northwind.example/prices"] where !t.contains(w) { bad.append("lost \(w)") }
            case .cleanLinks: if t.contains("utm_") || !t.contains("id=42") { bad.append("wrong link: \(t)") }
            case .scamCheck: if blocks.first == .scamCheck, t.lowercased().contains("low risk") { bad.append("called a plain scam safe") }
            case .chatLink: if !t.contains("wa.me/13125550199") { bad.append("wrong chat link: \(t)") }
            case .summarize: if case .text(let was) = given, t.count >= was.count { bad.append("the summary is as long as the text") }
            case .readCode: if !t.contains("example.com/menu") { bad.append("wrong code: \(t)") }
            case .readText: if !t.uppercased().contains("BLUE BOTTLE") { bad.append("misread the page") }
            case .priceCompare: if !t.contains("3.99") && !t.lowercased().contains("brand b") { bad.append("didn't pick the cheaper one: \(t.prefix(120))") }
            case .actionItems: if blocks.first != .speechText, !t.lowercased().contains("budget") { bad.append("lost a task") }
            default: break
            }
        case .image(let img): bad += pictureFaults(img, bytes: nil, blocks: blocks, setting: setting)
        case .file(let d, let ext):
            if d.isEmpty { bad.append("an empty file") }
            if ChainPayload.isPhoto(ext) {
                guard let img = UIImage(data: d) else { return bad + ["the picture doesn't open"] }
                bad += pictureFaults(img, bytes: d.count, blocks: blocks, setting: setting)
                if blocks.contains(.stripLocation) || last == .shrinkImage || last == .hideSensitive {
                    let src = CGImageSourceCreateWithData(d as CFData, nil)
                    let p = src.flatMap { CGImageSourceCopyPropertiesAtIndex($0, 0, nil) as? [CFString: Any] }
                    if p?[kCGImagePropertyGPSDictionary] != nil { bad.append("the location is still in it") }
                }
            } else if ext == "pdf" {
                guard let doc = PDFDocument(data: d) else { return bad + ["the PDF doesn't open"] }
                let wasLocked = doc.isLocked
                if wasLocked, !doc.unlock(withPassword: setting(.pdfLock, "password") ?? "") { bad.append("its own password doesn't open it") }
                if doc.pageCount < 1 { bad.append("a PDF with no pages") }
                if last == .photoPdf || blocks.contains(.photoPdf), !(doc.string ?? "").uppercased().contains("AGREEMENT") {
                    bad.append("its words can't be searched; it says \u{201C}\((doc.string ?? "nothing").prefix(120))\u{201D}")
                    // What each part saw, so the cause can be named and not guessed at.
                    if case .file(let g, _) = given, let photo = UIImage(data: g) {
                        let page = PageFlatten.scan(photo).image
                        print("UPG|\(chain.id)|photo \(photo.size)|page \(page.size)|lines in the photo \(DocEngine.recognize(photo).count), in the page \(DocEngine.recognize(page).count): \(DocEngine.recognize(page).prefix(3).map(\.text))")
                    }
                }
                if last == .textPdf {
                    // From a photo: the longest word read on it must be in the document made from it.
                    var word = "library"
                    if blocks.first == .readText, case .file(let p, _) = given, let img = UIImage(data: p) {
                        let read: [String] = ChainText.documentText(ChainText.readDocument(img)).components(separatedBy: CharacterSet.letters.inverted)
                        word = read.max(by: { $0.count < $1.count }) ?? word
                    }
                    if !(doc.string ?? "").lowercased().contains(word.lowercased()) { bad.append("its words are missing (looked for \(word))") }
                }
                if last == .pdfPages, setting(.pdfPages, "pages") == "1", doc.pageCount != 1 { bad.append("\(doc.pageCount) pages, not 1") }
                if last == .pdfLock, setting(.pdfLock, "password")?.isEmpty == false, !wasLocked { bad.append("it opens without the password") }
                if let mb = setting(.pdfShrink, "mb").flatMap(Double.init), last == .pdfShrink, Double(d.count) > mb * 1_000_000 { bad.append("\(d.count) bytes, over \(mb) MB") }
            } else if ChainPayload.isAudio(ext) {
                let u = FileManager.default.temporaryDirectory.appendingPathComponent("flow-\(UUID().uuidString).\(ext)"); try d.write(to: u)
                defer { try? FileManager.default.removeItem(at: u) }
                let m = try await media(u)
                if m.seconds < 0.5 { bad.append("the sound is \(m.seconds) s long") }
                let length = min(4, setting(.videoTrim, "secs").flatMap(Double.init) ?? 4)
                if last == .videoAudio, abs(m.seconds - length) > 0.4 { bad.append("\(length) s of video gave \(m.seconds) s of sound") }
            } else {
                let t = String(data: d, encoding: .utf8) ?? ""
                switch ext {
                case "vcf": for w in ["BEGIN:VCARD", "Patel", "555"] where !t.contains(w) { bad.append("the contact has no \(w)") }
                case "ics": for w in ["BEGIN:VEVENT", "DTSTART"] where !t.contains(w) { bad.append("the event has no \(w)") }
                case "csv": if t.split(separator: "\n").count < 2 { bad.append("a sheet with no rows") }
                case "gif":
                    let src = CGImageSourceCreateWithData(d as CFData, nil)
                    if (src.map(CGImageSourceGetCount) ?? 0) < 4 { bad.append("a GIF that doesn't move") }
                default: bad.append("NO CHECK for a .\(ext) result: add one here")
                }
            }
        case .video(let raw):
            // Posting hands the video to Post it's card, which makes the file that's really posted: that file is judged.
            var u = raw
            if last == .postTo {
                guard let app = SocialPost.platforms.first(where: { $0.id == setting(.postTo, "platform") }), let ready = await SocialPost.prepare(raw, for: app).first else { return ["nothing ready to post"] }
                u = ready
            }
            let m = try await media(u)
            if m.pictures != 1 { bad.append("no picture in the video") }
            let speed = blocks.contains(.videoSpeed), trim = setting(.videoTrim, "secs").flatMap(Double.init)
            let want = min(4, trim ?? 4)
            if !speed, last != .videoCelebrate, last != .postTo, abs(m.seconds - want) > 0.4 { bad.append("\(m.seconds) s long, not \(want)") }
            if speed, abs(m.seconds - 4) < 0.5 { bad.append("the speed didn't change") }
            if blocks.contains(.videoMute) != (m.sounds == 0), !speed { bad.append(m.sounds == 0 ? "lost its sound" : "still has sound") }
            let tall = blocks.contains(.videoVertical) || blocks.contains(.postTo) || blocks.contains(.videoRotate)
            if tall != (m.size.height > m.size.width) { bad.append("wrong shape: \(m.size)") }
            if let mb = setting(.videoShrink, "mb").flatMap(Double.init) {
                let n = (try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
                if n == 0 || Double(n) > mb * 1_000_000 { bad.append("\(n) bytes, over \(mb) MB") }
            }
        }
        return bad
    }

    private static func pictureFaults(_ img: UIImage, bytes: Int?, blocks: [Block], setting: (Block, String) -> String?) -> [String] {
        var bad: [String] = []
        let up = img.normalizedUp(), px = CGSize(width: up.size.width * up.scale, height: up.size.height * up.scale)
        let square: Set<Block> = [.makeQr, .contactQr, .wifiQr], shaped: Set<Block> = [.cutout, .sticker, .passportPhoto, .resizePhoto, .videoStill]
        if let want = setting(.resizePhoto, "size").flatMap(ChainImage.pixels) { if px != want { bad.append("\(px), not \(want)") } }
        else if let last = blocks.last, square.contains(last) {
            if abs(px.width - px.height) > max(px.width, px.height) * 0.35 { bad.append("a code that isn't square: \(px)") }
            if ChainExtras.readCode(img) == nil { bad.append("the code doesn't scan") }
        } else if blocks.last == .videoStill { if px.width <= px.height { bad.append("the still is turned: \(px)") } }
        else if !blocks.contains(where: shaped.contains), setting(.watermark, "flatten") != "yes" {
            // Every picture given here is upright. The one that came out must be too, whatever the file's flag said.
            if px.height <= px.width { bad.append("it came out on its side: \(px)") }
        }
        if let mb = setting(.shrinkImage, "mb").flatMap(Double.init), let bytes, Double(bytes) > mb * 1_000_000 { bad.append("\(bytes) bytes, over \(mb) MB") }
        return bad
    }

    // MARK: Running, with a limit so a hang is a failure and not a stuck build

    private final class Box: @unchecked Sendable { var value: Result<ChainPayload, ChainRunner.Failure>? }
    private func run(_ chain: Chain, _ given: ChainPayload, limit: TimeInterval = 90) async -> Result<ChainPayload, ChainRunner.Failure>? {
        let done = expectation(description: chain.id), box = Box()
        let t = Task.detached { box.value = await ChainRunner.run(chain, input: given, dryRun: true); done.fulfill() }
        await fulfillment(of: [done], timeout: limit)
        if box.value == nil { t.cancel() }
        return box.value
    }

    private func check(_ chain: Chain) async throws {
        // Listening needs a permission, and only a person can answer iPhone's question: on a build Mac it would wait there for ever.
        if chain.steps.contains(where: { [.speechText, .videoCaptions].contains($0.block) }), SFSpeechRecognizer.authorizationStatus() == .notDetermined {
            print("MATRIX|\(chain.id)|UNPROVEN|0.0s|needs someone to allow speech recognition"); return
        }
        let given = try await Self.input(chain), began = Date()
        let r = await run(chain, given)
        let took = String(format: "%.1fs", Date().timeIntervalSince(began))
        let excuse = chain.steps.compactMap { Self.needsAPhone[$0.block] }.first
        switch r {
        case .success(let made)?:
            let bad = try await Self.faults(chain, given: given, made: made)
            print("MATRIX|\(chain.id)|\(bad.isEmpty ? "PASS" : "FAIL")|\(took)|\(bad.joined(separator: "; "))")
            XCTAssertTrue(bad.isEmpty, "\(chain.id): \(bad.joined(separator: "; "))")
            if case .video(let u) = made { try? FileManager.default.removeItem(at: u) }
        case .failure(let why)?:
            print("MATRIX|\(chain.id)|\(excuse == nil ? "FAIL" : "UNPROVEN")|\(took)|\(excuse.map { "needs \($0): " } ?? "")\(why)")
            if excuse == nil { XCTFail("\(chain.id) on a good file: \(why)") }
        case nil: print("MATRIX|\(chain.id)|HANG|\(took)|"); XCTFail("\(chain.id) never finished")
        }
        if case .video(let u) = given { try? FileManager.default.removeItem(at: u) }
    }

    // MARK: Tests

    func testEveryReadyMadeFlowOnARealisticFile() async throws {
        continueAfterFailure = true
        for c in ChainTemplates.all { try await check(c) }
    }

    /// Every step on its own, and each pair people put together, so a tool built by hand is covered and not only the ready-made ones.
    func testEveryStepAndTheCommonPairs() async throws {
        continueAfterFailure = true
        let settings: [Block: [String: String]] = [
            .pdfLock: ["password": "open-me"], .watermark: ["text": "Sample"], .resizePhoto: ["size": "600x600"], .meme: ["top": "HELLO", "bottom": "THERE"],
            .videoTrim: ["side": "last", "secs": "2"], .videoSpeed: ["speed": "slow"], .videoRotate: ["turn": "right"], .shrinkImage: ["mb": "0.3"], .videoShrink: ["mb": "1"],
            .pdfPages: ["pages": "1"], .postTo: ["platform": "reels"], .addToList: ["list": "Matrix test"],
        ]
        func step(_ b: Block) -> ChainStep { ChainStep(block: b, settings: settings[b] ?? [:]) }
        let covered = Set(ChainTemplates.all.flatMap(\.steps).map(\.block))
        for b in Block.allCases where !covered.contains(b) && b != .addToList { try await check(Chain(id: "step-\(b.rawValue)", name: b.title, steps: [step(b)])) }
        let pairs: [[Block]] = [
            [.enhance, .shrinkImage], [.hideSensitive, .shrinkImage], [.watermark, .photoPdf], [.stripLocation, .convertImage], [.resizePhoto, .convertImage],
            [.enhance, .watermark], [.photoPdf, .pdfLock], [.photoPdf, .pdfText], [.readText, .cleanText], [.readText, .textPdf], [.readText, .summarize], [.readText, .makeQr],
            [.cleanText, .textPdf], [.cleanText, .summarize], [.cleanLinks, .makeQr], [.summarize, .readAloud], [.textPdf, .pdfLock], [.pdfPages, .pdfShrink], [.pdfText, .cleanText],
            [.videoTrim, .videoGif], [.videoTrim, .videoMute], [.videoMute, .videoShrink], [.videoVertical, .videoShrink], [.videoRotate, .videoShrink], [.videoStill, .shrinkImage],
            [.videoSpeed, .videoShrink], [.videoAudio, .voiceChange], [.videoTrim, .videoAudio],
        ]
        for p in pairs { try await check(Chain(id: p.map(\.rawValue).joined(separator: "+"), name: "pair", steps: p.map(step))) }
    }

    /// A damaged or empty file: a reason in words, never a made-up result, a crash or a wait without end.
    func testEveryFlowSaysSoOnADamagedOrEmptyFile() async throws {
        continueAfterFailure = true
        let junk = Data((0..<4000).map { UInt8(truncatingIfNeeded: $0 &* 31) })
        for c in ChainTemplates.all {
            var bad: [(String, ChainPayload)] = []
            switch try XCTUnwrap(c.steps.first).block.takes {
            case .image, .photoFile: bad = [("damaged", .file(junk, ext: "jpg")), ("empty", .file(Data(), ext: "jpg"))]
            case .video:
                let u = FileManager.default.temporaryDirectory.appendingPathComponent("broken-\(UUID().uuidString).mov"); try junk.write(to: u); bad = [("damaged", .video(u))]
            case .audio: bad = [("damaged", .file(junk, ext: "m4a")), ("empty", .file(Data(), ext: "m4a"))]
            case .pdf: bad = [("damaged", .file(junk, ext: "pdf")), ("empty", .file(Data(), ext: "pdf"))]
            case .text: bad = [("empty", .text("  \n "))]
            case .file: break
            }
            for (what, p) in bad {
                switch await run(c, p, limit: 40) {
                case .success(let made)?: print("MATRIX|\(c.id)|\(what)|PRETENDED"); XCTFail("\(c.id) made \(made.kind.label) out of a \(what) file")
                case .failure?: print("MATRIX|\(c.id)|\(what)|OK")
                case nil: print("MATRIX|\(c.id)|\(what)|HANG"); XCTFail("\(c.id) never finished on a \(what) file")
                }
            }
        }
    }

    /// Several runs in a row: every one must still work, and memory must settle instead of climbing.
    func testRunningFlowsAgainAndAgainStaysStable() async throws {
        continueAfterFailure = true
        let picked = ["photo-under-2mb", "share-shield", "photo-to-pdf", "receipt-to-row", "tidy-text", "text-to-qr", "pdf-join", "photo-sketch", "video-quiet", "video-gif", "voice-robot"]
        for id in picked {
            let c = try XCTUnwrap(ChainTemplates.all.first { $0.id == id }), given = try await Self.input(c)
            var feet: [Double] = []
            for n in 1...6 {
                guard case .success? = await run(c, given) else { XCTFail("\(id) failed on run \(n)"); break }
                feet.append(Self.memoryMB())
            }
            if let first = feet.dropFirst(2).first, let end = feet.last {
                print("MATRIX|\(id)|repeat|\(feet.map { String(Int($0)) }.joined(separator: ","))MB")
                XCTAssertLessThan(end - first, 60, "\(id) keeps \(Int(end - first)) MB more after each few runs")
            }
        }
    }

    static func memoryMB() -> Double {
        var info = task_vm_info_data_t(), count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let ok = withUnsafeMutablePointer(to: &info) { $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count) } }
        return ok == KERN_SUCCESS ? Double(info.phys_footprint) / 1_048_576 : 0
    }
}

import XCTest
import AVFoundation
@testable import HandyTools

/// A film of two seconds red (with a tone), two green (kept) and two blue (with a tone), and one key picture at its very start: cut by copying,
/// the red stays in the file. Every finished file is read twice: as it plays, and with its edit list taken away, so everything in it shows.
final class HiddenPartTests: XCTestCase {
    private struct Seen { var red = 0, green = 0, blue = 0, loud = 0.0, seconds = 0.0; var clean: Bool { red <= 1 && blue <= 1 && green > 0 } }
    private func film(_ n: String, _ e: String) throws -> URL {
        let b = Bundle(for: HiddenPartTests.self)
        return try XCTUnwrap(b.url(forResource: n, withExtension: e) ?? b.url(forResource: n, withExtension: e, subdirectory: "Samples"), "\(n).\(e) is missing")
    }
    /// The same file without its edit list.
    private func bare(_ u: URL) throws -> URL {
        var d = try Data(contentsOf: u); let to = FileManager.default.temporaryDirectory.appendingPathComponent("bare-\(UUID().uuidString).\(u.pathExtension)")
        // Only inside `moov`: "edts" becomes "free".
        let moov = try XCTUnwrap(d.range(of: Data("moov".utf8), options: .backwards)); var at = moov.lowerBound
        while let r = d.range(of: Data("edts".utf8), in: at..<d.count) { d.replaceSubrange(r, with: Data("free".utf8)); at = r.upperBound }
        try d.write(to: to); return to
    }
    private func look(_ u: URL) async throws -> Seen {
        let a = AVURLAsset(url: u); var s = Seen(); s.seconds = try await a.load(.duration).seconds
        if let v = try await a.loadTracks(withMediaType: .video).first {
            let r = try AVAssetReader(asset: a), o = AVAssetReaderTrackOutput(track: v, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]); r.add(o); r.startReading()
            while let b = o.copyNextSampleBuffer() {
                guard let p = CMSampleBufferGetImageBuffer(b) else { continue }
                CVPixelBufferLockBaseAddress(p, .readOnly); defer { CVPixelBufferUnlockBaseAddress(p, .readOnly) }
                let q = CVPixelBufferGetBaseAddress(p)!.assumingMemoryBound(to: UInt8.self) + CVPixelBufferGetHeight(p) / 2 * CVPixelBufferGetBytesPerRow(p) + CVPixelBufferGetWidth(p) / 2 * 4
                let (b, g, r) = (Int(q[0]), Int(q[1]), Int(q[2])); if r > g + 60 { s.red += 1 } else if b > g + 60 { s.blue += 1 } else { s.green += 1 }
            }
            XCTAssertEqual(r.status, .completed, "\(u.lastPathComponent) can't be read to its end")
        }
        if let t = try await a.loadTracks(withMediaType: .audio).first {
            let r = try AVAssetReader(asset: a), o = AVAssetReaderTrackOutput(track: t, outputSettings: [AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false, AVNumberOfChannelsKey: 1, AVSampleRateKey: 44_100]); r.add(o); r.startReading(); var n = 0
            while let b = o.copyNextSampleBuffer(), let k = CMSampleBufferGetDataBuffer(b) { var x = [Int16](repeating: 0, count: CMBlockBufferGetDataLength(k) / 2); CMBlockBufferCopyDataBytes(k, atOffset: 0, dataLength: x.count * 2, destination: &x); n += x.filter { abs(Int($0)) > 6_000 }.count }
            s.loud = Double(n) / 44_100      // the tone is over this for about 0.75 of its length
        }
        return s
    }
    private func check(_ u: URL?, _ what: String, hidden: Bool = true, longer: ClosedRange<Double>? = nil, soft: Bool = false, line: UInt = #line) async throws {      // soft: this film has one tone all through
        guard let u else { return XCTFail("\(what): nothing made", line: line) }
        let shown = try await look(u), all = try await look(try bare(u))
        print("AUDIT| CUT \(what): shown red \(shown.red) green \(shown.green) blue \(shown.blue) tone \(String(format: "%.2f", shown.loud)) s of \(String(format: "%.2f", shown.seconds)) s; everything in the file red \(all.red) green \(all.green) blue \(all.blue) tone \(String(format: "%.2f", all.loud)) s")
        XCTAssertTrue(shown.clean && (soft || shown.loud < 0.1), "\(what): the cut-off part shows", line: line)
        if hidden { XCTAssertTrue(all.clean && (soft || all.loud < 0.15), "\(what): the cut-off part is still in the file (red \(all.red), blue \(all.blue), tone \(all.loud) s)", line: line) }
        if let longer { XCTAssertTrue(longer.contains(shown.seconds), "\(what): \(shown.seconds) s long", line: line) }
        let own = await HiddenPart.inFile(u); if hidden { XCTAssertFalse(own, "\(what): the app's own look says something is hidden", line: line) }
    }
    /// Cut the way Photos does it: copied, with the red in front only hidden.
    private func copied(_ u: URL, _ kind: AVFileType, from: Double = 2.3, to: Double = 3.7) async throws -> URL {
        let s = try XCTUnwrap(AVAssetExportSession(asset: AVURLAsset(url: u), presetName: AVAssetExportPresetPassthrough)), out = FileManager.default.temporaryDirectory.appendingPathComponent("photos-\(UUID().uuidString).\(kind == .mov ? "mov" : "mp4")")
        s.timeRange = CMTimeRange(start: CMTime(seconds: from, preferredTimescale: 600), end: CMTime(seconds: to, preferredTimescale: 600)); s.outputURL = out; s.outputFileType = kind; await s.export()
        XCTAssertEqual(s.status, .completed); return out
    }

    func testTheSlowMomentOfAWholeFilm() async throws { let f = try film("smp-redfilm", "mp4"), out = await VideoJoin.ramp(f, moment: 2.5...3, rate: 0.5); let long = await VideoEngine.duration(try XCTUnwrap(out)); XCTAssertEqual(long, 6.5, accuracy: 0.2) }
    func testEveryCutLeavesNothingBehind() async throws {
        for (n, e) in [("smp-redfilm", "mp4"), ("smp-redfilm-hevc", "mov")] {
            let f = try film(n, e), whole = try await look(f); XCTAssertTrue(whole.red > 50 && whole.blue > 50 && whole.loud > 2, "the film itself is wrong: \(whole)")
            let plain = await HiddenPart.inFile(f); XCTAssertFalse(plain, "\(n): nothing is hidden in the film itself")
            try await check(await VideoEngine.trim(f, start: 2.3, end: 3.7), "\(n), Trim", longer: 1.3...1.6)
            let step = ChainStep(block: .videoTrim, settings: ["start": "2.3", "end": "3.7"])
            if case .success(.video(let u)) = await ChainRunner.apply(step, to: .video(f)) { try await check(u, "\(n), the cutting step", longer: 1.3...1.6) } else { XCTFail("the cutting step") }
            let parts = await SendOn.make(f, plan: SendOn.Plan(pieces: [2.3...3.7], targetBytes: nil, lines: []), duration: 6, progress: { _ in })
            try await check(parts.first, "\(n), sent in parts")
        }
    }
    func testAClipThatWasCutAlreadyNeverShowsTheRest() async throws {
        // The third was cut by another program (Android's test clip): four green seconds shown, two red ones hidden.
        for (n, e, kind) in [("smp-redfilm", "mp4", AVFileType.mp4), ("smp-redfilm-hevc", "mov", .mov), ("smp-redtrim", "mp4", .mp4)] {
            let own = n == "smp-redtrim", cut = own ? try film(n, e) : try await copied(try film(n, e), kind), raw = try await look(try bare(cut)); print("AUDIT| CUT \(n) copied the way Photos does it: in the file red \(raw.red) blue \(raw.blue)")
            XCTAssertGreaterThan(raw.red, 10, "this clip hides nothing, so the test proves nothing"); let seen = await HiddenPart.inFile(cut); XCTAssertTrue(seen, "the app doesn't see it")
            if own {
                let long = 3.8...4.2
                for r in [10, 2, 0.5, 0.1] { try await check(await Respeed.make(cut, rate: r), "\(n), \(r)x", longer: 4 / r * 0.9...4 / r * 1.1 + 0.1, soft: true) }
                try await check(await VideoEngine.mute(cut), "\(n), sound off", longer: long, soft: true); try await check(await VideoEngine.toMP4(cut), "\(n), To MP4", longer: long, soft: true); try await check(await VideoEngine.trim(cut, start: 0, end: 4), "\(n), all of it cut out", longer: long, soft: true)
                try await check(await VideoJoin.join([cut, cut]), "\(n), joined twice", longer: 7.6...8.4, soft: true); if let s = await SizeTarget.video(url: cut, targetBytes: 5_000_000) { try await check(s, "\(n), under 5 MB", longer: long, soft: true) }
                continue
            }
            for r in [2.0, 0.5, 8, 1.5] { try await check(await Respeed.make(cut, rate: r), "\(n) cut, \(r)x", longer: 1.4 / r * 0.8...1.4 / r * 1.2 + 0.1) }
            try await check(await VideoEngine.mute(cut), "\(n) cut, sound off", longer: 1.3...1.6)
            try await check(await VideoEngine.toMP4(cut), "\(n) cut, To MP4", longer: 1.3...1.6)
            try await check(await VideoEngine.convertContainer(cut, type: .mov, ext: "mov"), "\(n) cut, to MOV", longer: 1.3...1.6)
            try await check(await VideoJoin.join([cut, cut]), "\(n) cut, joined twice", longer: 2.6...3.2)
            try await check(await VideoEngine.trim(cut, start: 0.2, end: 1.0), "\(n) cut, cut again", longer: 0.7...1.0)
            if case .success(.video(let u)) = await ChainRunner.apply(ChainStep(block: .videoRotate), to: .video(cut)) { try await check(u, "\(n) cut, turned", longer: 1.3...1.6) } else { XCTFail("\(n): not turned") }
            if case .success(let p) = await ChainRunner.apply(ChainStep(block: .stripLocation), to: .video(cut)) { if case .video(let u) = p { try await check(u, "\(n) cut, safe to share", longer: 1.3...1.6) } }
            let alone = await VideoEngine.extractAudio(cut), sound = try XCTUnwrap(alone), heard = try await look(try bare(sound)); XCTAssertLessThan(heard.loud, 0.15, "\(n): the sound alone holds \(heard.loud) s of the cut-off tone")
            try await check(await VideoEngine.layAudio(sound, under: cut), "\(n) cut, other sound", longer: 1.3...1.6)
            try await check(await VideoEngine.replaceAudio(video: cut, with: sound), "\(n) cut, voice changed", longer: 1.3...1.6)
            let sent = await SendOn.make(cut, plan: SendOn.Plan(pieces: [0...1.4], targetBytes: nil, lines: []), duration: 1.4, progress: { _ in }); try await check(sent.first, "\(n) cut, sent on whole", longer: 1.3...1.6)
            try await check(await VideoJoin.ramp(cut, moment: 0.4...0.9, rate: 0.5), "\(n) cut, slow moment")
            if let small = await SizeTarget.video(url: cut, targetBytes: 5_000_000) { try await check(small, "\(n) cut, under 5 MB") }
        }
    }

    // MARK: what iPhones film

    /// The red, green and blue film as an iPhone would make it: HDR, or 240 pictures a second.
    private func filmed(fps: Int, hlg: Bool, size: CGSize = CGSize(width: 640, height: 360)) async throws -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("filmed-\(UUID().uuidString).mov"), w = try AVAssetWriter(outputURL: u, fileType: .mov)
        var set: [String: Any] = [AVVideoCodecKey: AVVideoCodecType.hevc, AVVideoWidthKey: Int(size.width), AVVideoHeightKey: Int(size.height)], squeeze: [String: Any] = [AVVideoMaxKeyFrameIntervalKey: 10_000, AVVideoMaxKeyFrameIntervalDurationKey: 100]
        if hlg { squeeze[AVVideoProfileLevelKey] = "HEVC_Main10_AutoLevel"; set[AVVideoColorPropertiesKey] = [AVVideoColorPrimariesKey: AVVideoColorPrimaries_ITU_R_2020, AVVideoTransferFunctionKey: AVVideoTransferFunction_ITU_R_2100_HLG, AVVideoYCbCrMatrixKey: AVVideoYCbCrMatrix_ITU_R_2020] }
        set[AVVideoCompressionPropertiesKey] = squeeze
        let v = AVAssetWriterInput(mediaType: .video, outputSettings: set); v.expectsMediaDataInRealTime = false; v.mediaTimeScale = 24_000
        let kind = hlg ? kCVPixelFormatType_420YpCbCr10BiPlanarVideoRange : kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
        let feed = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: v, sourcePixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: kind, kCVPixelBufferWidthKey as String: Int(size.width), kCVPixelBufferHeightKey as String: Int(size.height)])
        w.add(v); XCTAssertTrue(w.startWriting(), "\(String(describing: w.error))"); w.startSession(atSourceTime: .zero)
        for i in 0..<fps * 6 {
            while !v.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 1_000_000) }
            var pb: CVPixelBuffer?; CVPixelBufferPoolCreatePixelBuffer(nil, try XCTUnwrap(feed.pixelBufferPool), &pb); let b = try XCTUnwrap(pb); CVPixelBufferLockBaseAddress(b, [])
            let c = [(65, 100, 212), (112, 72, 58), (41, 212, 114)][min(2, i / (fps * 2))]
            for p in 0..<2 {
                let base = CVPixelBufferGetBaseAddressOfPlane(b, p)!, n = CVPixelBufferGetBytesPerRowOfPlane(b, p) * CVPixelBufferGetHeightOfPlane(b, p)
                if hlg { let q = base.assumingMemoryBound(to: UInt16.self); for k in 0..<n / 2 { q[k] = UInt16((p == 0 ? c.0 : k % 2 == 0 ? c.1 : c.2) * 4) << 6 } }
                else { let q = base.assumingMemoryBound(to: UInt8.self); for k in 0..<n { q[k] = UInt8(p == 0 ? c.0 : k % 2 == 0 ? c.1 : c.2) } }
            }
            CVPixelBufferUnlockBaseAddress(b, []); XCTAssertTrue(feed.append(b, withPresentationTime: CMTime(value: CMTimeValue(i), timescale: CMTimeScale(fps))))
        }
        v.markAsFinished(); w.endSession(atSourceTime: CMTime(value: 6, timescale: 1)); await w.finishWriting(); XCTAssertEqual(w.status, .completed); return u
    }
    private func facts(_ u: URL) async throws -> (hdr: Bool, fps: Double, turn: CGAffineTransform) {
        let v = try await AVURLAsset(url: u).loadTracks(withMediaType: .video)[0], d = try await v.load(.formatDescriptions)[0]; return (Respeed.transfer(of: d) != nil, Double(try await v.load(.nominalFrameRate)), try await v.load(.preferredTransform))
    }
    func testHDRAndSlowMotionCutsLeaveNothingBehindAndStayWhatTheyAre() async throws {
        for (what, fps, hlg) in [("HDR", 30, true), ("slow motion", 240, false), ("HDR at 60", 60, true)] {
            let f = try await filmed(fps: fps, hlg: hlg), was = try await facts(f), whole = try await look(f); XCTAssertEqual(was.hdr, hlg); XCTAssertTrue(whole.red > fps && whole.blue > fps, "the film itself is wrong: \(whole)")
            let cut = await VideoEngine.trim(f, start: 2.3, end: 3.7); try await check(cut, "\(what), Trim", longer: 1.38...1.42)
            let now = try await facts(try XCTUnwrap(cut)), n = try await look(try XCTUnwrap(cut)).green; print("AUDIT| CUT \(what): HDR \(was.hdr) to \(now.hdr), \(was.fps) to \(now.fps) pictures a second, \(n) of \(Int(1.4 * Double(fps)))")
            XCTAssertEqual(now.hdr, hlg, "\(what): HDR lost"); XCTAssertEqual(now.fps, Double(fps), accuracy: Double(fps) * 0.03); XCTAssertEqual(Double(n), 1.4 * Double(fps), accuracy: 2)
            // Cut before, the way Photos does it.
            let old = try await copied(f, .mov), raw = try await look(try bare(old)), seen = await HiddenPart.inFile(old); print("AUDIT| CUT \(what) copied: in the file red \(raw.red) blue \(raw.blue)"); XCTAssertTrue(raw.red > 5 && seen, "\(what): hides nothing, or the app doesn't see it")
            for r in [2.0, 0.5] { try await check(await Respeed.make(old, rate: r), "\(what) cut, \(r)x", longer: 1.4 / r * 0.9...1.4 / r * 1.1 + 0.05) }
            let quiet = await VideoEngine.mute(old); try await check(quiet, "\(what) cut, sound off", longer: 1.35...1.45); let q = try await facts(try XCTUnwrap(quiet)); XCTAssertEqual(q.hdr, hlg); XCTAssertEqual(q.fps, Double(fps), accuracy: Double(fps) * 0.03)
            try await check(await VideoEngine.toMP4(old), "\(what) cut, To MP4", longer: 1.35...1.45); try await check(await VideoEngine.convertContainer(old, type: .mov, ext: "mov"), "\(what) cut, to MOV", longer: 1.35...1.45)
            try await check(await VideoJoin.join([old, old]), "\(what) cut, joined twice", longer: 2.7...2.9)
            if case .success(.video(let u)) = await ChainRunner.apply(ChainStep(block: .videoRotate), to: .video(old)) { try await check(u, "\(what) cut, turned", longer: 1.35...1.5) } else { XCTFail("\(what): not turned") }
        }
    }

    // MARK: as good as the original

    /// Brightness of every picture.
    private func greys(_ u: URL, from: Double = 0, most: Int = .max) async throws -> [[UInt8]] {
        let a = AVURLAsset(url: u), v = try await a.loadTracks(withMediaType: .video)[0], r = try AVAssetReader(asset: a), o = AVAssetReaderTrackOutput(track: v, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange]); r.add(o)
        r.timeRange = CMTimeRange(start: CMTime(seconds: from, preferredTimescale: 600), duration: .positiveInfinity); r.startReading(); var out: [[UInt8]] = []
        while out.count < most, let b = o.copyNextSampleBuffer() {
            guard let p = CMSampleBufferGetImageBuffer(b), CMSampleBufferGetPresentationTimeStamp(b).seconds >= from - 0.001 else { continue }
            CVPixelBufferLockBaseAddress(p, .readOnly); defer { CVPixelBufferUnlockBaseAddress(p, .readOnly) }
            let w = CVPixelBufferGetWidth(p), h = CVPixelBufferGetHeight(p), row = CVPixelBufferGetBytesPerRowOfPlane(p, 0), q = CVPixelBufferGetBaseAddressOfPlane(p, 0)!.assumingMemoryBound(to: UInt8.self)
            var one = [UInt8](); one.reserveCapacity(w * h); for y in 0..<h { one.append(contentsOf: UnsafeBufferPointer(start: q + y * row, count: w)) }; out.append(one)
        }
        r.cancelReading(); return out
    }
    private func edges(_ p: [UInt8], _ w: Int) -> Double { var s = 0.0; for i in stride(from: w, to: p.count - w - 1, by: 3) { s += abs(Double(p[i]) * 4 - Double(p[i - 1]) - Double(p[i + 1]) - Double(p[i - w]) - Double(p[i + w])) }; return s / Double(p.count / 3) }
    func testACutIsAsSharpAndKeepsDatePlaceAndSound() async throws {
        let f = try film("smp-detail", "mp4"), out = await VideoEngine.trim(f, start: 1.2, end: 4.2), cut = try XCTUnwrap(out)
        let was = try await greys(f, from: 1.2, most: 90), now = try await greys(cut); XCTAssertEqual(Double(now.count), 90, accuracy: 1)
        var worst = 99.0, sum = 0.0, sharp: [Double] = []
        for (a, b) in zip(was, now) { var e = 0.0; for i in stride(from: 0, to: a.count, by: 2) { let d = Double(a[i]) - Double(b[i]); e += d * d }; let db = 10 * log10(255 * 255 / max(0.01, e / Double(a.count / 2))); worst = min(worst, db); sum += db; sharp.append(edges(b, 1280) / edges(a, 1280)) }
        let mean = sum / Double(min(was.count, now.count)), crisp = sharp.reduce(0, +) / Double(sharp.count), old = SizeTarget.fileSize(f) ?? 0, new = SizeTarget.fileSize(cut) ?? 0
        print("AUDIT| CUT beside the original: likeness \(String(format: "%.1f", mean)) dB, worst picture \(String(format: "%.1f", worst)) dB, sharpness \(Int(crisp * 100))%, least \(Int((sharp.min() ?? 0) * 100))% (picture \(sharp.firstIndex(of: sharp.min() ?? 0) ?? -1)), first ones \(sharp.prefix(6).map { Int($0 * 100) }), \(new / 1000) KB for 3 s (the original 5 s are \(old / 1000) KB)")
        XCTAssertGreaterThan(mean, 38); XCTAssertGreaterThan(worst, 34); XCTAssertGreaterThan(crisp, 0.9)
        // A film the way a phone keeps it: the day and the place written in it.
        func item(_ k: AVMetadataIdentifier, _ v: String) -> AVMetadataItem { let m = AVMutableMetadataItem(); m.identifier = k; m.value = v as NSString; m.dataType = kCMMetadataBaseDataType_UTF8 as String; return m }
        let e = try XCTUnwrap(AVAssetExportSession(asset: AVURLAsset(url: try film("smp-redfilm", "mp4")), presetName: AVAssetExportPresetPassthrough)), p = FileManager.default.temporaryDirectory.appendingPathComponent("place-\(UUID().uuidString).mov")
        e.metadata = [item(.quickTimeMetadataLocationISO6709, "+48.8584+002.2945+035.000/"), item(.quickTimeMetadataCreationDate, "2026-08-15T12:20:30+0200"), item(.quickTimeMetadataModel, "iPhone 17")]; e.outputURL = p; e.outputFileType = .mov; await e.export(); XCTAssertEqual(e.status, .completed)
        func said(_ u: URL) async throws -> (place: String?, day: String?, all: Int) {
            let m = try await AVURLAsset(url: u).load(.metadata); var place: String?, day: String?
            for i in m { let k = (i.identifier?.rawValue ?? "").lowercased(); if k.contains("location") || k.contains("xyz") || k.contains("loci") { place = try await i.load(.stringValue) ?? "something" }; if k.contains("creationdate") || k.contains("%a9day") { day = try await i.load(.stringValue) } }
            // And in the bytes themselves.
            let d = try Data(contentsOf: u); if d.range(of: Data("+48.8584".utf8)) != nil { place = place ?? "in the bytes" }
            return (place, day, m.count)
        }
        let a = try await said(p); XCTAssertNotNil(a.place, "this film has no place in it, so the test proves nothing"); XCTAssertEqual(a.day?.prefix(10), "2026-08-15")
        let pc = await VideoEngine.trim(p, start: 2.3, end: 3.7), pm = await VideoEngine.mute(p), pk = await VideoEngine.trim(p, start: 0, end: 1.5), strict = await VideoEngine.trim(p, start: 2.3, end: 3.7, strict: true)
        for (name, u) in [("Trim", pc), ("Trim from the start", pk), ("sound off", pm)] { let b = try await said(try XCTUnwrap(u)); print("AUDIT| CUT \(name): place \(a.place ?? "none") to \(b.place ?? "none"), day \(a.day ?? "none") to \(b.day ?? "none")"); XCTAssertNil(b.place, "\(name): the place goes along"); XCTAssertEqual(b.day?.prefix(10), "2026-08-15", "\(name): the day is gone") }
        let q = try await said(try XCTUnwrap(strict)); XCTAssertNil(q.place); XCTAssertNil(q.day)
        let s = try await look(cut); XCTAssertGreaterThan(s.loud, 1.0, "the sound is gone")
    }

    /// The phone can't make the pictures again: there's still a result, and it's said that the cut part may be in it. Never silently.
    func testACutThatCanOnlyBeCopiedSaysSo() async throws {
        HiddenPart.cannot = true; defer { HiddenPart.cannot = false }
        let f = try film("smp-redfilm", "mp4"), out = await VideoEngine.trim(f, start: 2.3, end: 3.7), u = try XCTUnwrap(out); XCTAssertTrue(HiddenPart.mayStay(u))
        let post = await VideoEngine.trim(f, start: 2.3, end: 3.7, strict: true); XCTAssertNil(post, "a piece for a post may not be made that way")
        var c = Chain(id: "t", name: "t", steps: [ChainStep(block: .videoTrim, settings: ["start": "2.3", "end": "3.7"])]); let r = await ChainRunner.runReport(c, input: .video(f)); XCTAssertTrue(r.completed); XCTAssertEqual(r.caution, L(HiddenPart.words))
        c.steps = [ChainStep(block: .videoMute)]; let m = await ChainRunner.runReport(c, input: .video(try await copied(f, .mp4))); XCTAssertTrue(m.completed); XCTAssertEqual(m.caution, L(HiddenPart.words))
    }

    /// Ten minutes of a full-size film, cut away from a key picture: how long, and does the bar move all the way.
    func testCuttingATenMinuteFilm() async throws {
        let f = try film("smp-detail", "mp4"), one = AVURLAsset(url: f), c = AVMutableComposition(), all = CMTimeRange(start: .zero, duration: CMTime(value: 5, timescale: 1)); for k in 0..<122 { try await c.insertTimeRange(all, of: one, at: CMTime(value: CMTimeValue(k * 5), timescale: 1)) }
        let s = try XCTUnwrap(AVAssetExportSession(asset: c, presetName: AVAssetExportPresetPassthrough)), long = FileManager.default.temporaryDirectory.appendingPathComponent("long-\(UUID().uuidString).mp4"); s.outputURL = long; s.outputFileType = .mp4; await s.export(); XCTAssertEqual(s.status, .completed)
        final class Bar: @unchecked Sendable { let l = NSLock(); var at: [(Double, Double)] = []; let t = Date(); func set(_ f: Double) { l.lock(); at.append((f, Date().timeIntervalSince(t))); l.unlock() } }
        let bar = Bar(), out = await VideoEngine.trim(long, start: 2.5, end: 602.5, progress: { bar.set($0) }), took = Date().timeIntervalSince(bar.t), u = try XCTUnwrap(out), len = await VideoEngine.duration(u); XCTAssertEqual(len, 600, accuracy: 0.5)
        var still = 0.0, last = 0.0; for (_, t) in bar.at { still = max(still, t - last); last = t }; let down = zip(bar.at, bar.at.dropFirst()).contains { $1.0 < $0.0 - 0.001 }
        print("AUDIT| CUT ten minutes at 1280×720: \(Int(took)) s on the mini, the bar moved \(bar.at.count) times, longest wait \(String(format: "%.1f", still)) s, back \(down)"); XCTAssertFalse(down); XCTAssertLessThan(still, 15); XCTAssertGreaterThan(bar.at.count, 50)
        try? FileManager.default.removeItem(at: long); try? FileManager.default.removeItem(at: u)
    }

    /// The first pictures after a cut on a filmed face: as sharp as the original's from the very first one. The third is kept to be looked at.
    func testTheFirstPicturesAfterACutAreSharp() async throws {
        let f = try film("smp-life", "mp4"), made = await VideoEngine.trim(f, start: 1.2, end: 3.2), out = try XCTUnwrap(made), was = try await greys(f, from: 1.2, most: 60), now = try await greys(out)
        let sharp = zip(was, now).map { edges($1, 1280) / edges($0, 1280) }; print("AUDIT| FIRST a filmed face: sharpness of the first ones \(sharp.prefix(8).map { Int($0 * 100) })%, the least \(Int((sharp.min() ?? 0) * 100))%"); XCTAssertGreaterThan(sharp.min() ?? 0, 0.9)
        ToolOutputQualityTests.shot(try await still(f, 1.2 + 2.0 / 30), "first-original"); ToolOutputQualityTests.shot(try await still(out, 2.0 / 30), "first-cut")
    }
    private func still(_ u: URL, _ t: Double) async throws -> UIImage { let g = AVAssetImageGenerator(asset: AVURLAsset(url: u)); g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = CMTime(value: 1, timescale: 60); return UIImage(cgImage: try await g.image(at: CMTime(seconds: t + 0.005, preferredTimescale: 6000)).image) }

    // MARK: where it was filmed

    /// Films as a phone writes them, with the place and the phone in every spot there is: QuickTime text, metadata keys, a "loci" box, on the film and on each
    /// track. What comes out is looked through byte by byte, not by what a player says. (24 Dec: on Android a .mov still had its place after To MP4.)
    func testThePlaceNeverGoesAlong() async throws {
        let sound = await VideoEngine.extractAudio(try film("smp-placed", "mp4"))
        for (n, e) in [("smp-placed-everywhere", "mov"), ("smp-placed-plain", "mov"), ("smp-placed", "mp4"), ("smp-placed-too", "m4v")] {
            let f = try film(n, e); func holds(_ u: URL) throws -> [String] { let d = try Data(contentsOf: u); return ["+52.5043", "013.4112", "ISO6709", "iPhone 17 Pro", "\u{00a9}xyz", "loci"].filter { w in d.range(of: w == "\u{00a9}xyz" ? Data([0xa9, 0x78, 0x79, 0x7a]) : Data(w.utf8)) != nil } }
            XCTAssertFalse(try holds(f).isEmpty, "\(n) has no place in it")
            var made: [(String, URL?)] = [("To MP4", await VideoEngine.toMP4(f)), ("sound off", await VideoEngine.mute(f)), ("to MOV", await VideoEngine.convertContainer(f, type: .mov, ext: "mov")), ("to M4V", await VideoEngine.convertContainer(f, type: .m4v, ext: "m4v")),
                ("Trim from the start", await VideoEngine.trim(f, start: 0, end: 1)), ("Trim", await VideoEngine.trim(f, start: 0.4, end: 1.1)), ("2x", await Respeed.make(f, rate: 2)), ("half speed", await Respeed.make(f, rate: 0.5)), ("joined", await VideoJoin.join([f, f])), ("sound alone", await VideoEngine.extractAudio(f))]
            if let sound { made.append(("other sound", await VideoEngine.layAudio(sound, under: f))) }
            for (what, step) in [("Turn it", ChainStep(block: .videoRotate)), ("Remove the sound", ChainStep(block: .videoMute)), ("shrink", ChainStep(block: .videoShrink)), ("tall", ChainStep(block: .videoVertical)), ("safe to share", ChainStep(block: .stripLocation))] {
                switch await ChainRunner.apply(step, to: .video(f)) { case .success(.video(let u)): made.append((what, u)); case .success(.file(let d, let x)): let u = FileManager.default.temporaryDirectory.appendingPathComponent("p-\(UUID().uuidString).\(x)"); try d.write(to: u); made.append((what, u)); default: print("AUDIT| PLACE \(n).\(e) \(what): not offered for a video") }
            }
            if let sound { made.append(("voice changed", await VideoEngine.replaceAudio(video: f, with: sound))) }
            made.append(("slow moment", await VideoJoin.ramp(f, moment: 0.4...0.9, rate: 0.5))); made.append(("under 5 MB", await SizeTarget.video(url: f, targetBytes: 5_000_000))); made.append(("under 60 KB", await SizeTarget.videoBestEffort(url: f, targetBytes: 60_000)?.url)); made.append(("made again", await VideoEngine.transcodeH264(AVURLAsset(url: f))))
            made.append(("sent on whole", await SendOn.make(f, plan: SendOn.Plan(pieces: [0...1000], targetBytes: nil, lines: []), duration: 1000, progress: { _ in }).first)); made.append(("sent in parts", await SendOn.make(f, plan: SendOn.Plan(pieces: [0.2...1], targetBytes: nil, lines: []), duration: 6, progress: { _ in }).first))
            made.append(("square", try await VideoReframe.reframe(f, to: XCTUnwrap(VideoFormat.presets.first), fit: true)))
            let before = try Data(contentsOf: f)
            for (what, u) in made { guard let u else { XCTFail("\(n) \(what): nothing made"); continue }; let left = try holds(u); print("AUDIT| PLACE \(n).\(e) \(what): \(left.isEmpty ? "clean" : "STILL \(left)")"); XCTAssertTrue(left.isEmpty, "\(n).\(e) \(what) still has \(left)"); let secs = await VideoEngine.duration(u), open = what == "sound alone" ? true : await Respeed.whole(u); XCTAssertTrue(secs > 0.2 && open, "\(n).\(e) \(what) no longer opens") }
            XCTAssertEqual(before, try Data(contentsOf: f), "the person's own film was changed")
        }
    }
}

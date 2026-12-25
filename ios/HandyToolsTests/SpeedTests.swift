import XCTest
import AVFoundation
import Photos
import ImageIO
import CoreLocation
import CoreMedia
@testable import HandyTools

/// Every speed on real files: 30, 60 and 240 pictures a second, upright and sideways, with and without sound, trimmed and HDR. The length, the size, the
/// sound and the very last picture are looked at in the finished file, opened again. (24 Dec, Manan: "with extreme quality")
final class SpeedTests: XCTestCase {
    static let rates: [Double] = SpeedRows.steps + SpeedRows.steps.map { 1 / $0 }

    /// A clip that starts dark and gets a little lighter, whose last picture is white, with a hum that jumps up halfway.
    private func clip(fps: Int, seconds: Double = 2, size: CGSize = CGSize(width: 320, height: 180), sideways: Bool = false, sound: Bool = true, hevc: Bool = false, hlg: Bool = false) async throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("speed-\(UUID().uuidString).mp4"), w = try AVAssetWriter(outputURL: url, fileType: .mp4)
        var set: [String: Any] = [AVVideoCodecKey: hevc || hlg ? AVVideoCodecType.hevc : .h264, AVVideoWidthKey: Int(size.width), AVVideoHeightKey: Int(size.height)]
        if hlg { set[AVVideoColorPropertiesKey] = [AVVideoColorPrimariesKey: AVVideoColorPrimaries_ITU_R_2020, AVVideoTransferFunctionKey: AVVideoTransferFunction_ITU_R_2100_HLG, AVVideoYCbCrMatrixKey: AVVideoYCbCrMatrix_ITU_R_2020]
            set[AVVideoCompressionPropertiesKey] = [AVVideoProfileLevelKey: "HEVC_Main10_AutoLevel"] }
        let v = AVAssetWriterInput(mediaType: .video, outputSettings: set); v.expectsMediaDataInRealTime = false
        if sideways { v.transform = CGAffineTransform(rotationAngle: .pi / 2).concatenating(CGAffineTransform(translationX: size.height, y: 0)) }
        let kind = hlg ? kCVPixelFormatType_420YpCbCr10BiPlanarVideoRange : kCVPixelFormatType_32BGRA
        let feed = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: v, sourcePixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: kind, kCVPixelBufferWidthKey as String: Int(size.width), kCVPixelBufferHeightKey as String: Int(size.height)])
        w.add(v)
        let a = AVAssetWriterInput(mediaType: .audio, outputSettings: [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 44_100, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 96_000]); a.expectsMediaDataInRealTime = false
        if sound { w.add(a) }
        guard w.startWriting() else { throw XCTSkip("this simulator can't write such a clip: \(String(describing: w.error))") }
        w.startSession(atSourceTime: .zero)
        let n = Int(Double(fps) * seconds)
        if sound {
            var asbd = AudioStreamBasicDescription(mSampleRate: 44_100, mFormatID: kAudioFormatLinearPCM, mFormatFlags: kAudioFormatFlagIsFloat | kAudioFormatFlagIsPacked, mBytesPerPacket: 4, mFramesPerPacket: 1, mBytesPerFrame: 4, mChannelsPerFrame: 1, mBitsPerChannel: 32, mReserved: 0)
            var fmt: CMAudioFormatDescription?; CMAudioFormatDescriptionCreate(allocator: nil, asbd: &asbd, layoutSize: 0, layout: nil, magicCookieSize: 0, magicCookie: nil, extensions: nil, formatDescriptionOut: &fmt)
            let count = Int(44_100 * seconds), pcm = (0..<count).map { i -> Float in (i < count / 2 ? 0.02 : 0.6) * sinf(Float(i) * 2 * .pi * 220 / 44_100) }
            var block: CMBlockBuffer?; CMBlockBufferCreateWithMemoryBlock(allocator: nil, memoryBlock: nil, blockLength: count * 4, blockAllocator: nil, customBlockSource: nil, offsetToData: 0, dataLength: count * 4, flags: kCMBlockBufferAssureMemoryNowFlag, blockBufferOut: &block)
            _ = pcm.withUnsafeBytes { CMBlockBufferReplaceDataBytes(with: $0.baseAddress!, blockBuffer: block!, offsetIntoDestination: 0, dataLength: count * 4) }
            var s: CMSampleBuffer?; CMAudioSampleBufferCreateReadyWithPacketDescriptions(allocator: nil, dataBuffer: block!, formatDescription: fmt!, sampleCount: count, presentationTimeStamp: .zero, packetDescriptions: nil, sampleBufferOut: &s)
            while !a.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 1_000_000) }
            XCTAssertTrue(a.append(try XCTUnwrap(s))); a.markAsFinished()
        }
        for i in 0..<n {
            while !v.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 1_000_000) }
            var pb: CVPixelBuffer?; CVPixelBufferPoolCreatePixelBuffer(nil, try XCTUnwrap(feed.pixelBufferPool), &pb); let b = try XCTUnwrap(pb)
            CVPixelBufferLockBaseAddress(b, [])
            let light = i == n - 1 ? 235 : 20 + i * 60 / n
            if hlg {
                for p in 0..<2 { let base = CVPixelBufferGetBaseAddressOfPlane(b, p)!.assumingMemoryBound(to: UInt16.self), c = CVPixelBufferGetBytesPerRowOfPlane(b, p) / 2 * CVPixelBufferGetHeightOfPlane(b, p); for k in 0..<c { base[k] = UInt16(p == 0 ? light * 4 : 512) << 6 } }
            } else { memset(CVPixelBufferGetBaseAddress(b)!, Int32(light), CVPixelBufferGetDataSize(b)) }
            CVPixelBufferUnlockBaseAddress(b, [])
            guard feed.append(b, withPresentationTime: CMTime(value: CMTimeValue(i), timescale: CMTimeScale(fps))) else { throw XCTSkip("this simulator can't encode such a clip: \(String(describing: w.error))") }
        }
        v.markAsFinished(); w.endSession(atSourceTime: CMTime(value: CMTimeValue(n), timescale: CMTimeScale(fps))); await w.finishWriting()
        guard w.status == .completed else { throw XCTSkip("this simulator can't finish such a clip: \(String(describing: w.error))") }
        return url
    }

    private struct Seen { var seconds = 0.0, size = CGSize.zero, turn = CGAffineTransform.identity, pictures = 0, last = 0.0, soundSeconds = 0.0, jump = 0.0, hdr = false, codec: FourCharCode = 0, end = 0.0 }
    /// The finished file, opened again and decoded from end to end.
    private func look(_ u: URL) async throws -> Seen {
        let a = AVURLAsset(url: u), v = try await a.loadTracks(withMediaType: .video)[0]; var s = Seen()
        s.seconds = try await a.load(.duration).seconds; s.size = try await v.load(.naturalSize); s.turn = try await v.load(.preferredTransform)
        let d = try await v.load(.formatDescriptions)[0]; s.hdr = Respeed.transfer(of: d) != nil; s.codec = CMFormatDescriptionGetMediaSubType(d)
        let r = try AVAssetReader(asset: a), o = AVAssetReaderTrackOutput(track: v, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]); r.add(o); XCTAssertTrue(r.startReading())
        while let b = o.copyNextSampleBuffer() { guard let p = CMSampleBufferGetImageBuffer(b) else { continue }
            s.pictures += 1; s.end = CMSampleBufferGetPresentationTimeStamp(b).seconds
            CVPixelBufferLockBaseAddress(p, .readOnly); let row = CVPixelBufferGetBytesPerRow(p), at = CVPixelBufferGetHeight(p) / 2 * row + CVPixelBufferGetWidth(p) / 2 * 4; s.last = Double(CVPixelBufferGetBaseAddress(p)!.load(fromByteOffset: at + 1, as: UInt8.self)); CVPixelBufferUnlockBaseAddress(p, .readOnly) }
        XCTAssertEqual(r.status, .completed)
        if let i = await AudioStream.info(u) {
            var loud: Double?, n = 0
            _ = await AudioStream.read(u, rate: 8_000, channels: 1) { c, first in for (k, x) in c.enumerated() where loud == nil && abs(x) > 0.25 { loud = Double(first + k) / 8_000 }; n = first + c.count; return true }
            s.soundSeconds = i.duration > 0 ? Double(n) / 8_000 : 0; s.jump = loud ?? -1
        }
        return s
    }

    private func check(_ src: URL, fps: Double, sound: Bool, _ name: String, rates: [Double] = SpeedTests.rates) async throws {
        let was = try await look(src)
        for r in rates {
            let made = await ChainMedia.respeed(src, rate: r), words = "\(name) \(SpeedRows.words(r))"; guard let u = made else { XCTFail("\(words): nothing made"); continue }
            let s = try await look(u), want = was.seconds / r
            print("AUDIT| SPEED \(words): \(String(format: "%.3f", s.seconds)) s of \(String(format: "%.3f", want)), \(s.pictures) of \(was.pictures) pictures, last \(Int(s.last)), sound \(String(format: "%.2f", s.soundSeconds)) jump \(String(format: "%.2f", s.jump))")
            XCTAssertEqual(s.seconds, want, accuracy: 0.05, "\(words): length"); XCTAssertEqual(s.size, was.size, "\(words): size"); XCTAssertEqual(s.turn.b, was.turn.b, accuracy: 0.001, "\(words): which way up")
            XCTAssertGreaterThan(s.last, 180, "\(words): the last picture isn't the last one of the original"); XCTAssertEqual(s.codec, was.codec, "\(words): kind of file")
            if fps * r <= Respeed.shown { XCTAssertEqual(s.pictures, was.pictures, "\(words): a picture was lost or added") } else { XCTAssertGreaterThanOrEqual(Double(s.pictures), min(60, fps) * want * 0.9, "\(words): too few pictures") }
            if sound { XCTAssertEqual(s.soundSeconds, want, accuracy: 0.12, "\(words): sound length"); XCTAssertEqual(s.jump, want / 2, accuracy: max(0.08, 0.06 / r), "\(words): the sound isn't in step") } else { XCTAssertEqual(s.soundSeconds, 0, "\(words): sound from nowhere") }
            try? FileManager.default.removeItem(at: u)
        }
        try? FileManager.default.removeItem(at: src)
    }

    func testThirtyPicturesASecond() async throws { try await check(clip(fps: 30), fps: 30, sound: true, "30 upright") }
    func testSixtySideways() async throws { try await check(clip(fps: 60, sideways: true), fps: 60, sound: true, "60 sideways") }
    func testSlowMotionClip() async throws { try await check(clip(fps: 240, hevc: true), fps: 240, sound: true, "240 HEVC") }
    func testSilentClip() async throws { try await check(clip(fps: 30, sound: false), fps: 30, sound: false, "30 silent", rates: [2, 10, 0.5, 0.1]) }
    func testPortraitSilentSlowMotion() async throws { try await check(clip(fps: 240, size: CGSize(width: 180, height: 320), sound: false), fps: 240, sound: false, "240 portrait silent", rates: [3, 1.0 / 3]) }

    func testHDRStaysHDR() async throws {
        let src = try await clip(fps: 30, hlg: true); let was = try await look(src); XCTAssertTrue(was.hdr)
        for r in [3.0, 1.0 / 3] { let made = await ChainMedia.respeed(src, rate: r); let s = try await look(try XCTUnwrap(made)); XCTAssertTrue(s.hdr, "\(r): HDR was lost"); XCTAssertEqual(s.seconds, was.seconds / r, accuracy: 0.05); XCTAssertEqual(s.size, was.size) }
        let both = await VideoJoin.join([src, src], rate: 2); let j = try await look(try XCTUnwrap(both)); XCTAssertTrue(j.hdr, "joined HDR clips lost it"); XCTAssertEqual(j.seconds, was.seconds, accuracy: 0.1)
    }
    /// A trimmed clip hides pictures before its start: they must not come back.
    func testATrimmedClipKeepsItsStart() async throws {
        let src = try await clip(fps: 30, seconds: 3), cut = await VideoEngine.trim(src, start: 1.2, end: 3); let c = try XCTUnwrap(cut), was = try await look(c)
        for r in [0.5, 2.0] { let made = await ChainMedia.respeed(c, rate: r); let s = try await look(try XCTUnwrap(made)); XCTAssertEqual(s.seconds, was.seconds / r, accuracy: 0.07); XCTAssertEqual(s.jump, was.jump / r, accuracy: 0.12, "sound out of step after a trim"); XCTAssertGreaterThan(s.last, 180) }
    }
    func testJoinedClipsAtASpeed() async throws {
        let a = try await clip(fps: 60), b = try await clip(fps: 30, seconds: 1)
        for r in [3.0, 1.0 / 3, 1] { let made = await VideoJoin.join([a, b], rate: r); let s = try await look(try XCTUnwrap(made)); XCTAssertEqual(s.seconds, 3 / r, accuracy: 0.12, "\(r)"); XCTAssertEqual(s.soundSeconds, 3 / r, accuracy: 0.2, "\(r)"); XCTAssertEqual(s.size, CGSize(width: 320, height: 180)); XCTAssertGreaterThan(s.last, 180, "\(r): last picture") }
        XCTAssertEqual(VideoJoin.pictures(60, 1), 60); XCTAssertEqual(VideoJoin.pictures(240, 1), 60); XCTAssertEqual(VideoJoin.pictures(240, 0.1), 24); XCTAssertEqual(VideoJoin.pictures(30, 0.5), 30); XCTAssertEqual(VideoJoin.pictures(30, 10), 30)
    }
    /// Only the sound: the length is right at every speed, and the pitch is the one it was recorded at.
    func testSoundKeepsItsPitchAtEverySpeed() async throws {
        let src = try await clip(fps: 30, seconds: 4)
        for r in Self.rates {
            guard case .success(let u) = await AudioMix.speed(src, rate: r) else { XCTFail("\(r): nothing"); continue }
            var x: [Float] = []; _ = await AudioStream.read(u, rate: 44_100, channels: 1) { c, first in while x.count < first { x.append(0) }; x += c.dropFirst(max(0, x.count - first)); return true }      // each piece at its own time
            let from = Double(x.firstIndex { abs($0) > 0.25 } ?? -1) / 44_100, to = Double(x.lastIndex { abs($0) > 0.25 } ?? -1) / 44_100; print("AUDIT| SPEED sound \(SpeedRows.words(r)): \(String(format: "%.3f long, loud from %.3f to %.3f, should be %.3f to %.3f", Double(x.count) / 44_100, from, to, 2 / r, 4 / r))")
            XCTAssertEqual(from, 2 / r, accuracy: 0.08, "\(r): out of step"); XCTAssertEqual(to, 4 / r, accuracy: 0.08, "\(r): the end is missing")
            XCTAssertEqual(Double(x.count) / 44_100, 4 / r, accuracy: 0.12, "\(r): length")
            // Crossings of a 220 Hz hum in the loud half.
            let part = x[(x.count * 6 / 10)..<(x.count * 9 / 10)]; var up = 0, last: Float = 0; for v in part { if last < 0, v >= 0 { up += 1 }; last = v }
            let hz = Double(up) / (Double(part.count) / 44_100); print("AUDIT| SPEED sound \(SpeedRows.words(r)): \(Int(hz)) Hz of 220"); XCTAssertEqual(hz, 220, accuracy: 22, "\(r): the pitch moved")
        }
    }

    /// Longer than a moment: the sound is still in step, and there to its end, at every speed.
    func testAMinuteIsInStepAtEverySpeed() async throws {
        let src = try await clip(fps: 30, seconds: 60)
        for r in [2.0, 4, 10, 30, 0.5] {
            guard case .success(let u) = await AudioMix.speed(src, rate: r) else { XCTFail("\(r): nothing"); continue }
            var from = -1.0, to = -1.0; _ = await AudioStream.read(u, rate: 8_000, channels: 1) { c, first in for (k, v) in c.enumerated() where abs(v) > 0.25 { let t = Double(first + k) / 8_000; if from < 0 { from = t }; to = t }; return true }
            print("AUDIT| SPEED minute \(r): loud from \(from) to \(to), should be \(30 / r) to \(60 / r)"); XCTAssertEqual(from, 30 / r, accuracy: 0.12, "\(r): out of step"); XCTAssertEqual(to, 60 / r, accuracy: 0.12, "\(r): the end is missing")
        }
    }

    /// Pictures at the times given (seconds), so the pace can change or stand still.
    private func paced(_ times: [Double], end: Double, reorder: Bool = true) async throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("paced-\(UUID().uuidString).mp4"), w = try AVAssetWriter(outputURL: url, fileType: .mp4)
        let v = AVAssetWriterInput(mediaType: .video, outputSettings: [AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: 640, AVVideoHeightKey: 360, AVVideoCompressionPropertiesKey: [AVVideoAllowFrameReorderingKey: reorder, AVVideoProfileLevelKey: AVVideoProfileLevelH264HighAutoLevel]]); v.expectsMediaDataInRealTime = false
        let feed = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: v, sourcePixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey as String: 640, kCVPixelBufferHeightKey as String: 360]); w.add(v); XCTAssertTrue(w.startWriting()); w.startSession(atSourceTime: .zero)
        for (i, t) in times.enumerated() {
            while !v.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 1_000_000) }
            var pb: CVPixelBuffer?; CVPixelBufferPoolCreatePixelBuffer(nil, try XCTUnwrap(feed.pixelBufferPool), &pb); let b = try XCTUnwrap(pb); CVPixelBufferLockBaseAddress(b, []); memset(CVPixelBufferGetBaseAddress(b)!, Int32(20 + i * 180 / times.count), CVPixelBufferGetDataSize(b)); CVPixelBufferUnlockBaseAddress(b, [])
            XCTAssertTrue(feed.append(b, withPresentationTime: CMTime(seconds: t, preferredTimescale: 90_000)))
        }
        v.markAsFinished(); w.endSession(atSourceTime: CMTime(seconds: end, preferredTimescale: 90_000)); await w.finishWriting(); XCTAssertEqual(w.status, .completed); return url
    }
    /// `film`'s picture with its sound only in `parts` (seconds): starting late, ending early, or with a gap.
    private func sounded(_ film: URL, _ parts: [(Double, Double)], picture: Double = 0) async throws -> URL {
        let a = AVURLAsset(url: film), c = AVMutableComposition(), v = try await a.loadTracks(withMediaType: .video)[0], s = try await a.loadTracks(withMediaType: .audio)[0], d = try await a.load(.duration), at = { (x: Double) in CMTime(seconds: x, preferredTimescale: 44_100) }
        try c.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid)?.insertTimeRange(CMTimeRange(start: .zero, duration: d), of: v, at: at(picture))
        let t = try XCTUnwrap(c.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid)); for p in parts { try t.insertTimeRange(CMTimeRange(start: at(p.0), end: at(p.1)), of: s, at: at(p.0)) }
        return try await passed(c)
    }
    private func passed(_ a: AVAsset, _ preset: String = AVAssetExportPresetPassthrough, _ range: CMTimeRange? = nil) async throws -> URL {
        let out = FileManager.default.temporaryDirectory.appendingPathComponent("odd-\(UUID().uuidString).mp4"), e = try XCTUnwrap(AVAssetExportSession(asset: a, presetName: preset)); e.outputURL = out; e.outputFileType = .mp4; e.shouldOptimizeForNetworkUse = true; if let range { e.timeRange = range }
        await e.export(); XCTAssertEqual(e.status, .completed, "\(String(describing: e.error))"); return out
    }
    /// The other way round: a good video is never called damaged, however odd it is. A gap in the sound is no damage either.
    func testOddButGoodVideosAreNeverRefused() async throws {
        let film = try await clip(fps: 30, seconds: 6, size: CGSize(width: 640, height: 360)), short = try await clip(fps: 30, seconds: 3, size: CGSize(width: 640, height: 360))
        var uneven: [Double] = [], t = 0.0; for i in 0..<150 { uneven.append(t); t += i % 50 < 25 ? 1.0 / 30 : i % 7 == 0 ? 0.21 : 1.0 / 13 }
        let cut = { (a: Double, b: Double) in CMTimeRange(start: CMTime(seconds: a, preferredTimescale: 600), end: CMTime(seconds: b, preferredTimescale: 600)) }
        let mov = FileManager.default.temporaryDirectory.appendingPathComponent("live-\(UUID().uuidString).mov"); try await liveFilm(short, UUID().uuidString, mov)
        let trimmed = await VideoEngine.trim(film, start: 1.37, end: 4.6)
        var odd: [(String, URL)] = [("plain", film), ("changing pace", try await paced(uneven, end: t)), ("changing pace, no reordering", try await paced(uneven, end: t, reorder: false)), ("screen recording that stands still", try await paced([0, 0.02, 0.04, 3.5, 3.52, 9.8], end: 12)), ("one picture", try await paced([0], end: 4)),
            ("first picture late", try await paced((0..<90).map { 0.4 + Double($0) / 30 }, end: 3.4)), ("through a messenger", try await passed(AVURLAsset(url: film), AVAssetExportPreset640x480)), ("cut without saving again", try await passed(AVURLAsset(url: film), AVAssetExportPresetPassthrough, cut(1.37, 4.6))), ("messenger, then cut", try await passed(AVURLAsset(url: try await passed(AVURLAsset(url: film), AVAssetExportPreset640x480)), AVAssetExportPresetPassthrough, cut(0.9, 5.2))), ("trimmed by Tenzy", try XCTUnwrap(trimmed)),
            ("sound starts late", try await sounded(film, [(2, 6)])), ("sound ends early", try await sounded(film, [(0, 2.5)])), ("a gap in the sound", try await sounded(film, [(0, 1), (4, 6)])), ("a moment of sound", try await sounded(film, [(3, 3.2)])), ("picture starts late", try await sounded(film, [(0, 6)], picture: 0.5)), ("silent", try await clip(fps: 30, sound: false)),
            ("slow motion", try await clip(fps: 240, hevc: true)), ("60 sideways", try await clip(fps: 60, sideways: true)), ("Live Photo clip", mov)]
        if let hdr = try? await clip(fps: 30, hlg: true) { odd.append(("HDR", hdr)); odd.append(("HDR, cut", try await passed(AVURLAsset(url: hdr), AVAssetExportPresetPassthrough, cut(0.5, 1.7)))) } else { print("AUDIT| ODD no HDR clip can be made here") }
        for (name, u) in odd {
            let a = AVURLAsset(url: u), d = try await a.load(.duration).seconds, fine = await Respeed.whole(u); XCTAssertTrue(fine, "\(name): called damaged"); var got: [String] = []
            for r in [10.0, 2, 0.5, 0.1] {
                let made = await Respeed.make(u, rate: r); guard let m = made else { XCTFail("\(name): refused at \(r)"); got.append("REFUSED"); continue }
                let s = try await AVURLAsset(url: m).load(.duration).seconds, pic = try await look(m).pictures; got.append(String(format: "%.2f s, %d", s, pic)); XCTAssertEqual(s, d / r, accuracy: max(0.12, d / r * 0.02), "\(name) at \(r)"); XCTAssertGreaterThan(pic, 0, name); try? FileManager.default.removeItem(at: m)
            }
            let small = await Respeed.smaller(u, bytes: 3_000_000); XCTAssertNotNil(small, "\(name): a smaller copy is refused"); print("AUDIT| ODD \(name), \(String(format: "%.2f", d)) s: \(got.joined(separator: " | "))")
        }
    }
    /// What the look at every picture costs on a long film.
    func testTheLookAtEveryPictureOnTenMinutes() async throws {
        let one = AVURLAsset(url: try await clip(fps: 30, seconds: 30, size: CGSize(width: 1920, height: 1080))), c = AVMutableComposition(), all = CMTimeRange(start: .zero, duration: try await one.load(.duration)); for k in 0..<20 { try await c.insertTimeRange(all, of: one, at: CMTime(seconds: Double(k) * 30, preferredTimescale: 600)) }
        let long = try await passed(c), len = try await AVURLAsset(url: long).load(.duration).seconds; var t = Date(); let fine = await Respeed.whole(long), look = Date().timeIntervalSince(t); XCTAssertTrue(fine)
        t = Date(); let made = await Respeed.make(long, rate: 2), whole = Date().timeIntervalSince(t); XCTAssertNotNil(made); print("AUDIT| ODD ten minutes: \(Int(len)) s of 1080p, the look \(String(format: "%.1f", look)) s, all of 2x \(String(format: "%.1f", whole)) s"); XCTAssertLessThan(look, 300)
    }

    /// A video with damaged or missing pieces: nothing is made of it at any speed, it's named, and the original stays as it was. Android made a finished,
    /// smeared video of one. (24 Dec)
    @MainActor func testADamagedVideoIsRefusedAtEverySpeed() async throws {
        let src = try await clip(fps: 30, seconds: 6, size: CGSize(width: 640, height: 360)), front = FileManager.default.temporaryDirectory.appendingPathComponent("front-\(UUID().uuidString).mp4")
        // The lists in front, as in videos from the web, so the end can be missing and the file still opens.
        let e = try XCTUnwrap(AVAssetExportSession(asset: AVURLAsset(url: src), presetName: AVAssetExportPresetPassthrough)); e.outputURL = front; e.outputFileType = .mp4; e.shouldOptimizeForNetworkUse = true; await e.export()
        let good = try Data(contentsOf: front), m = try XCTUnwrap(good.range(of: Data("mdat".utf8))).upperBound, size = good.count - m
        func hurt(_ from: Double, _ to: Double, _ f: (Int) -> UInt8) -> Data { var d = good; for i in (m + Int(Double(size) * from))..<(m + Int(Double(size) * to)) { d[i] = f(i) }; return d }
        let kinds: [(String, Data)] = [("a third damaged", hurt(0.33, 0.66) { UInt8(truncatingIfNeeded: $0 &* 197 &+ 91) }), ("a little damaged", hurt(0.5, 0.53) { UInt8(truncatingIfNeeded: $0 &* 197 &+ 91) }), ("a hole in it", hurt(0.4, 0.5) { _ in 0 }), ("the end missing", good.prefix(m + size * 6 / 10))]
        let whole = await Respeed.whole(front); XCTAssertTrue(whole, "a good file is called damaged")
        final class Said: @unchecked Sendable { var names: [String] = [] }
        for (name, d) in kinds {
            let u = FileManager.default.temporaryDirectory.appendingPathComponent("IMG_2041.mp4"); try? FileManager.default.removeItem(at: u); try d.write(to: u)
            for r in [10.0, 2, 0.5, 0.1] {
                let said = Said(), t = NotificationCenter.default.addObserver(forName: StuckFile.changed, object: nil, queue: nil) { n in if let s = n.userInfo?["name"] as? String { said.names.append(s) } }
                let made = await ChainMedia.respeed(u, rate: r); NotificationCenter.default.removeObserver(t)
                print("AUDIT| HURT \(name) \(SpeedRows.words(r)): \(made == nil ? "refused" : "MADE"), named \(said.names)")
                XCTAssertNil(made, "\(name), \(r): a finished video was made"); XCTAssertTrue(said.names.contains("IMG_2041.mp4"), "\(name), \(r): not named")
                let step = await ChainRunner.apply(ChainStep(block: .videoSpeed, settings: ["speed": ChainPlanner.text(r)]), to: .video(u)); if case .success = step { XCTFail("\(name), \(r): the built tool says it's done") }
            }
            let small = await Respeed.smaller(u, bytes: 700_000); XCTAssertNil(small, "\(name): a smaller copy was made")
            XCTAssertEqual(try Data(contentsOf: u), d, "\(name): the original changed")
        }
    }

    // MARK: a smaller copy that may take the original's place

    /// Shrink Videos and Free up space: same size, same pictures, same length, sound, HDR kept, and really smaller.
    func testASmallerCopyLosesNothingButBytes() async throws {
        for (name, src) in [("30", try await clip(fps: 30, size: CGSize(width: 1280, height: 720))), ("60 sideways", try await clip(fps: 60, size: CGSize(width: 1280, height: 720), sideways: true))] {
            let was = try await look(src), made = await Respeed.smaller(src, bytes: 700_000), u = try XCTUnwrap(made, name), s = try await look(u)
            XCTAssertEqual(s.size, was.size, name); XCTAssertEqual(s.pictures, was.pictures, name); XCTAssertEqual(s.seconds, was.seconds, accuracy: 0.05, name); XCTAssertEqual(s.soundSeconds, was.soundSeconds, accuracy: 0.1, name); XCTAssertEqual(s.turn.b, was.turn.b, accuracy: 0.001, name); XCTAssertGreaterThan(s.last, 180, name)
            print("AUDIT| SMALLER \(name): \(SizeTarget.fileSize(src) ?? 0) to \(SizeTarget.fileSize(u) ?? 0) bytes, asked for 700000")
        }
        let plain = await Shrinker.plainVideo(AVURLAsset(url: try await clip(fps: 30))), silent = await Shrinker.plainVideo(AVURLAsset(url: try await clip(fps: 30, sound: false))); XCTAssertTrue(plain); XCTAssertTrue(silent)
        let hdr = await Shrinker.plainVideo(AVURLAsset(url: try await clip(fps: 30, hlg: true))); XCTAssertFalse(hdr, "an HDR video may not be replaced")
    }
    /// What a smaller copy can't stand in for is never offered: the original would be deleted for something less.
    func testSpecialPhotosAndVideosAreLeftAlone() throws {
        for k in [PHAssetMediaSubtype.photoLive, .photoDepthEffect, .photoHDR, .videoHighFrameRate, .videoCinematic, [.photoLive, .photoHDR]] { XCTAssertTrue(Shrinker.losesSomething(k, edited: false, burst: false), "\(k.rawValue)") }
        XCTAssertFalse(Shrinker.losesSomething([], edited: false, burst: false)); XCTAssertFalse(Shrinker.losesSomething(.photoScreenshot, edited: false, burst: false)); XCTAssertFalse(Shrinker.losesSomething(.videoTimelapse, edited: false, burst: false))
        XCTAssertTrue(Shrinker.losesSomething([], edited: true, burst: false)); XCTAssertTrue(Shrinker.losesSomething([], edited: false, burst: true))
        // A picture with an HDR map inside its file, and the same one without.
        func file(_ map: Bool) throws -> CGImageSource {
            let d = NSMutableData(), dst = try XCTUnwrap(CGImageDestinationCreateWithData(d, "public.jpeg" as CFString, 1, nil)); CGImageDestinationAddImage(dst, try XCTUnwrap(SampleAssets.photo().cgImage), nil)
            if map { CGImageDestinationAddAuxiliaryDataInfo(dst, kCGImageAuxiliaryDataTypeHDRGainMap, [kCGImageAuxiliaryDataInfoData: Data(repeating: 120, count: 64 * 64), kCGImageAuxiliaryDataInfoDataDescription: ["Width": 64, "Height": 64, "BytesPerRow": 64, "PixelFormat": kCVPixelFormatType_OneComponent8]] as CFDictionary) }
            XCTAssertTrue(CGImageDestinationFinalize(dst)); return try XCTUnwrap(CGImageSourceCreateWithData(d, nil))
        }
        XCTAssertFalse(Shrinker.hasMore(try file(false)))
        let with = try file(true); if CGImageSourceCopyAuxiliaryDataInfoAtIndex(with, 0, kCGImageAuxiliaryDataTypeHDRGainMap) == nil { throw XCTSkip("this simulator can't write an HDR map") }
        XCTAssertTrue(Shrinker.hasMore(with))
    }

    /// A second sound track isn't in a smaller copy: such a film is left alone.
    func testAFilmWithTwoSoundTracksIsLeftAlone() async throws {
        let one = AVURLAsset(url: try await clip(fps: 30)), c = AVMutableComposition(), v = try await one.loadTracks(withMediaType: .video)[0], a = try await one.loadTracks(withMediaType: .audio)[0], all = CMTimeRange(start: .zero, duration: try await one.load(.duration))
        try c.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid)?.insertTimeRange(all, of: v, at: .zero); for _ in 0..<2 { try c.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid)?.insertTimeRange(all, of: a, at: .zero) }
        let plain = await Shrinker.plainVideo(c); XCTAssertFalse(plain)
    }
    /// In Photos itself: a photo's and a video's copy get the date, place, favourite and album of their originals, read back; slow motion and a Live Photo aren't offered.
    func testCopiesInPhotosAreAsTheirOriginalsWere() async throws {
        guard PHPhotoLibrary.authorizationStatus(for: .readWrite) == .authorized else { return XCTFail("grant photo access first") }
        let when = Date(timeIntervalSince1970: 1_700_000_000), where_ = CLLocation(latitude: 41.7, longitude: -88.2), lib = PHPhotoLibrary.shared(), film = try await clip(fps: 30, size: CGSize(width: 1280, height: 720)), slow = try await clip(fps: 240, hevc: true)
        let jpg = FileManager.default.temporaryDirectory.appendingPathComponent("orig-\(UUID().uuidString).jpg"); try XCTUnwrap(SampleAssets.photo().jpegData(compressionQuality: 1)).write(to: jpg)
        nonisolated(unsafe) var ids: [String] = []
        try await lib.performChanges {
            var new: [PHObjectPlaceholder] = []
            for (kind, u) in [(PHAssetResourceType.photo, jpg), (.video, film), (.video, slow)] { let q = PHAssetCreationRequest.forAsset(); q.addResource(with: kind, fileURL: u, options: nil); q.creationDate = when; q.location = where_; q.isFavorite = true; if let p = q.placeholderForCreatedAsset { new.append(p) } }
            PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: "Tenzy test album").addAssets(new as NSArray); ids = new.map(\.localIdentifier)
        }
        XCTAssertEqual(ids.count, 3); let made = await Respeed.smaller(film, bytes: 700_000), copies = await Shrinker.copyIn([(ids[0], jpg), (ids[1], try XCTUnwrap(made))]), new = try XCTUnwrap(copies); XCTAssertEqual(new.count, 2)
        for (k, id) in new.enumerated() {
            let a = try XCTUnwrap(PHAsset.fetchAssets(withLocalIdentifiers: [id], options: nil).firstObject); XCTAssertEqual(try XCTUnwrap(a.creationDate).timeIntervalSince1970, when.timeIntervalSince1970, accuracy: 1); XCTAssertEqual(try XCTUnwrap(a.location).coordinate.latitude, 41.7, accuracy: 0.001); XCTAssertTrue(a.isFavorite); XCTAssertEqual(a.mediaType, k == 0 ? .image : .video)
            XCTAssertEqual(Shrinker.albums(a).map(\.localizedTitle), ["Tenzy test album"], "the copy isn't in the original's album")
        }
        let s = try XCTUnwrap(PHAsset.fetchAssets(withLocalIdentifiers: [ids[2]], options: nil).firstObject); print("AUDIT| SHRINK slow motion is marked by Photos: \(s.mediaSubtypes.contains(.videoHighFrameRate))"); XCTAssertTrue(Shrinker.losesSomething(s), "a slow-motion clip would be offered")
        // A Live Photo, made the way a camera makes one: the picture and its film carry the same name inside.
        let pair = UUID().uuidString, still = FileManager.default.temporaryDirectory.appendingPathComponent("live-\(pair).jpg"), mov = FileManager.default.temporaryDirectory.appendingPathComponent("live-\(pair).mov")
        let dst = try XCTUnwrap(CGImageDestinationCreateWithURL(still as CFURL, "public.jpeg" as CFString, 1, nil)); CGImageDestinationAddImage(dst, try XCTUnwrap(SampleAssets.photo().cgImage), [kCGImagePropertyMakerAppleDictionary: ["17": pair]] as CFDictionary); XCTAssertTrue(CGImageDestinationFinalize(dst))
        try await liveFilm(film, pair, mov); nonisolated(unsafe) var live = ""
        do { try await lib.performChanges { let q = PHAssetCreationRequest.forAsset(); q.addResource(with: .photo, fileURL: still, options: nil); q.addResource(with: .pairedVideo, fileURL: mov, options: nil); live = q.placeholderForCreatedAsset?.localIdentifier ?? "" } } catch { print("AUDIT| SHRINK Photos here wouldn't take a made Live Photo: \(error)"); return }
        let l = try XCTUnwrap(PHAsset.fetchAssets(withLocalIdentifiers: [live], options: nil).firstObject); print("AUDIT| SHRINK a Live Photo in Photos: \(l.mediaSubtypes.contains(.photoLive))"); XCTAssertTrue(Shrinker.losesSomething(l)); XCTAssertTrue(Shrinker.losesAsAFile(l)); let ok = await Shrinker.canReplace(live); XCTAssertFalse(ok); XCTAssertFalse(Shrinker.candidates(.photos).contains { $0.id == live })
    }
    /// Smaller videos: one of four can't be saved. Its original isn't among those that may be deleted, and neither is one whose copy has gone since.
    @MainActor func testOnlyOriginalsWithACopyInPhotosMayBeDeleted() async throws {
        guard PHPhotoLibrary.authorizationStatus(for: .readWrite) == .authorized else { return XCTFail("grant photo access first") }
        try FileManager.default.createDirectory(at: SmartVideos.folder, withIntermediateDirectories: true); let store = SmartRunStore(); let was = store.videos; defer { store.seed(was) }
        var list: [SmartVideos.Result] = []
        for k in 0..<4 {
            let film = try await clip(fps: 30, seconds: 1), name = "test-\(UUID().uuidString).mp4"; nonisolated(unsafe) var id = ""
            try await PHPhotoLibrary.shared().performChanges { let q = PHAssetCreationRequest.forAsset(); q.addResource(with: .video, fileURL: film, options: nil); id = q.placeholderForCreatedAsset?.localIdentifier ?? "" }
            if k != 2 { try FileManager.default.copyItem(at: film, to: SmartVideos.folder.appendingPathComponent(name)) }      // the third one's copy isn't there
            list.append(SmartVideos.Result(id: id, file: name, before: 100, after: 50, seconds: 1, worstDB: 40))
        }
        store.seed(list); let n = await store.saveVideos(Set(list.map(\.id))); XCTAssertEqual(n, 3); XCTAssertEqual(store.replaceable().map(\.id), [list[0].id, list[1].id, list[3].id])
        var gone = store.videos; gone[0].savedID = "not-there/L0/001"; store.seed(gone); XCTAssertEqual(store.replaceable().map(\.id), [list[1].id, list[3].id])
        print("AUDIT| ORIGINALS 4 videos, \(n) saved, may go: \(store.replaceable().count)")
    }
    private func liveFilm(_ from: URL, _ name: String, _ to: URL) async throws {
        let a = AVURLAsset(url: from), v = try await a.loadTracks(withMediaType: .video)[0], r = try AVAssetReader(asset: a), o = AVAssetReaderTrackOutput(track: v, outputSettings: nil); r.add(o)
        let w = try AVAssetWriter(outputURL: to, fileType: .mov), i = AVAssetWriterInput(mediaType: .video, outputSettings: nil, sourceFormatHint: try await v.load(.formatDescriptions)[0]); w.add(i)
        let m = AVMutableMetadataItem(); m.keySpace = .quickTimeMetadata; m.key = "com.apple.quicktime.content.identifier" as NSString; m.value = name as NSString; m.dataType = "com.apple.metadata.datatype.UTF-8"; w.metadata = [m]
        var d: CMFormatDescription?; CMMetadataFormatDescriptionCreateWithMetadataSpecifications(allocator: nil, metadataType: kCMMetadataFormatType_Boxed, metadataSpecifications: [[kCMMetadataFormatDescriptionMetadataSpecificationKey_Identifier: "mdta/com.apple.quicktime.still-image-time", kCMMetadataFormatDescriptionMetadataSpecificationKey_DataType: "com.apple.metadata.datatype.int8"]] as CFArray, formatDescriptionOut: &d)
        let t = AVAssetWriterInput(mediaType: .metadata, outputSettings: nil, sourceFormatHint: d), at = AVAssetWriterInputMetadataAdaptor(assetWriterInput: t); w.add(t)
        r.startReading(); w.startWriting(); w.startSession(atSourceTime: .zero)
        let s = AVMutableMetadataItem(); s.keySpace = .quickTimeMetadata; s.key = "com.apple.quicktime.still-image-time" as NSString; s.value = 0 as NSNumber; s.dataType = "com.apple.metadata.datatype.int8"
        at.append(AVTimedMetadataGroup(items: [s], timeRange: CMTimeRange(start: CMTime(value: 1, timescale: 2), duration: CMTime(value: 1, timescale: 600)))); t.markAsFinished()
        while let b = o.copyNextSampleBuffer() { while !i.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 1_000_000) }; if CMSampleBufferGetNumSamples(b) > 0 { i.append(b) } }
        i.markAsFinished(); await w.finishWriting()
    }

    // MARK: words and choices

    func testTheRowsAndTheOwnNumber() {
        XCTAssertEqual(SpeedRows.steps, [1.5, 2, 3, 4, 5, 10])
        XCTAssertEqual(SpeedRows.typed("7", slower: false, most: 100), 7); XCTAssertEqual(try XCTUnwrap(SpeedRows.typed("2,5", slower: true, most: 100)), 0.4, accuracy: 0.0001); XCTAssertEqual(SpeedRows.typed("500", slower: false, most: 100), 100); XCTAssertEqual(SpeedRows.typed("50", slower: true, most: 100), 0.1); XCTAssertNil(SpeedRows.typed("", slower: false, most: 100)); XCTAssertNil(SpeedRows.typed("0", slower: false, most: 100))
        XCTAssertEqual(ChainText.speedRate("1.5"), 1.5); XCTAssertEqual(ChainText.speedRate("slow"), 0.5); XCTAssertEqual(ChainText.speedRate("500"), 100); XCTAssertEqual(ChainText.speedRate(ChainPlanner.text(1.0 / 3)), 1.0 / 3, accuracy: 0.0001)
        XCTAssertTrue(Respeed.choppy(fps: 30, rate: 0.5)); XCTAssertFalse(Respeed.choppy(fps: 240, rate: 0.125)); XCTAssertFalse(Respeed.choppy(fps: 30, rate: 3))
    }
    func testEverySpeedSaidInEveryLanguage() {
        let said: [(String, Double)] = [
            ("make my video 3 times slower", 1 / 3), ("make my video three times slower", 1 / 3), ("play my video at half speed", 0.5), ("make my video 10x faster", 10), ("speed up my video 10x", 10), ("slow my video down 5x", 0.2), ("make my video 1.5x slower", 1 / 1.5), ("speed up my slow motion video 4x", 4), ("play my video at a third of the speed", 1 / 3), ("make my video ten times faster", 10), ("make my video 2x", 2),
            ("haz mi video 3 veces más lento", 1 / 3), ("pon mi video a la mitad de velocidad", 0.5), ("acelera mi video 10x", 10), ("haz mi video tres veces más rápido", 3),
            ("rends ma vidéo 3 fois plus lente", 1 / 3), ("mets ma vidéo à la moitié de la vitesse", 0.5), ("accélère ma vidéo 10 fois", 10),
            ("mach mein Video dreimal langsamer", 1 / 3), ("spiele mein Video mit halber Geschwindigkeit ab", 0.5), ("mach mein Video 10 mal schneller", 10), ("mach mein Video doppelt so schnell", 2),
            ("rendi il mio video 3 volte più lento", 1 / 3), ("metti il mio video a metà velocità", 0.5), ("velocizza il mio video 10 volte", 10),
            ("deixe meu vídeo 3 vezes mais lento", 1 / 3), ("coloque meu vídeo na metade da velocidade", 0.5), ("acelere meu vídeo 10 vezes", 10),
            ("मेरा वीडियो 3 गुना धीमा करो", 1 / 3), ("मेरा वीडियो आधी गति पर चलाओ", 0.5), ("मेरा वीडियो 10 गुना तेज़ करो", 10),
            ("動画を3倍遅くして", 1 / 3), ("動画を半分の速さにして", 0.5), ("動画を10倍速くして", 10), ("動画を3倍速にして", 3),
            ("把视频放慢3倍", 1 / 3), ("把视频变成半速", 0.5), ("把视频加速10倍", 10), ("把视频放慢三倍", 1 / 3)]
        for (s, want) in said {
            guard case .plan(let p) = Describe.read(s), let step = p.chain.steps.first(where: { $0.block == .videoSpeed }) else { XCTFail("\(s): \(PlanKeep.clean(s)) gives no speed step"); continue }
            XCTAssertEqual(ChainText.speedRate(step.settings["speed"]), want, accuracy: 0.004, "\(s): \(PlanKeep.clean(s))"); XCTAssertEqual(p.not, [], s)
            XCTAssertTrue(Describe.lines(p.chain).contains { $0.text.contains(SpeedRows.words(want)) }, "\(s): \(Describe.lines(p.chain).map(\.text))")
        }
        XCTAssertEqual(try XCTUnwrap(AudioMixView.speed(in: "slow this recording down 3 times")), 1 / 3, accuracy: 0.004); XCTAssertNil(AudioMixView.speed(in: "join my recordings"))
    }
}

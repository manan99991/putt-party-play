import XCTest
import AVFoundation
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
            var x: [Float] = []; _ = await AudioStream.read(u, rate: 44_100, channels: 1) { c, _ in x += c; return true }
            XCTAssertEqual(Double(x.count) / 44_100, 4 / r, accuracy: 0.12, "\(r): length")
            // Crossings of a 220 Hz hum in the loud half.
            let part = x[(x.count * 6 / 10)..<(x.count * 9 / 10)]; var up = 0, last: Float = 0; for v in part { if last < 0, v >= 0 { up += 1 }; last = v }
            let hz = Double(up) / (Double(part.count) / 44_100); print("AUDIT| SPEED sound \(SpeedRows.words(r)): \(Int(hz)) Hz of 220"); XCTAssertEqual(hz, 220, accuracy: 22, "\(r): the pitch moved")
        }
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

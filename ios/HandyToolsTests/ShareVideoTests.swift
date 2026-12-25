import XCTest
import AVFoundation
import UIKit
@testable import HandyTools

/// The Share sheet's three video jobs, checked on the file each one hands back: length, which way up, colours, sound, size.
final class ShareVideoTests: XCTestCase {
    private var dir: URL!
    override func setUpWithError() throws {
        dir = FileManager.default.temporaryDirectory.appendingPathComponent("sharevideo-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    }
    override func tearDown() { try? FileManager.default.removeItem(at: dir) }

    /// A clip as an iPhone held upright stores it: a wide picture with a "turn me" flag. Shown the right way up, the top
    /// half is red and the bottom half blue, with noise so it has something to compress.
    private func clip(sound: Bool, bps: Int = 12_000_000) async throws -> URL {
        let url = dir.appendingPathComponent("IMG_\(Int.random(in: 1000...9999)).mov")
        let w = 1920, h = 1080, frames = 60
        let writer = try AVAssetWriter(outputURL: url, fileType: .mov)
        let v = AVAssetWriterInput(mediaType: .video, outputSettings: [AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: w, AVVideoHeightKey: h,
            AVVideoColorPropertiesKey: [AVVideoColorPrimariesKey: AVVideoColorPrimaries_ITU_R_709_2, AVVideoTransferFunctionKey: AVVideoTransferFunction_ITU_R_709_2, AVVideoYCbCrMatrixKey: AVVideoYCbCrMatrix_ITU_R_709_2],
            AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: bps]])
        v.transform = CGAffineTransform(a: 0, b: 1, c: -1, d: 0, tx: CGFloat(h), ty: 0)   // 90° right
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: v, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey as String: w, kCVPixelBufferHeightKey as String: h])
        writer.add(v)
        let a = AVAssetWriterInput(mediaType: .audio, outputSettings: [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 44_100, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 96_000])
        if sound { writer.add(a) }
        XCTAssertTrue(writer.startWriting()); writer.startSession(atSourceTime: .zero)
        if sound {
            a.append(try tone(seconds: Double(frames) / 30)); a.markAsFinished()
        }
        // Moving grain, so there is something to compress.
        var noise = [UInt8](repeating: 0, count: 480 * 270); arc4random_buf(&noise, noise.count)
        let grain = try XCTUnwrap(CGContext(data: &noise, width: 480, height: 270, bitsPerComponent: 8, bytesPerRow: 480,
                                            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)?.makeImage())
        for i in 0..<frames {
            while !v.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 2_000_000) }
            var pb: CVPixelBuffer?
            CVPixelBufferPoolCreatePixelBuffer(nil, try XCTUnwrap(adaptor.pixelBufferPool), &pb)
            let buf = try XCTUnwrap(pb)
            CVPixelBufferLockBaseAddress(buf, [])
            let ctx = try XCTUnwrap(CGContext(data: CVPixelBufferGetBaseAddress(buf), width: w, height: h, bitsPerComponent: 8, bytesPerRow: CVPixelBufferGetBytesPerRow(buf),
                                              space: CGColorSpace(name: CGColorSpace.itur_709)!, bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue))
            // Turned 90° right, the stored left edge becomes the top.
            ctx.setFillColor(red: 0.8, green: 0.15, blue: 0.15, alpha: 1); ctx.fill(CGRect(x: 0, y: 0, width: w / 2, height: h))
            ctx.setFillColor(red: 0.15, green: 0.15, blue: 0.8, alpha: 1); ctx.fill(CGRect(x: w / 2, y: 0, width: w / 2, height: h))
            ctx.setAlpha(0.2); ctx.interpolationQuality = .none
            ctx.draw(grain, in: CGRect(x: -((i * 97) % 480), y: -((i * 61) % 270), width: w + 480, height: h + 270))
            CVPixelBufferUnlockBaseAddress(buf, [])
            adaptor.append(buf, withPresentationTime: CMTime(value: CMTimeValue(i), timescale: 30))
        }
        v.markAsFinished()
        await writer.finishWriting()
        XCTAssertEqual(writer.status, .completed, String(describing: writer.error))
        return url
    }

    private func tone(seconds: Double) throws -> CMSampleBuffer {
        let n = Int(seconds * 44_100)
        var pcm = (0..<n).map { Int16(12_000 * sin(2 * .pi * 440 * Double($0) / 44_100)) }
        var asbd = AudioStreamBasicDescription(mSampleRate: 44_100, mFormatID: kAudioFormatLinearPCM, mFormatFlags: kAudioFormatFlagIsSignedInteger | kAudioFormatFlagIsPacked,
                                               mBytesPerPacket: 2, mFramesPerPacket: 1, mBytesPerFrame: 2, mChannelsPerFrame: 1, mBitsPerChannel: 16, mReserved: 0)
        var fmt: CMAudioFormatDescription?
        CMAudioFormatDescriptionCreate(allocator: nil, asbd: &asbd, layoutSize: 0, layout: nil, magicCookieSize: 0, magicCookie: nil, extensions: nil, formatDescriptionOut: &fmt)
        var block: CMBlockBuffer?
        CMBlockBufferCreateWithMemoryBlock(allocator: nil, memoryBlock: nil, blockLength: n * 2, blockAllocator: nil, customBlockSource: nil, offsetToData: 0, dataLength: n * 2, flags: 0, blockBufferOut: &block)
        CMBlockBufferReplaceDataBytes(with: &pcm, blockBuffer: try XCTUnwrap(block), offsetIntoDestination: 0, dataLength: n * 2)
        var out: CMSampleBuffer?
        CMAudioSampleBufferCreateReadyWithPacketDescriptions(allocator: nil, dataBuffer: try XCTUnwrap(block), formatDescription: try XCTUnwrap(fmt), sampleCount: n,
                                                             presentationTimeStamp: .zero, packetDescriptions: nil, sampleBufferOut: &out)
        return try XCTUnwrap(out)
    }

    /// Upright, two seconds long, red above blue.
    private func checkPicture(_ url: URL, _ what: String) async throws {
        let asset = AVURLAsset(url: url)
        let length = try await asset.load(.duration).seconds
        XCTAssertEqual(length, 2, accuracy: 0.15, what)
        let gen = AVAssetImageGenerator(asset: asset); gen.appliesPreferredTrackTransform = true
        let cg = try await gen.image(at: CMTime(seconds: 1, preferredTimescale: 600)).image
        XCTAssertGreaterThan(cg.height, cg.width, "\(what): not upright any more")
        func mean(_ y: CGFloat) throws -> [Int] {
            let piece = try XCTUnwrap(cg.cropping(to: CGRect(x: CGFloat(cg.width) * 0.2, y: CGFloat(cg.height) * y, width: CGFloat(cg.width) * 0.6, height: CGFloat(cg.height) * 0.1)))
            var px = [UInt8](repeating: 0, count: 4)
            let c = try XCTUnwrap(CGContext(data: &px, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
            c.interpolationQuality = .medium; c.draw(piece, in: CGRect(x: 0, y: 0, width: 1, height: 1))
            return px.map(Int.init)
        }
        let top = try mean(0.15), bottom = try mean(0.75)
        XCTAssertGreaterThan(top[0], top[2] + 80, "\(what): the top should be red, is \(top)")
        XCTAssertGreaterThan(bottom[2], bottom[0] + 80, "\(what): the bottom should be blue, is \(bottom)")
    }

    private func tracks(_ u: URL, _ t: AVMediaType) async throws -> Int { try await AVURLAsset(url: u).loadTracks(withMediaType: t).count }

    func testSmallerIsSmallerAndTheSameVideo() async throws {
        let src = try await clip(sound: true)
        let seen = Seen()
        let made = try await ShareVideo.run(.smaller, on: src, in: dir) { seen.add($0) }.get()
        XCTAssertLessThan(ShareVideo.bytes(made), ShareVideo.bytes(src) * 9 / 10)
        XCTAssertEqual(made.deletingPathExtension().lastPathComponent, src.deletingPathExtension().lastPathComponent, "it keeps its name")
        try await checkPicture(made, "smaller")
        let sound = try await tracks(made, .audio)
        XCTAssertEqual(sound, 1, "the sound is still there")
        XCTAssertTrue(seen.all.allSatisfy { (0...1).contains($0) })
    }

    func testRemovingTheSoundLeavesThePictureAlone() async throws {
        let src = try await clip(sound: true)
        let made = try await ShareVideo.run(.silent, on: src, in: dir).get()
        let sound = try await tracks(made, .audio)
        XCTAssertEqual(sound, 0)
        try await checkPicture(made, "silent")
        let was = try await AVURLAsset(url: src).loadTracks(withMediaType: .video)[0].load(.naturalSize)
        let now = try await AVURLAsset(url: made).loadTracks(withMediaType: .video)[0].load(.naturalSize)
        XCTAssertEqual(was, now, "copied, not made smaller")
    }

    func testOnlyTheSound() async throws {
        let src = try await clip(sound: true)
        let made = try await ShareVideo.run(.sound, on: src, in: dir).get()
        XCTAssertEqual(made.pathExtension, "m4a")
        let picture = try await tracks(made, .video), sound = try await tracks(made, .audio)
        XCTAssertEqual(picture, 0); XCTAssertEqual(sound, 1)
        let file = try AVAudioFile(forReading: made)
        XCTAssertEqual(Double(file.length) / file.processingFormat.sampleRate, 2, accuracy: 0.15)
        let buf = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(file.length)))
        try file.read(into: buf)
        let ch = try XCTUnwrap(buf.floatChannelData)[0]
        let peak = (0..<Int(buf.frameLength)).map { abs(ch[$0]) }.max() ?? 0
        XCTAssertGreaterThan(peak, 0.2, "the sound came out silent")
    }

    func testItSaysWhyWhenItCant() async throws {
        let quiet = try await clip(sound: false)
        guard case .failure(let a) = await ShareVideo.run(.sound, on: quiet, in: dir) else { return XCTFail("made sound from nothing") }
        XCTAssertEqual(a, .noSound)
        let broken = dir.appendingPathComponent("broken.mov"); try Data("not a video".utf8).write(to: broken)
        for j in ShareVideo.Job.allCases {
            guard case .failure(let p) = await ShareVideo.run(j, on: broken, in: dir) else { return XCTFail("\(j) on a broken file") }
            XCTAssertEqual(p, .unreadable)
        }
        XCTAssertTrue(ShareVideo.isVideo(quiet)); XCTAssertFalse(ShareVideo.isVideo(URL(fileURLWithPath: "/a.pdf")))
    }

    private final class Seen: @unchecked Sendable {
        private let lock = NSLock(); private var v: [Double] = []
        func add(_ d: Double) { lock.withLock { v.append(d) } }
        var all: [Double] { lock.withLock { v } }
    }
}

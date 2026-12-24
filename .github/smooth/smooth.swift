// Apple's own frame-rate conversion, tried on real clips on this Mac: a real picture is left out, made again from its two neighbours and compared.
import AVFoundation
import VideoToolbox
import CoreImage
import ImageIO
import UniformTypeIdentifiers

struct Say: Error, CustomStringConvertible { let description: String; init(_ s: String) { description = s } }
let ci = CIContext()
func say(_ s: String) { print("SMOOTH| " + s) }
func jpeg(_ b: CVPixelBuffer, _ to: URL) { let i = CIImage(cvPixelBuffer: b); if let c = ci.createCGImage(i, from: i.extent), let d = CGImageDestinationCreateWithURL(to as CFURL, UTType.jpeg.identifier as CFString, 1, nil) { CGImageDestinationAddImage(d, c, [kCGImageDestinationLossyCompressionQuality: 0.85] as CFDictionary); CGImageDestinationFinalize(d) } }
func luma(_ b: CVPixelBuffer) -> [UInt8] {
    CVPixelBufferLockBaseAddress(b, .readOnly); defer { CVPixelBufferUnlockBaseAddress(b, .readOnly) }
    let w = CVPixelBufferGetWidth(b), h = CVPixelBufferGetHeight(b)
    let img = CIImage(cvPixelBuffer: b); var out = [UInt8](repeating: 0, count: w * h)
    ci.render(img, toBitmap: &out, rowBytes: w, bounds: CGRect(x: 0, y: 0, width: w, height: h), format: .L8, colorSpace: CGColorSpace(name: CGColorSpace.linearGray).flatMap { _ in CGColorSpaceCreateDeviceGray() })
    return out
}
func psnr(_ a: [UInt8], _ b: [UInt8]) -> Double { var s = 0.0; for i in a.indices { let d = Double(a[i]) - Double(b[i]); s += d * d }; let m = s / Double(a.count); return m == 0 ? 99 : 10 * log10(255 * 255 / m) }

func frames(_ u: URL, _ format: OSType) async throws -> [CVPixelBuffer] {
    let a = AVURLAsset(url: u), t = try await a.loadTracks(withMediaType: .video)[0], r = try AVAssetReader(asset: a)
    let o = AVAssetReaderTrackOutput(track: t, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: format, kCVPixelBufferIOSurfacePropertiesKey as String: [:]]); r.add(o); r.startReading()
    var out: [CVPixelBuffer] = []; while let s = o.copyNextSampleBuffer() { if let b = CMSampleBufferGetImageBuffer(s) { out.append(b) } }; return out
}

@main struct Smooth {
    static func main() async {
        say("frame rate conversion supported here: \(VTFrameRateConversionConfiguration.isSupported); low latency kind: \(VTLowLatencyFrameInterpolationConfiguration.isSupported)")
        for (w, h) in [(640, 480), (1280, 720), (720, 1280), (1920, 1080), (1080, 1920), (3840, 2160)] {
            let c = VTFrameRateConversionConfiguration(frameWidth: w, frameHeight: h, usePrecomputedFlow: false, qualityPrioritization: .quality, revision: .revision1)
            say("\(w)x\(h): \(c == nil ? "no" : "yes"), kinds of picture \(c?.supportedPixelFormats.map { String(format: "%08x", $0) }.joined(separator: " ") ?? "-"), low latency \(VTLowLatencyFrameInterpolationConfiguration(frameWidth: w, frameHeight: h, numberOfInterpolatedFrames: 3) == nil ? "no" : "yes")")
        }
        let here = URL(fileURLWithPath: CommandLine.arguments[1]), out = URL(fileURLWithPath: CommandLine.arguments[2])
        for name in ["bikes", "bunny"] { do { try await tryOut(name, here.appendingPathComponent(name + ".mp4"), out) } catch { say("\(name): \(error)") } }
    }

    static func tryOut(_ name: String, _ u: URL, _ out: URL) async throws {
        guard let c = VTFrameRateConversionConfiguration(frameWidth: 1280, frameHeight: 720, usePrecomputedFlow: false, qualityPrioritization: .quality, revision: .revision1) else { throw Say("no configuration") }
        let all = try await frames(u, c.supportedPixelFormats.first ?? kCVPixelFormatType_420YpCbCr8BiPlanarFullRange); say("\(name): \(all.count) pictures")
        var pool: CVPixelBufferPool?; CVPixelBufferPoolCreate(nil, nil, c.destinationPixelBufferAttributes as CFDictionary, &pool)
        func empty() throws -> CVPixelBuffer { var b: CVPixelBuffer?; CVPixelBufferPoolCreatePixelBuffer(nil, pool!, &b); guard let b else { throw Say("no room for a picture") }; return b }
        let p = VTFrameProcessor(); try p.startSession(configuration: c); defer { p.endSession() }
        func between(_ a: CVPixelBuffer, _ b: CVPixelBuffer, _ n: Int, _ at: [Float]) async throws -> [CVPixelBuffer] {
            let t0 = CMTime(value: CMTimeValue(n), timescale: 25), t1 = CMTime(value: CMTimeValue(n + 1), timescale: 25)
            guard let s = VTFrameProcessorFrame(buffer: a, presentationTimeStamp: t0), let e = VTFrameProcessorFrame(buffer: b, presentationTimeStamp: t1) else { throw Say("pictures refused") }
            let made = try at.map { _ in try empty() }
            let d = zip(made, at).compactMap { VTFrameProcessorFrame(buffer: $0, presentationTimeStamp: CMTimeAdd(t0, CMTime(seconds: Double($1) / 25, preferredTimescale: 90_000))) }
            guard let q = VTFrameRateConversionParameters(sourceFrame: s, nextFrame: e, opticalFlow: nil, interpolationPhase: at, submissionMode: .random, destinationFrames: d) else { throw Say("parameters refused") }
            _ = try await p.process(parameters: q); return made
        }
        // 1. every other picture left out and made again
        var made: [Double] = [], held: [Double] = [], worst: (Double, Int) = (99, 0), took = 0.0; let step = max(2, all.count / 60 * 2)
        for i in stride(from: 0, to: all.count - 2, by: step) {
            let t = Date(); let m = try await between(all[i], all[i + 2], i, [0.5])[0]; took += Date().timeIntervalSince(t)
            let real = luma(all[i + 1]), a = psnr(luma(m), real); made.append(a); held.append(psnr(luma(all[i]), real)); if a < worst.0 { worst = (a, i) }
            if i == step * 5 || i == step * 15 || i == step * 25 { for (n, b) in [("1-before", all[i]), ("2-real", all[i + 1]), ("3-made", m), ("4-after", all[i + 2])] { jpeg(b, out.appendingPathComponent("\(name)-\(i)-\(n).jpg")) } }
        }
        func mean(_ x: [Double]) -> Double { x.reduce(0, +) / Double(max(1, x.count)) }
        say(String(format: "\(name): made pictures match the real ones at %.1f dB (holding the last picture: %.1f dB), worst %.1f at %d, %.2f s a picture", mean(made), mean(held), worst.0, worst.1, took / Double(max(1, made.count))))
        let i = worst.1, m = try await between(all[i], all[i + 2], i, [0.5])[0]
        for (n, b) in [("1-before", all[i]), ("2-real", all[i + 1]), ("3-made", m), ("4-after", all[i + 2])] { jpeg(b, out.appendingPathComponent("\(name)-worst-\(n).jpg")) }
        // 2. four times slower, held beside made
        let to = out.appendingPathComponent("\(name)-4x-held-left-made-right.mp4"), w = try AVAssetWriter(outputURL: to, fileType: .mp4)
        let v = AVAssetWriterInput(mediaType: .video, outputSettings: [AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: 1280, AVVideoHeightKey: 360, AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: 5_000_000]])
        let feed = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: v, sourcePixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey as String: 1280, kCVPixelBufferHeightKey as String: 360]); w.add(v); w.startWriting(); w.startSession(atSourceTime: .zero)
        var n = 0
        func put(_ left: CVPixelBuffer, _ right: CVPixelBuffer) async throws {
            let half = CGAffineTransform(scaleX: 0.5, y: 0.5), pic = CIImage(cvPixelBuffer: right).transformed(by: half.concatenating(CGAffineTransform(translationX: 640, y: 0))).composited(over: CIImage(cvPixelBuffer: left).transformed(by: half))
            while !v.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 2_000_000) }
            var b: CVPixelBuffer?; CVPixelBufferPoolCreatePixelBuffer(nil, feed.pixelBufferPool!, &b); ci.render(pic, to: b!); feed.append(b!, withPresentationTime: CMTime(value: CMTimeValue(n), timescale: 25)); n += 1
        }
        for i in 0..<min(50, all.count - 1) { let m = try await between(all[i], all[i + 1], i, [0.25, 0.5, 0.75]); for b in [all[i]] + m { try await put(all[i], b) } }
        v.markAsFinished(); await w.finishWriting(); say("\(name): side by side \(n) pictures")
    }
}

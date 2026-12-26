// What Apple's own reader sees in each test picture (macOS has the same Vision the iPhone has). Writes one JSON line per picture.
import Foundation
import Vision
import ImageIO
import CoreGraphics

func load(_ u: URL, _ side: Int) -> CGImage? {
    guard let s = CGImageSourceCreateWithURL(u as CFURL, nil) else { return nil }
    return CGImageSourceCreateThumbnailAtIndex(s, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: side] as CFDictionary)
}
func scaled(_ cg: CGImage, _ k: Double) -> CGImage {
    let w = Int(Double(cg.width) * k), h = Int(Double(cg.height) * k)
    let c = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    c.interpolationQuality = .high; c.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h)); return c.makeImage()!
}
func text(_ cg: CGImage, fast: Bool, correct: Bool) -> [[String: Any]] {
    let r = VNRecognizeTextRequest(); r.recognitionLevel = fast ? .fast : .accurate; r.usesLanguageCorrection = correct
    if !fast { r.automaticallyDetectsLanguage = true; r.minimumTextHeight = 0.008 }
    try? VNImageRequestHandler(cgImage: cg, orientation: .up).perform([r])
    return (r.results ?? []).compactMap { o -> [String: Any]? in
        guard let t = o.topCandidates(1).first, !t.string.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
        let b = o.boundingBox, n = { (v: CGFloat) -> Double in (Double(v) * 10000).rounded() / 10000 }
        return ["t": t.string, "b": [n(b.minX), n(1 - b.maxY), n(b.width), n(b.height)], "c": Double(t.confidence)]
    }
}
func light(_ cg: CGImage) -> Double {
    let c = CGContext(data: nil, width: 16, height: 16, bitsPerComponent: 8, bytesPerRow: 16, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)!
    c.draw(cg, in: CGRect(x: 0, y: 0, width: 16, height: 16))
    let p = c.data!.assumingMemoryBound(to: UInt8.self); return Double((0..<256).reduce(0) { $0 + Int(p[$1]) }) / Double(256 * 255)
}

let folder = URL(fileURLWithPath: CommandLine.arguments[1]), out = CommandLine.arguments[2]
FileManager.default.createFile(atPath: out, contents: nil)
let h = FileHandle(forWritingAtPath: out)!
if let all = try? VNClassifyImageRequest().supportedIdentifiers() { h.write(try! JSONSerialization.data(withJSONObject: ["labels": all])); h.write(Data([10])) }
let files = try! FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil).filter { ["jpg", "jpeg", "png", "heic", "webp", "tiff", "gif", "bmp"].contains($0.pathExtension.lowercased()) }.sorted { $0.path < $1.path }
for u in files {
    autoreleasepool {
        guard let big = load(u, 2400), let small = load(u, 1024) else { print("can't open", u.lastPathComponent); return }
        var j: [String: Any] = ["id": u.deletingPathExtension().lastPathComponent, "w": big.width, "h": big.height, "png": u.pathExtension.lowercased() == "png", "light": light(small)]
        var t0 = Date(), ms: [String: Int] = [:]
        func took(_ k: String) { ms[k] = Int(Date().timeIntervalSince(t0) * 1000); t0 = Date() }
        let long = Double(max(big.width, big.height)), read = long < 1600 ? scaled(big, min(3, 1600 / long)) : big
        t0 = Date()
        j["lines"] = text(read, fast: false, correct: true); took("read")
        j["plain"] = text(small, fast: false, correct: false); took("plain")
        j["fast"] = text(small, fast: true, correct: false).map { $0["t"]! }; took("fast")
        let hd = VNImageRequestHandler(cgImage: small, orientation: .up)
        let c = VNClassifyImageRequest(); try? hd.perform([c]); took("labels")
        j["labels"] = (c.results ?? []).filter { $0.confidence > 0.03 }.prefix(40).map { [$0.identifier, (Double($0.confidence) * 1000).rounded() / 1000] as [Any] }
        let f = VNDetectFaceRectanglesRequest(); try? hd.perform([f]); took("faces")
        j["faces"] = (f.results ?? []).map { Double($0.boundingBox.width * $0.boundingBox.height) }
        let b = VNDetectBarcodesRequest(); try? hd.perform([b]); took("codes")
        j["codes"] = (b.results ?? []).map { ["kind": $0.symbology.rawValue, "says": $0.payloadStringValue ?? "", "area": Double($0.boundingBox.width * $0.boundingBox.height)] as [String: Any] }
        let a = VNRecognizeAnimalsRequest(); try? hd.perform([a]); took("animals")
        j["animals"] = (a.results ?? []).flatMap { o in o.labels.prefix(1).map { [$0.identifier, Double(o.boundingBox.width * o.boundingBox.height)] as [Any] } }
        let r = VNDetectTextRectanglesRequest(); try? hd.perform([r]); took("rows"); j["rows"] = r.results?.count ?? 0
        j["ms"] = ms
        h.write(try! JSONSerialization.data(withJSONObject: j)); h.write(Data([10]))
    }
}

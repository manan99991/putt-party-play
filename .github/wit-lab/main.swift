import Foundation
import Vision
import ImageIO
import CoreGraphics

// "What is this?" on real photos with the Mac's own Vision models (the simulator has no face, person or classifier
// models). Compiled together with ios/HandyTools/Engines/IdentifyRules.swift — the very rules the app uses.
// Usage: witlab <folder>. Prints LAB| lines and exits 1 when a person is called a thing or a thing a person, or when
// more than 1 in 10 photos get the wrong kind.
enum Identifier {}

func load(_ u: URL) -> CGImage? {
    guard let s = CGImageSourceCreateWithURL(u as CFURL, nil) else { return nil }
    return CGImageSourceCreateImageAtIndex(s, 0, nil)
}
func labels(_ cg: CGImage) -> [(String, Double)] {
    let r = VNClassifyImageRequest(); try? VNImageRequestHandler(cgImage: cg).perform([r])
    return (r.results ?? []).map { ($0.identifier, Double($0.confidence)) }
}
func animal(_ cg: CGImage) -> String? {
    let r = VNRecognizeAnimalsRequest(); try? VNImageRequestHandler(cgImage: cg).perform([r])
    guard let top = r.results?.compactMap({ $0.labels.first }).max(by: { $0.confidence < $1.confidence }), top.confidence > 0.6 else { return nil }
    return top.identifier
}

let dir = URL(fileURLWithPath: CommandLine.arguments[1])
let files = (try FileManager.default.contentsOfDirectory(atPath: dir.path)).filter { $0.hasPrefix("wit-") && $0.hasSuffix(".jpg") }.sorted()
let want: [String: [Identifier.Category]] = ["plant": [.plant], "animal": [.animal], "landmark": [.place], "object": [.product, .vehicle, .object, .food], "person": [.person]]
var personWrong: [String] = [], kindWrong: [String] = []
for f in files {
    guard let cg = load(dir.appendingPathComponent(f)) else { print("LAB| \(f): can't open"); continue }
    let cat = f.split(separator: "-")[1].description
    let p = Identifier.personSignals(cg)
    let a = animal(cg)
    let ls = labels(cg)
    let specific = ls.filter { !Identifier.generic.contains($0.0.lowercased()) }
    // The first label that names a kind wins, as on the card after ranking (best specific labels first).
    let top = specific.prefix(6).first { Identifier.categoryFor($0.0, animal: false, barcode: false) != .object } ?? specific.first
    let subject = Identifier.mainSubject(.init(faces: p.faces, faceArea: p.faceArea, personPixels: p.pixels, bodies: p.bodies, animal: a != nil))
    let kind: Identifier.Category = subject == .person || subject == .people ? .person : Identifier.categoryFor(top?.0, animal: a != nil, barcode: false)
    let isPerson = subject == .person || subject == .people
    if (cat == "person") != isPerson { personWrong.append(f) }
    if !(want[cat] ?? []).contains(kind) { kindWrong.append("\(f)=\(kind.rawValue)") }
    let steps = top.map { Identifier.categoryFor($0.0, animal: false, barcode: false) } ?? .object
    print("LAB| \(f): subject \(subject) kind \(kind.rawValue) top \(top.map { "\($0.0) \(Int($0.1 * 100))" } ?? "-") animal \(a ?? "-") faces \(p.faces) face \(String(format: "%.4f", p.faceArea)) pixels \(String(format: "%.3f", p.pixels)) bodies \(p.bodies) | labels \(specific.prefix(5).map { "\($0.0) \(Int($0.1 * 100))" }.joined(separator: ", ")) (label kind \(steps.rawValue))")
}
print("LAB| \(files.count) photos; person mistakes \(personWrong); kind mistakes \(kindWrong.count): \(kindWrong)")
exit(personWrong.isEmpty && kindWrong.count * 10 <= files.count ? 0 : 1)
// run 1798246876
// run 1798246962
// run 1798247039
// run 1798247178

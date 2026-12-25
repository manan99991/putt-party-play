import Foundation
setbuf(stdout, nil)
let set = URL(fileURLWithPath: CommandLine.arguments[1]), res = URL(fileURLWithPath: CommandLine.arguments[2])
let model = WhatIsItModel(data: try! Data(contentsOf: res.appendingPathComponent("whatisit.bin")))!, join = Joining(data: try! Data(contentsOf: res.appendingPathComponent("whatisit.json")))!
func json(_ u: URL) -> Any { try! JSONSerialization.jsonObject(with: Data(contentsOf: u)) }
func num(_ v: Any?) -> Double { (v as? NSNumber)?.doubleValue ?? 0 }
for f in json(set.appendingPathComponent("files/files.json")) as! [[String: Any]] {
    let n = f["file"] as! String, r = RealType.of(set.appendingPathComponent("files/" + n)); print("SCORE|newfile|\(n)|\(r.type.rawValue)|\(r.ext)|\(r.state.rawValue)")
}
for l in try! String(contentsOf: set.appendingPathComponent("texts.tsv"), encoding: .utf8).split(separator: "\n") {
    let c = l.components(separatedBy: "\t"); guard c.count > 3 else { continue }
    var k = WhatIsIt.Look(type: .text); k.text = c[3].replacingOccurrences(of: "\\n", with: "\n").replacingOccurrences(of: "\\t", with: "\t")
    let a = WhatIsIt.decide(k, model: model, join: join); print("SCORE|newtext|\(c[0])|\(a.subject?.rawValue ?? "-")|\(a.sure)|\((a.chance * 100).rounded() / 100)|\(a.maybe.map(\.rawValue).joined(separator: ","))")
}
var t = 0.0, n = 0, seen: [String: WhatIsIt.Answer] = [:]
for (file, tag) in [("made.jsonl", "newmade"), ("photos.jsonl", "newphoto"), ("made2.jsonl", "newmade2"), ("open2.jsonl", "newphoto2")] {
for l in (try? String(contentsOf: set.appendingPathComponent(file), encoding: .utf8))?.split(separator: "\n") ?? [] {
    guard let j = try? JSONSerialization.jsonObject(with: Data(l.utf8)) as? [String: Any], let id = j["id"] as? String else { continue }
    var k = WhatIsIt.Look(); k.width = num(j["w"]); k.height = num(j["h"]); k.screenshot = (j["png"] as? Bool ?? false) && (1.6...2.4).contains(max(k.width, k.height) / min(k.width, k.height)) && min(k.width, k.height) >= 600
    k.pieces = (j["lines"] as! [[String: Any]]).map { o in let b = o["b"] as! [Any]; return .init(text: o["t"] as! String, x: num(b[0]), y: num(b[1]), w: num(b[2]), h: num(b[3])) }
    for a in j["labels"] as! [[Any]] { k.labels[a[0] as! String] = num(a[1]) }
    k.faces = (j["faces"] as! [Any]).map(num); k.animals = (j["animals"] as! [[Any]]).map { num($0[1]) }; k.codes = (j["codes"] as! [[String: Any]]).map { .init(kind: $0["kind"] as! String, says: $0["says"] as! String, area: num($0["area"])) }
    let s = Date(), a = WhatIsIt.decide(k, model: model, join: join); t += Date().timeIntervalSince(s); n += 1
    seen[id] = a; seen[(id as NSString).deletingPathExtension] = a
    print("SCORE|\(tag)|\(id)|\(a.subject?.rawValue ?? "-")|\(a.sure)|\((a.chance * 1000).rounded() / 1000)|\(a.maybe.map(\.rawValue).joined(separator: ","))|\(WhatIsItJobs.jobs(a).prefix(6).joined(separator: ","))")
}
}
// Groups (25 Dec): several pictures given at once, decided together the way the page does. Each row: id, then file names.
// On Linux the receipt row's own reading (Apple's) can't run, so the count here is of pictures the engine itself calls a receipt or bill.
for l in (try? String(contentsOf: set.appendingPathComponent("groups.tsv"), encoding: .utf8))?.split(separator: "\n") ?? [] {
    let c = l.components(separatedBy: "\t").map { $0.trimmingCharacters(in: .whitespaces) }; guard c.count > 2 else { continue }
    let f = c.dropFirst().map { seen[$0] ?? seen[($0 as NSString).deletingPathExtension] }, got = f.compactMap { $0 }
    let a = WhatIsIt.together(Array(got.prefix(30))), bills = got.filter { $0.sure && [.receipt, .restaurantBill].contains($0.subject) }.count
    print("SCORE|group|\(c[0])|\(a.subject?.rawValue ?? "-")|\(a.sure)|\(a.maybe.map(\.rawValue).joined(separator: ","))|\(a.marks.contains(.mixed) ? "mixed" : "")|\(f.count) given, \(got.count) read, \(bills) receipts|\(WhatIsItJobs.jobs(a).prefix(6).joined(separator: ","))")
}
print("SCORE|speed|\(n) pages, \(Int(t / Double(max(1, n)) * 1000)) ms each (debug build)")

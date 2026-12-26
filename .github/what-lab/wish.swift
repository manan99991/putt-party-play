import Foundation
setbuf(stdout, nil)
/// "photo", "restaurant-bill typed-pdf" → what the page would hold, said surely.
func held(_ k: String, _ marks: [String]) -> (WhatIsIt.Answer, ChainKind)? {
    let types: [String: (RealType, ChainKind)] = ["photo": (.photo, .image), "screenshot": (.photo, .image), "video": (.video, .video), "audio": (.audio, .audio), "pdf": (.pdf, .pdf), "text": (.text, .text), "link": (.link, .text), "zip": (.zip, .file), "word": (.word, .file), "sheet": (.sheet, .file), "contact": (.contact, .file), "other": (.other, .file)]
    guard let (t, c) = types[k] else { return nil }
    var a = WhatIsIt.Answer(type: t)
    for m in marks { if let s = WhatIsIt.Subject(rawValue: m), a.subject == nil { a.subject = s; a.sure = true; a.chance = 1 } else if let x = WhatIsIt.Mark(rawValue: m) { a.marks.append(x) } }
    if marks.contains("speech") { a.marks.append(.speech) }
    if marks.contains("locked-pdf") { a.state = .locked }
    return (a, c)
}
func offered(_ a: WhatIsIt.Answer, _ k: ChainKind) -> [String] {
    WhatIsItJobs.once(WhatIsItJobs.jobs(a) + ([.pdf, .image, .text].contains(k) ? ["word"] : []) + ToolHandoff.tools(for: k).map { "tool-" + $0 } + ChainTemplates.listed.filter { $0.problem(starting: k) == nil }.map { "chain-" + $0.id })
}
func out(_ tag: String, _ id: String, _ said: String, _ right: String, _ w: Wish) {
    print("SCORE|\(tag)|\(id)|\(w.want.rawValue)|\(w.jobs.joined(separator: ","))|\(w.sure)|\(w.plan.map { $0.steps.map { $0.block.rawValue }.joined(separator: "+") } ?? "")|\(w.answer ?? "")|\(w.cannot.joined(separator: "; "))|\(right)|\(said)")
}
let set = URL(fileURLWithPath: CommandLine.arguments[1])
func rows(_ f: String) -> [[String]] { try! String(contentsOf: set.appendingPathComponent(f), encoding: .utf8).split(separator: "\n").map { $0.components(separatedBy: "\t") } }
for c in rows("wishes.tsv") where c.count >= 6 {
    let id = c[0] + c[1]
    if let (a, k) = held(c[2], c[3] == "none" ? [] : [c[3]]) { out("newwish", c[0], c[4], c[5...].joined(separator: " "), Wish.read(c[4], file: a, kind: k, offered: offered(a, k))) }
    else { out("newwish", c[0], c[4], c[5...].joined(separator: " "), Wish.read(c[4], tools: NearTools.nearest(Wish.named(c[4])).map { "tool-" + $0 })) }
}
for (i, c) in rows("withfile.tsv").enumerated() where c.count >= 3 {
    let p = c[0].split(separator: " ").map(String.init)
    if let (a, k) = held(p[0], Array(p.dropFirst(2))) { out("withfile", "f\(i)", c[1], c[2], Wish.read(c[1], file: a, kind: k, offered: offered(a, k))) }
}

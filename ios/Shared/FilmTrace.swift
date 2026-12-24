import Foundation

/// Where a film was made, and on which phone, taken out of the finished file itself. Asked to leave the camera's words out, Apple's export still copies what is
/// written on the tracks and turns a place into its own number form ("loci"), so the page said "location is dropped" and it wasn't. (24 Dec)
/// Only the boxes that hold such words are blanked, in place: nothing moves, no picture or sound is touched.
enum FilmTrace {
    /// `all`: every word the camera wrote goes. Otherwise only place, make, model and software; a day or a song's title stays.
    @discardableResult static func wipe(_ url: URL, all: Bool) -> Bool {
        guard ["mp4", "mov", "m4v", "m4a", "3gp"].contains(url.pathExtension.lowercased()), let h = try? FileHandle(forUpdating: url) else { return false }
        defer { try? h.close() }
        let size = (try? h.seekToEnd()) ?? 0; var at: UInt64 = 0, done = false
        while at + 8 <= size {
            guard (try? h.seek(toOffset: at)) != nil, let head = try? h.read(upToCount: 16), head.count >= 8 else { return done }
            var n = UInt64(word(head, 0)), skip: UInt64 = 8; let t = name(head, 4)
            if n == 1, head.count == 16 { n = UInt64(word(head, 8)) << 32 | UInt64(word(head, 12)); skip = 16 }
            if n == 0 { n = size - at }
            guard n >= skip, at + n <= size else { return done }
            if t == "moov" || t == "udta" || t == "meta" {
                guard n < 400_000_000, (try? h.seek(toOffset: at)) != nil, var box = try? h.read(upToCount: Int(n)), box.count == Int(n) else { return done }
                let was = box
                if t == "moov" { walk(&box, Int(skip), box.count, all) } else { clean(&box, 0, box.count, t, all) }
                if box != was { guard (try? h.seek(toOffset: at)) != nil, (try? h.write(contentsOf: box)) != nil else { return done } }
                done = true
            }
            at += n
        }
        return done
    }
    private static func word(_ d: Data, _ i: Int) -> UInt32 { (0..<4).reduce(0) { $0 << 8 | UInt32(d[d.startIndex + i + $1]) } }
    private static func name(_ d: Data, _ i: Int) -> String { String(decoding: d[(d.startIndex + i)..<(d.startIndex + i + 4)].map { $0 == 0xa9 ? 0x40 : $0 }, as: UTF8.self) }      // © is written @ here
    /// The boxes lying in `from..<to`.
    private static func boxes(_ d: Data, _ from: Int, _ to: Int) -> [(t: String, at: Int, n: Int)] {
        var out: [(String, Int, Int)] = [], i = from
        while i + 8 <= to { let n = Int(word(d, i)); guard n >= 8, i + n <= to else { break }; out.append((name(d, i + 4), i, n)); i += n }
        return out
    }
    private static func blank(_ d: inout Data, _ at: Int, _ n: Int) {
        d.replaceSubrange((at + 4)..<(at + n), with: Data("free".utf8) + Data(count: n - 8))
    }
    private static func walk(_ d: inout Data, _ from: Int, _ to: Int, _ all: Bool) {
        for b in boxes(d, from, to) {
            switch b.t {
            case "udta", "meta", "uuid": clean(&d, b.at, b.n, b.t, all)
            case "trak":
                // A track that isn't picture, sound or words is the camera's own notes over time (its place too).
                let media = boxes(d, b.at + 8, b.at + b.n).first { $0.t == "mdia" }.flatMap { m in boxes(d, m.at + 8, m.at + m.n).first { $0.t == "hdlr" } }
                if let m = media, m.n >= 24, name(d, m.at + 16) == "meta" { blank(&d, b.at, b.n) } else { walk(&d, b.at + 8, b.at + b.n, all) }
            case "mdia", "minf", "stbl": break
            default: break
            }
        }
    }
    private static let marks: Set<String> = ["@xyz", "loci", "@mak", "@mod", "@swr", "@too", "@enc", "manu", "modl", "gps0", "@gps", "XMP_", "@cam", "Xtra", "SDLN", "smrd", "smta"]
    private static func telling(_ key: String) -> Bool { let k = key.lowercased(); return ["location", "gps", "make", "model", "software", "camera", "author", "xyz", "content.identifier"].contains { k.contains($0) } || marks.contains(key) }
    private static func clean(_ d: inout Data, _ at: Int, _ n: Int, _ t: String, _ all: Bool) {
        if all || t == "uuid" { blank(&d, at, n); return }
        if t == "udta" {
            for b in boxes(d, at + 8, at + n) { if b.t == "meta" { clean(&d, b.at, b.n, "meta", false) } else if telling(b.t) { blank(&d, b.at, b.n) } }
            return
        }
        // "meta": in an MP4 four bytes come first, in a MOV they don't.
        let inner = [at + 8, at + 12].first { i in i + 8 <= at + n && boxes(d, i, at + n).contains { $0.t == "hdlr" } }
        guard let inner else { blank(&d, at, n); return }
        let kids = boxes(d, inner, at + n); var names: [String] = []
        if let k = kids.first(where: { $0.t == "keys" }) {
            var i = k.at + 16
            while i + 8 <= k.at + k.n { let m = Int(word(d, i)); guard m >= 8, i + m <= k.at + k.n else { break }
                let s = String(decoding: d[(d.startIndex + i + 8)..<(d.startIndex + i + m)], as: UTF8.self); names.append(s)
                if telling(s) { d.replaceSubrange((i + 8)..<(i + m), with: Data(repeating: 0x78, count: m - 8)) }
                i += m }
        }
        for l in kids where l.t == "ilst" {
            for b in boxes(d, l.at + 8, l.at + l.n) {
                let i = Int(word(d, b.at + 4)); let key = names.isEmpty ? b.t : (i >= 1 && i <= names.count ? names[i - 1] : b.t)
                guard telling(key) else { continue }
                // The entry stays, so the others keep their number; what it says goes.
                for v in boxes(d, b.at + 8, b.at + b.n) where v.t == "data" && v.n > 16 { d.replaceSubrange((v.at + 16)..<(v.at + v.n), with: Data(repeating: 0x20, count: v.n - 16)) }
                if names.isEmpty { blank(&d, b.at, b.n) }
            }
        }
    }
}

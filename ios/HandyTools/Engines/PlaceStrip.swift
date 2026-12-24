import Foundation
import ImageIO

/// Takes where a photo or video was taken out of the file, and nothing else (24 Dec: Make a Zip saved every photo again to do this, a little worse
/// each time and as a JPEG). Only the notes beside the picture are changed, in place: the picture's own bytes, the size of the file, the date and the
/// camera stay as they were. Works on JPEG, HEIC, PNG, WebP, TIFF and most RAW photos, and on MOV and MP4 videos. Read back afterwards.
enum PlaceStrip {
    enum Outcome: Equatable { case none, done, failed }      // none: there was no place in it

    /// `url` is changed itself, so hand it a copy.
    static func strip(_ url: URL, isVideo: Bool) -> Outcome { isVideo ? video(url) : photo(url) }

    static func photo(_ url: URL) -> Outcome {
        guard var d = try? Data(contentsOf: url) else { return .failed }
        let had = has(d)
        let changed = photo(&d)
        if !had, !changed { return .none }
        guard changed, !has(d), CGImageSourceCreateWithData(d as CFData, nil).map({ CGImageSourceGetCount($0) > 0 }) == true, (try? d.write(to: url)) != nil else { return .failed }
        return .done
    }

    /// Does the phone see a place in this photo?
    static func has(_ d: Data) -> Bool {
        guard let s = CGImageSourceCreateWithData(d as CFData, nil) else { return false }
        for i in 0..<max(1, CGImageSourceGetCount(s)) {
            let p = CGImageSourceCopyPropertiesAtIndex(s, i, nil) as? [String: Any]
            if let g = p?[kCGImagePropertyGPSDictionary as String] as? [String: Any], g[kCGImagePropertyGPSLatitude as String] != nil || g[kCGImagePropertyGPSLongitude as String] != nil { return true }
        }
        return false
    }

    /// The notes changed in memory. True when anything was taken out.
    static func photo(_ d: inout Data) -> Bool {
        var b = [UInt8](d), changed = false
        // Every block of camera notes: they start with "II*" or "MM*" and a list that has to make sense.
        var i = 0
        while i + 8 < b.count {
            if (b[i] == 0x49 && b[i + 1] == 0x49 && b[i + 2] == 0x2A && b[i + 3] == 0) || (b[i] == 0x4D && b[i + 1] == 0x4D && b[i + 2] == 0 && b[i + 3] == 0x2A) {
                if exif(&b, at: i, little: b[i] == 0x49) { changed = true }
                i += 8
            } else { i += 1 }
        }
        if words(&b) { changed = true }
        if changed { if b.starts(with: [0x89, 0x50, 0x4E, 0x47]) { sums(&b) }; d = Data(b) }
        return changed
    }

    /// The entry that leads to the place is taken out of the list, and the place itself is wiped.
    private static func exif(_ b: inout [UInt8], at base: Int, little: Bool) -> Bool {
        let all = b.count
        func u16(_ b: [UInt8], _ p: Int) -> Int? { p >= 0 && p + 2 <= all ? (little ? Int(b[p]) | Int(b[p + 1]) << 8 : Int(b[p]) << 8 | Int(b[p + 1])) : nil }
        func u32(_ b: [UInt8], _ p: Int) -> Int? {
            guard p >= 0, p + 4 <= all else { return nil }
            let (w, x, y, z) = (Int(b[p]), Int(b[p + 1]), Int(b[p + 2]), Int(b[p + 3]))
            return little ? w | x << 8 | y << 16 | z << 24 : w << 24 | x << 16 | y << 8 | z
        }
        func list(_ b: [UInt8], _ at: Int) -> Int? {
            guard let n = u16(b, at), n > 0, n < 300, at + 2 + n * 12 <= all else { return nil }
            for k in 0..<n { guard let type = u16(b, at + 4 + k * 12), (1...13).contains(type) else { return nil } }
            return n
        }
        guard let first = u32(b, base + 4), first >= 8, let n = list(b, base + first) else { return false }
        let at = base + first
        guard let k = (0..<n).first(where: { u16(b, at + 2 + $0 * 12) == 0x8825 }), let to = u32(b, at + 2 + k * 12 + 8) else { return false }
        if let g = list(b, base + to) {
            let width = [0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8, 4]
            for e in 0..<g {
                let p = base + to + 2 + e * 12
                guard let type = u16(b, p + 2), let count = u32(b, p + 4), count < 100_000 else { continue }
                let size = width[type] * count
                if size > 4, let far = u32(b, p + 8), far >= 8, base + far + size <= all { for x in (base + far)..<(base + far + size) { b[x] = 0 } }
            }
            for x in (base + to)..<(base + to + 2 + g * 12) { b[x] = 0 }
        }
        // The entries after it move up one place; the pointer to the next list goes along.
        let end = min(all, at + 2 + n * 12 + 4), from = at + 2 + (k + 1) * 12
        for x in from..<end { b[x - 12] = b[x] }
        for x in max(from - 12, end - 12)..<end { b[x] = 0 }
        if little { b[at] = UInt8((n - 1) & 0xFF); b[at + 1] = UInt8((n - 1) >> 8) } else { b[at] = UInt8((n - 1) >> 8); b[at + 1] = UInt8((n - 1) & 0xFF) }
        return true
    }

    /// Editing apps write the place down a second time, in words.
    private static func words(_ b: inout [UInt8]) -> Bool {
        let open = Array("<x:xmpmeta".utf8), close = Array("</x:xmpmeta>".utf8)
        let names = #"(?:exif:GPS\w+|photoshop:(?:City|State|Country)|Iptc4xmpCore:(?:Location|CountryCode)|Iptc4xmpExt:LocationCreated)"#
        guard let re = try? NSRegularExpression(pattern: names + #"\s*=\s*"([^"]*)"|<("# + names + #")[^>]*>(.*?)</\2>"#, options: [.dotMatchesLineSeparators]) else { return false }
        var from = 0, changed = false
        while let a = find(open, in: b, from: from), let z = find(close, in: b, from: a) {
            // One letter a byte, so a place in the text is a place in the file.
            let s = String(decoding: b[a..<z].map { UInt16($0) }, as: UTF16.self)
            for m in re.matches(in: s, range: NSRange(location: 0, length: z - a)) {
                for g in [1, 3] where m.range(at: g).location != NSNotFound && m.range(at: g).length > 0 {
                    let r = m.range(at: g); var inTag = false
                    for x in (a + r.location)..<(a + NSMaxRange(r)) {
                        if g == 3, b[x] == 0x3C { inTag = true }
                        let tag = inTag
                        if g == 3, b[x] == 0x3E { inTag = false }
                        if !tag { b[x] = 0x20 }
                    }
                    changed = true
                }
            }
            from = z + close.count
        }
        return changed
    }
    private static func find(_ what: [UInt8], in b: [UInt8], from: Int) -> Int? {
        guard from >= 0, from < b.count else { return nil }
        return b.withUnsafeBufferPointer { p -> Int? in
            guard let start = p.baseAddress, let hit = memmem(start + from, b.count - from, what, what.count) else { return nil }
            return UnsafeRawPointer(hit) - UnsafeRawPointer(start)
        }
    }

    /// A PNG adds a check number to each piece; the changed ones get theirs again.
    private static func sums(_ b: inout [UInt8]) {
        var p = 8
        while p + 12 <= b.count {
            let n = Int(b[p]) << 24 | Int(b[p + 1]) << 16 | Int(b[p + 2]) << 8 | Int(b[p + 3])
            guard n >= 0, p + 12 + n <= b.count else { return }
            let kind = String(decoding: b[(p + 4)..<(p + 8)], as: UTF8.self)
            if ["eXIf", "iTXt", "tEXt", "zTXt"].contains(kind) {
                let c = ZipWriter.crc32(Data(b[(p + 4)..<(p + 8 + n)]))
                for k in 0..<4 { b[p + 8 + n + k] = UInt8((c >> UInt32(24 - 8 * k)) & 0xFF) }
            }
            p += 12 + n
        }
    }

    // MARK: videos

    /// The index of a MOV or MP4 holds the place; the film itself is somewhere else in the file and isn't read.
    static func video(_ url: URL) -> Outcome {
        guard let h = try? FileHandle(forUpdating: url), let size = try? h.seekToEnd() else { return .failed }
        defer { try? h.close() }
        var at: UInt64 = 0, any = false
        while at + 8 <= size {
            guard (try? h.seek(toOffset: at)) != nil, let head = try? h.read(upToCount: 16), head.count >= 8 else { break }
            let x = [UInt8](head); var n = x[0..<4].reduce(UInt64(0)) { $0 << 8 | UInt64($1) }
            if n == 1, x.count == 16 { n = x[8..<16].reduce(UInt64(0)) { $0 << 8 | UInt64($1) } } else if n == 0 { n = size - at }
            guard n >= 8, n <= size - at else { break }
            if String(decoding: x[4..<8], as: UTF8.self) == "moov" {
                guard n < 200_000_000, (try? h.seek(toOffset: at)) != nil, let d = try? h.read(upToCount: Int(n)), d.count == Int(n) else { return .failed }
                var b = [UInt8](d)
                if index(&b) {
                    guard (try? h.seek(toOffset: at)) != nil, (try? h.write(contentsOf: Data(b))) != nil else { return .failed }
                    any = true
                }
            }
            at += n
        }
        return any ? .done : .none
    }

    static func index(_ b: inout [UInt8]) -> Bool {
        var changed = false
        // "©xyz" and "loci" become empty space of the same size.
        for tag in [[0xA9, 0x78, 0x79, 0x7A], Array("loci".utf8)] as [[UInt8]] {
            var from = 4
            while let p = find(tag, in: b, from: from) {
                let n = Int(b[p - 4]) << 24 | Int(b[p - 3]) << 16 | Int(b[p - 2]) << 8 | Int(b[p - 1])
                if (12...4000).contains(n), p - 4 + n <= b.count {
                    let free = Array("free".utf8); for k in 0..<4 { b[p + k] = free[k] }
                    for x in (p + 4)..<(p - 4 + n) { b[x] = 0 }
                    changed = true
                }
                from = p + 4
            }
        }
        // Apple's own way: a named value. The name is made meaningless, the value blank.
        let name = Array("com.apple.quicktime.location.".utf8), gone = Array("com.apple.quicktime.nothing__".utf8); var from = 0, named = false
        while let p = find(name, in: b, from: from) { for k in 0..<min(gone.count, name.count) { b[p + k] = gone[k] }; named = true; from = p + name.count }
        if named {
            let s = String(decoding: b.map { UInt16($0) }, as: UTF16.self)
            if let re = try? NSRegularExpression(pattern: #"[+-]\d{2}(?:\d{2}){0,2}(?:\.\d+)?[+-]\d{3}(?:\d{2}){0,2}(?:\.\d+)?(?:[+-]\d+(?:\.\d+)?)?/"#) {
                for m in re.matches(in: s, range: NSRange(location: 0, length: b.count)) { for x in m.range.location..<NSMaxRange(m.range) { b[x] = 0x20 } }
            }
        }
        return changed || named
    }
}

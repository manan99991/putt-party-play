import CoreText
import Foundation
import UIKit
import zlib

/// 26 Dec (formats-100): the kinds File Opener only named — fonts (TTF, OTF, WOFF) and ISO discs — now show what they are.
/// Every reader returns nil instead of throwing, so a bad file gets the plain "can't show" page, never a crash.
enum FormatExtras {
    static let fontExts: Set<String> = ["ttf", "otf", "ttc", "woff"]

    /// What the first bytes say a font is, or nil.
    static func isFont(_ b: [UInt8]) -> Bool {
        guard b.count >= 4 else { return false }
        let w = String(decoding: b[0..<4], as: UTF8.self)
        return b[0..<4] == [0, 1, 0, 0] || ["OTTO", "true", "ttcf", "wOFF"].contains(w)
    }

    // MARK: fonts

    /// A picture of the font itself: "Aa", the alphabet, digits and a sample line, drawn with Core Text.
    static func fontSheet(_ url: URL) -> UIImage? {
        guard let raw = try? Data(contentsOf: url, options: .mappedIfSafe), raw.count > 12, raw.count < 40_000_000 else { return nil }
        let data = raw.starts(with: Array("wOFF".utf8)) ? (woffToSfnt(raw) ?? Data()) : raw
        guard !data.isEmpty, let descs = CTFontManagerCreateFontDescriptorsFromData(data as CFData) as? [CTFontDescriptor], let first = descs.first else { return nil }
        let bigCT = CTFontCreateWithFontDescriptor(first, 72, nil)
        let big: UIFont = bigCT as UIFont
        let body: UIFont = CTFontCreateWithFontDescriptor(first, 26, nil) as UIFont
        let fullName: String = CTFontCopyFullName(bigCT) as String
        let name = fullName.isEmpty ? url.deletingPathExtension().lastPathComponent : fullName
        let lines: [(String, UIFont, UIColor)] = [
            ("Aa", big, .black),
            ("ABCDEFGHIJKLMNOPQRSTUVWXYZ", body, .black),
            ("abcdefghijklmnopqrstuvwxyz", body, .black),
            ("0123456789 &?!.,", body, .black),
            ("The quick brown fox jumps over the lazy dog.", body, .black),
            (name, UIFont.systemFont(ofSize: 18), .darkGray),
        ]
        let width: CGFloat = 1000, pad: CGFloat = 40
        let heights: [CGFloat] = lines.map { $0.1.ascender - $0.1.descender + 18 }
        let size = CGSize(width: width, height: heights.reduce(pad * 2, +))
        return UIGraphicsImageRenderer(size: size).image { ctx in
            UIColor.white.setFill(); ctx.fill(CGRect(origin: .zero, size: size))
            var y = pad
            for (i, l) in lines.enumerated() {
                let s = NSAttributedString(string: l.0, attributes: [.font: l.1, .foregroundColor: l.2])
                s.draw(with: CGRect(x: pad, y: y, width: width - pad * 2, height: heights[i]), options: [.usesLineFragmentOrigin, .truncatesLastVisibleLine], context: nil)
                y += heights[i]
            }
        }
    }

    /// A WOFF 1.0 web font back into the TrueType/OpenType font inside it (each table is zlib-packed on its own).
    static func woffToSfnt(_ d: Data) -> Data? {
        let b = [UInt8](d)
        func u16(_ i: Int) -> Int { i + 1 < b.count ? Int(b[i]) << 8 | Int(b[i + 1]) : 0 }
        func u32(_ i: Int) -> Int { i + 3 < b.count ? Int(b[i]) << 24 | Int(b[i + 1]) << 16 | Int(b[i + 2]) << 8 | Int(b[i + 3]) : 0 }
        guard b.count > 44, b.starts(with: Array("wOFF".utf8)) else { return nil }
        let n = u16(12)
        guard (1...200).contains(n), 44 + n * 20 <= b.count else { return nil }
        var out = [UInt8](), bodies = [[UInt8]](), dir = [(tag: Int, sum: Int, orig: Int)]()
        func w16(_ v: Int) { out.append(UInt8(v >> 8 & 0xFF)); out.append(UInt8(v & 0xFF)) }
        func w32(_ v: Int) { w16(v >> 16 & 0xFFFF); w16(v & 0xFFFF) }
        for i in 0..<n {
            let p = 44 + i * 20
            let off = u32(p + 4), comp = u32(p + 8), orig = u32(p + 12)
            guard off >= 0, comp > 0, off + comp <= b.count, orig > 0, orig < 50_000_000 else { return nil }
            let raw = Array(b[off..<(off + comp)])
            if comp < orig {
                var dest = [UInt8](repeating: 0, count: orig)
                var len = uLongf(orig)
                let r = raw.withUnsafeBufferPointer { src in dest.withUnsafeMutableBufferPointer { dst in
                    uncompress(dst.baseAddress, &len, src.baseAddress, uLong(comp)) } }
                guard r == Z_OK, Int(len) == orig else { return nil }
                bodies.append(dest)
            } else { bodies.append(raw) }
            dir.append((u32(p), u32(p + 16), orig))
        }
        var es = 0; while (1 << (es + 1)) <= n { es += 1 }
        w32(u32(4)); w16(n); w16((1 << es) * 16); w16(es); w16(n * 16 - (1 << es) * 16)
        var at = 12 + n * 16
        for (i, t) in dir.enumerated() { w32(t.tag); w32(t.sum); w32(at); w32(t.orig); at += (bodies[i].count + 3) / 4 * 4 }
        for body in bodies { out += body; out += [UInt8](repeating: 0, count: (4 - body.count % 4) % 4) }
        return Data(out)
    }

    // MARK: ISO discs

    /// True when sector 16 carries the ISO 9660 mark.
    static func isISO(_ url: URL) -> Bool {
        guard let h = try? FileHandle(forReadingFrom: url) else { return false }
        defer { try? h.close() }
        guard (try? h.seek(toOffset: 32769)) != nil, let d = try? h.read(upToCount: 5) else { return false }
        return d == Data("CD001".utf8)
    }

    /// The files on an ISO 9660 disc, each openable on its own page. Reads only the parts it needs.
    static func isoEntries(_ url: URL, most: Int = 500) -> [FileReaders.ArchiveEntry]? {
        guard let h = try? FileHandle(forReadingFrom: url) else { return nil }
        let total = (try? h.seekToEnd()).map { Int($0) } ?? 0
        try? h.close()
        func read(_ off: Int, _ len: Int) -> [UInt8]? {
            guard off >= 0, len > 0, off + len <= total, let fh = try? FileHandle(forReadingFrom: url) else { return nil }
            defer { try? fh.close() }
            guard (try? fh.seek(toOffset: UInt64(off))) != nil, let d = try? fh.read(upToCount: len), d.count == len else { return nil }
            return [UInt8](d)
        }
        func le32(_ b: [UInt8], _ i: Int) -> Int { Int(b[i]) | Int(b[i + 1]) << 8 | Int(b[i + 2]) << 16 | Int(b[i + 3]) << 24 }
        let S = 2048
        guard let pvd = read(16 * S, S), Array(pvd[1..<6]) == Array("CD001".utf8) else { return nil }
        var out: [FileReaders.ArchiveEntry] = [], seen = Set<Int>()
        func walk(_ lba: Int, _ size: Int, _ prefix: String, _ depth: Int) {
            guard depth <= 8, size > 0, size <= 4_000_000, seen.insert(lba).inserted, let dir = read(lba * S, size) else { return }
            var i = 0
            while i < dir.count, out.count < most {
                let len = Int(dir[i])
                if len == 0 { i = (i / S + 1) * S; continue }
                guard i + 33 <= dir.count else { break }
                let at = le32(dir, i + 2), sz = le32(dir, i + 10), isDir = dir[i + 25] & 2 != 0, nl = Int(dir[i + 32])
                guard i + 33 + nl <= dir.count else { break }
                let rawName = Array(dir[(i + 33)..<(i + 33 + nl)])
                if nl == 1, rawName[0] <= 1 { i += len; continue }
                var name = String(decoding: rawName, as: UTF8.self)
                if let semi = name.firstIndex(of: ";") { name = String(name[..<semi]) }
                if name.hasSuffix(".") { name.removeLast() }
                if isDir { walk(at, sz, prefix + name + "/", depth + 1) }
                else {
                    let off = at * S, count = sz
                    out.append(FileReaders.ArchiveEntry(name: prefix + name, size: count, data: { count <= 200_000_000 ? read(off, count).map { Data($0) } : nil }))
                }
                i += len
            }
        }
        walk(le32(pvd, 158), le32(pvd, 166), "", 0)
        return out
    }
}

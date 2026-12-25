import Foundation

/// The first half of "what is this": what a file really is, from its own bytes. A name can be wrong or missing ("scan.jpg" that is a PDF, a Word
/// file called .zip, a voice note called .mp4), so it only decides when the bytes say nothing. Pure, the same steps on Android; docs/UNDERSTAND.md
/// has the table.
enum RealType: String, CaseIterable, Codable, Sendable {
    case photo, gif, video, audio, pdf, word, sheet, slides, text, web, link, contact, event, email, book, zip, other

    enum State: String, Sendable { case fine, empty, damaged, locked }
    struct Found: Equatable, Sendable { var type: RealType; var ext: String; var state: State = .fine }

    /// Reads a stretch of the file; an empty answer past the end.
    typealias Read = (_ from: Int, _ count: Int) -> [UInt8]

    static func of(_ url: URL) -> Found {
        guard let h = try? FileHandle(forReadingFrom: url) else { return named(url.pathExtension.lowercased()) }
        defer { try? h.close() }
        let size = Int((try? h.seekToEnd()) ?? 0)
        return of(size: size, ext: url.pathExtension.lowercased()) { from, count in
            guard from >= 0, from < size, (try? h.seek(toOffset: UInt64(from))) != nil, let d = try? h.read(upToCount: count) else { return [] }
            return [UInt8](d)
        }
    }
    static func of(_ data: Data, ext: String) -> Found {
        of(size: data.count, ext: ext.lowercased()) { from, count in
            guard from >= 0, from < data.count else { return [] }
            let a = data.startIndex + from; return [UInt8](data[a..<min(data.endIndex, a + count)])
        }
    }

    static func of(size: Int, ext: String, read: @escaping Read) -> Found {
        if size == 0 { var f = named(ext); f.state = .empty; return f }
        let b = read(0, 4096)
        func word(_ i: Int, _ n: Int) -> String { b.count >= i + n ? String(decoding: b[i..<(i + n)], as: UTF8.self) : "" }
        func has(_ s: String, within n: Int = 4096) -> Bool { find(Array(s.utf8), in: b.prefix(n)) != nil }
        let tail = { read(max(0, size - 66_000), 66_000) }

        // Pictures
        if b.starts(with: [0xFF, 0xD8, 0xFF]) { return Found(type: .photo, ext: "jpg", state: wholeJPEG(size, read) ? .fine : .damaged) }
        if b.starts(with: [0x89, 0x50, 0x4E, 0x47]) { return Found(type: .photo, ext: "png", state: find(Array("IDAT".utf8), in: read(0, 200_000)[...]) == nil ? .damaged : .fine) }
        if word(0, 4) == "GIF8" { return Found(type: frames(size, read) > 1 ? .gif : .photo, ext: "gif") }
        if word(0, 4) == "RIFF" {
            switch word(8, 4) {
            case "WEBP": return Found(type: .photo, ext: "webp")
            case "WAVE": return Found(type: .audio, ext: "wav")
            case "AVI ": return Found(type: .video, ext: "avi")
            default: break
            }
        }
        if b.starts(with: [0x49, 0x49, 0x2A, 0]) || b.starts(with: [0x4D, 0x4D, 0, 0x2A]) { return Found(type: .photo, ext: ["dng", "cr2", "nef", "arw", "raf", "orf"].contains(ext) ? ext : "tiff") }
        if word(0, 2) == "BM", b.count > 30, b[6] == 0, b[7] == 0, b[8] == 0, b[9] == 0 { return Found(type: .photo, ext: "bmp") }
        if word(0, 4) == "8BPS" { return Found(type: .photo, ext: "psd") }

        // Films and sound
        if word(4, 4) == "ftyp" { return film(brand: word(8, 4), size, ext, read) }
        if ["moov", "mdat", "wide", "free", "skip"].contains(word(4, 4)) { return film(brand: "qt  ", size, ext, read) }
        if b.starts(with: [0x1A, 0x45, 0xDF, 0xA3]) {
            let webm = has("webm", within: 80)
            return Found(type: ["mka", "weba"].contains(ext) ? .audio : .video, ext: webm ? "webm" : "mkv")
        }
        if b.starts(with: [0, 0, 1, 0xBA]) { return Found(type: .video, ext: ["vob", "mpg", "mpeg", "dat", "mod"].contains(ext) ? ext : "mpg") }
        if b.starts(with: [0, 0, 1, 0xB3]) { return Found(type: .video, ext: "mpg") }
        if b.count > 400, b[0] == 0x47, b[188] == 0x47, b[376] == 0x47 { return Found(type: .video, ext: "ts") }
        if b.count > 400, b[4] == 0x47, b[196] == 0x47, b[388] == 0x47 { return Found(type: .video, ext: "mts") }
        if word(0, 3) == "FLV" { return Found(type: .video, ext: "flv") }
        if b.starts(with: [0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11]) {
            // A Windows Media box: with a picture stream in it (the video stream's own id) it's a film, without it's sound.
            let video: [UInt8] = [0xC0, 0xEF, 0x19, 0xBC, 0x4D, 0x5B, 0xCF, 0x11]
            let film = find(video, in: read(0, 16_000)[...]) != nil
            return Found(type: film ? .video : .audio, ext: film ? "wmv" : "wma")
        }
        if word(0, 4) == ".RMF" { return Found(type: .video, ext: "rm") }
        if word(0, 4) == "OggS" { return Found(type: has("theora", within: 200) ? .video : .audio, ext: has("OpusHead", within: 200) ? "opus" : has("theora", within: 200) ? "ogv" : "ogg") }
        if word(0, 4) == "fLaC" { return Found(type: .audio, ext: "flac") }
        if word(0, 4) == "FORM", word(8, 3) == "AIF" { return Found(type: .audio, ext: "aiff") }
        if word(0, 4) == "caff" { return Found(type: .audio, ext: "caf") }
        if word(0, 5) == "#!AMR" { return Found(type: .audio, ext: "amr") }
        if word(0, 4) == "MThd" { return Found(type: .audio, ext: "mid") }
        if word(0, 3) == "ID3" { return Found(type: .audio, ext: "mp3") }
        if b.count > 3, b[0] == 0xFF, b[1] & 0xF6 == 0xF0 { return Found(type: .audio, ext: "aac") }
        if b.count > 3, b[0] == 0xFF, b[1] & 0xE0 == 0xE0, b[1] & 0x06 != 0, b[2] & 0xF0 != 0xF0, b[2] & 0x0C != 0x0C { return Found(type: .audio, ext: "mp3") }

        // Papers
        // A ZIP's mark is its first bytes; a PDF kept whole inside one must not make the box a PDF (24 Dec, the clean set).
        if b.starts(with: [0x50, 0x4B, 3, 4]) || b.starts(with: [0x50, 0x4B, 5, 6]) { return box(b, ext, tail()) }
        if let at = find(Array("%PDF-".utf8), in: b.prefix(1024)), at < 1024 {
            let end = tail()
            if find(Array("/Encrypt".utf8), in: end[...]) != nil { return Found(type: .pdf, ext: "pdf", state: .locked) }
            return Found(type: .pdf, ext: "pdf", state: find(Array("startxref".utf8), in: end[...]) == nil && find(Array("%%EOF".utf8), in: end[...]) == nil ? .damaged : .fine)
        }
        if b.starts(with: [0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1]) { return oldOffice(ext, size, read) }
        if b.starts(with: [0x1F, 0x8B]) { return Found(type: .zip, ext: "gz") }
        if word(0, 3) == "BZh" { return Found(type: .zip, ext: "bz2") }
        if b.starts(with: [0xFD, 0x37, 0x7A, 0x58, 0x5A]) { return Found(type: .zip, ext: "xz") }
        if b.starts(with: [0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C]) { return Found(type: .zip, ext: ext == "cb7" ? "cb7" : "7z") }
        if word(0, 4) == "Rar!" { return Found(type: .zip, ext: ext == "cbr" ? "cbr" : "rar") }
        if b.count > 262, word(257, 5) == "ustar" { return Found(type: .zip, ext: "tar") }
        if word(60, 8) == "BOOKMOBI" { return Found(type: .book, ext: ["azw", "azw3", "prc"].contains(ext) ? ext : "mobi") }
        if word(0, 4) == "ITSF" { return Found(type: .book, ext: "chm") }
        if word(0, 5) == "{\\rtf" { return Found(type: .word, ext: "rtf") }
        if word(0, 8) == "bplist00" { return has("http") ? Found(type: .link, ext: "webloc") : Found(type: .other, ext: ext) }

        // Words
        if let t = words(b, whole: size <= b.count) { return written(t, ext) }
        // Bytes that say nothing: the name is all there is. A name that promises a kind these bytes would have shown is wrong, and it isn't believed.
        let f = named(ext)
        let shows: Set<RealType> = [.photo, .gif, .pdf, .zip, .word, .sheet, .slides, .book, .text, .web, .link, .contact, .event, .email]
        return shows.contains(f.type) ? Found(type: known.contains(ext) ? f.type : .other, ext: ext, state: known.contains(ext) ? .damaged : .fine) : f
    }

    // MARK: what a name promises

    private static let known: Set<String> = ["jpg", "jpeg", "png", "heic", "heif", "gif", "webp", "pdf", "zip", "docx", "xlsx", "pptx", "epub"]
    static let byName: [(RealType, String)] = [
        (.photo, "jpg jpeg jpe png heic heif webp tif tiff bmp avif dng cr2 cr3 nef arw raf orf rw2 psd svg ico jp2 jfif"), (.gif, "gif apng"),
        (.video, "mp4 mov m4v 3gp 3g2 avi wmv asf mkv webm vob mpg mpeg m2v ts mts m2ts flv f4v rm rmvb ogv divx mod tod dv mxf"),
        (.audio, "mp3 m4a m4b aac wav aif aiff aifc caf flac ogg oga opus amr wma mid midi mka weba ape wv au"), (.pdf, "pdf"),
        (.word, "doc docx docm dot dotx rtf rtfd odt pages wpd wps"), (.sheet, "xls xlsx xlsm xlsb ods numbers csv tsv"), (.slides, "ppt pptx pps ppsx odp key"),
        (.text, "txt md log json xml yaml yml ini conf srt vtt tex swift py js c h cpp java kt css sql sh"), (.web, "html htm xhtml mht mhtml"), (.link, "webloc url fileloc desktop"),
        (.contact, "vcf vcard"), (.event, "ics ical vcs"), (.email, "eml msg emlx mbox"), (.book, "epub mobi azw azw3 fb2 chm prc djvu"), (.zip, "zip rar 7z tar gz tgz bz2 tbz xz txz zipx cbz cbr cb7 lz4 zst iso apk")]
    private static let table: [String: RealType] = Dictionary(byName.flatMap { t, s in s.split(separator: " ").map { (String($0), t) } }, uniquingKeysWith: { a, _ in a })
    static func named(_ ext: String) -> Found { Found(type: table[ext] ?? .other, ext: ext) }

    // MARK: inside the boxes

    /// MP4 and its family: the same box holds films, songs, HEIC pictures. The tracks inside say which.
    private static func film(brand: String, _ size: Int, _ ext: String, _ read: @escaping Read) -> Found {
        if ["heic", "heix", "hevc", "heim", "heis", "mif1", "msf1"].contains(brand) { return Found(type: .photo, ext: "heic") }
        if brand.hasPrefix("avi") { return Found(type: .photo, ext: "avif") }
        if brand == "crx " { return Found(type: .photo, ext: "cr3") }
        let song = brand.hasPrefix("M4A") || brand.hasPrefix("M4B")
        var at = 0, moov: [UInt8]?, steps = 0
        while at + 8 <= size, steps < 400 {
            steps += 1
            let h = read(at, 16); guard h.count >= 8 else { break }
            var n = h[0..<4].reduce(0) { ($0 << 8) | Int($1) }
            if n == 1, h.count == 16 { n = h[8..<16].reduce(0) { (($0 & 0x7F_FFFF_FFFF_FFFF) << 8) | Int($1) } & Int.max } else if n == 0 { n = size - at }
            let name = String(decoding: h[4..<8], as: UTF8.self)
            guard n >= 8 else { break }
            if name == "moov" { if at + n <= size { moov = read(at, min(n, 3_000_000)) }; break }
            at += n
        }
        let plain = brand == "qt  " ? "mov" : brand.hasPrefix("3g") ? "3gp" : ext == "m4v" ? "m4v" : "mp4"
        guard let m = moov else { return Found(type: song ? .audio : .video, ext: song ? "m4a" : plain, state: .damaged) }
        let picture = find(Array("vide".utf8), in: m[...], after: "hdlr") != nil
        let sound = find(Array("soun".utf8), in: m[...], after: "hdlr") != nil
        // A song's cover is kept as a picture, not as a film track, so a track that is really a film decides.
        return !picture && (sound || song) ? Found(type: .audio, ext: "m4a") : Found(type: .video, ext: plain)
    }

    /// A ZIP box is also what Word, Excel, PowerPoint, Pages and e-books are made of: the names inside say which.
    private static func box(_ b: [UInt8], _ ext: String, _ tail: [UInt8]) -> Found {
        let names = tail + b
        func has(_ s: String) -> Bool { find(Array(s.utf8), in: names[...]) != nil }
        let whole = find([0x50, 0x4B, 5, 6], in: tail[...]) != nil
        var f: Found
        // The box's own list of contents, when its end is here: judged by the names at its top, never by a file kept inside it (25 Dec, a zip of
        // Word papers was called a Word file).
        var list: [String] = []
        // Only the outer box's own list: it sits just before the last end record, whose size field says how long it is.
        var i = tail.count, stop = 0
        if let e = (0..<max(0, tail.count - 21)).reversed().first(where: { tail[$0] == 0x50 && tail[$0 + 1] == 0x4B && tail[$0 + 2] == 5 && tail[$0 + 3] == 6 }) {
            let size = Int(tail[e + 12]) | Int(tail[e + 13]) << 8 | Int(tail[e + 14]) << 16 | Int(tail[e + 15]) << 24
            if size <= e { i = e - size; stop = e }
        }
        while i + 46 <= stop {
            if tail[i] == 0x50, tail[i + 1] == 0x4B, tail[i + 2] == 1, tail[i + 3] == 2 {
                let n = Int(tail[i + 28]) | Int(tail[i + 29]) << 8, e = Int(tail[i + 30]) | Int(tail[i + 31]) << 8, c = Int(tail[i + 32]) | Int(tail[i + 33]) << 8
                if i + 46 + n <= tail.count { list.append(String(decoding: tail[(i + 46)..<(i + 46 + n)], as: UTF8.self)) }
                i += 46 + n + e + c
            } else { i += 1 }
        }
        if whole, !list.isEmpty {
            func top(_ p: String) -> Bool { list.contains { $0.hasPrefix(p) } }
            let office = list.contains("[Content_Types].xml") || (top("_rels/") && (top("word/") || top("xl/") || top("ppt/")))
            if office, top("word/") { f = Found(type: .word, ext: "docx") } else if office, top("xl/") { f = Found(type: .sheet, ext: "xlsx") } else if office, top("ppt/") { f = Found(type: .slides, ext: "pptx") }
            else if list.contains("META-INF/container.xml"), list.contains("mimetype") { f = Found(type: .book, ext: "epub") }
            else if list.contains("mimetype"), list.contains("content.xml"), has("opendocument.text") { f = Found(type: .word, ext: "odt") }
            else if list.contains("mimetype"), list.contains("content.xml"), has("opendocument.spreadsheet") { f = Found(type: .sheet, ext: "ods") }
            else if list.contains("mimetype"), list.contains("content.xml"), has("opendocument.presentation") { f = Found(type: .slides, ext: "odp") }
            else if list.contains("Index/Document.iwa") || list.contains("index.apxl") || top("Index/") { f = named(["pages", "numbers", "key"].contains(ext) ? ext : "pages") }
            else if list.contains("AndroidManifest.xml") { f = Found(type: .zip, ext: "apk") }
            else { f = Found(type: .zip, ext: ["cbz", "zipx"].contains(ext) ? ext : "zip") }
            if b.count > 7, b[6] & 1 == 1 { f.state = .locked }
            return f
        }
        if has("word/") { f = Found(type: .word, ext: "docx") } else if has("xl/") { f = Found(type: .sheet, ext: "xlsx") } else if has("ppt/") { f = Found(type: .slides, ext: "pptx") }
        else if has("application/epub") || has("META-INF/container.xml") { f = Found(type: .book, ext: "epub") }
        else if has("opendocument.text") { f = Found(type: .word, ext: "odt") } else if has("opendocument.spreadsheet") { f = Found(type: .sheet, ext: "ods") } else if has("opendocument.presentation") { f = Found(type: .slides, ext: "odp") }
        else if has("Index/Document.iwa") || has("index.apxl") { f = named(["pages", "numbers", "key"].contains(ext) ? ext : "pages") }
        else if has("AndroidManifest.xml") { f = Found(type: .zip, ext: "apk") }
        else if ["docx", "xlsx", "pptx", "epub", "pages", "numbers", "key", "odt", "ods", "odp"].contains(ext), !whole { f = named(ext) }      // cut off before its list of contents: the name is believed
        else { f = Found(type: .zip, ext: ["cbz", "zipx"].contains(ext) ? ext : "zip") }
        if !whole { f.state = .damaged } else if b.count > 7, b[6] & 1 == 1 { f.state = .locked }
        return f
    }

    /// The Office files of before 2007. A locked new one is kept in the same old box.
    private static func oldOffice(_ ext: String, _ size: Int, _ read: @escaping Read) -> Found {
        // The names of its parts are written two bytes a letter; they sit in one of its blocks, wherever that is.
        func wide(_ s: String) -> [UInt8] { s.utf8.flatMap { [$0, 0] } }
        let all = read(0, min(size, 4_000_000)) + (size > 4_000_000 ? read(size - 1_000_000, 1_000_000) : [])
        if find(wide("EncryptedPackage"), in: all[...]) != nil { let f = named(ext); return Found(type: [.word, .sheet, .slides].contains(f.type) ? f.type : .word, ext: ext, state: .locked) }
        if find(wide("WordDocument"), in: all[...]) != nil { return Found(type: .word, ext: "doc") }
        if find(wide("PowerPoint Document"), in: all[...]) != nil { return Found(type: .slides, ext: "ppt") }
        if find(wide("Workbook"), in: all[...]) != nil || find(wide("Book"), in: all[...]) != nil { return Found(type: .sheet, ext: "xls") }
        if find(wide("__substg"), in: all[...]) != nil { return Found(type: .email, ext: "msg") }
        return named(ext)
    }

    // MARK: words

    /// The start of the file as words, or nil when it isn't writing.
    private static func words(_ b: [UInt8], whole: Bool) -> String? {
        if b.starts(with: [0xFF, 0xFE]) || b.starts(with: [0xFE, 0xFF]) {
            let little = b[0] == 0xFF; var u: [UInt16] = []; var i = 2
            while i + 1 < b.count { let x = UInt16(b[i]), y = UInt16(b[i + 1]); u.append(little ? (y << 8) | x : (x << 8) | y); i += 2 }
            return String(decoding: u, as: UTF16.self)
        }
        let odd = b.filter { $0 < 9 || ($0 > 13 && $0 < 32 && $0 != 27) }.count
        guard odd == 0 else { return nil }
        // The last letter can be cut in two where the reading stopped.
        for cut in 0...(whole ? 0 : 3) { if let s = String(bytes: b.dropLast(cut), encoding: .utf8) { return s } }
        // An older single-byte text: mostly plain letters.
        let plain = b.filter { ($0 >= 32 && $0 < 127) || $0 == 10 || $0 == 13 || $0 == 9 }.count
        return plain * 10 >= b.count * 8 ? String(bytes: b, encoding: .isoLatin1) : nil
    }

    private static func written(_ t0: String, _ ext: String) -> Found {
        let t = t0.trimmingCharacters(in: .whitespacesAndNewlines.union(CharacterSet(charactersIn: "\u{FEFF}"))), low = t.prefix(3000).lowercased()
        if low.hasPrefix("begin:vcard") { return Found(type: .contact, ext: "vcf") }
        if low.hasPrefix("begin:vcalendar") { return Found(type: .event, ext: "ics") }
        if low.contains("<svg") && (low.hasPrefix("<svg") || low.hasPrefix("<?xml") || low.hasPrefix("<!--")) { return Found(type: .photo, ext: "svg") }
        if low.hasPrefix("<!doctype html") || low.hasPrefix("<html") || (low.hasPrefix("<") && low.contains("<body")) { return Found(type: .web, ext: "html") }
        if low.contains("<plist"), low.contains("<key>url</key>") { return Found(type: .link, ext: "webloc") }
        if low.hasPrefix("[internetshortcut]") { return Found(type: .link, ext: "url") }
        if low.contains("<fictionbook") { return Found(type: .book, ext: "fb2") }
        let head = low.split(separator: "\n", omittingEmptySubsequences: false).prefix(30).prefix { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        if ext == "eml" || Set(["from:", "to:", "subject:", "date:", "mime-version:", "received:"].filter { k in head.contains { $0.hasPrefix(k) } }).count >= 3 { return Found(type: .email, ext: "eml") }
        if let s = columns(t), !["json", "xml", "md", "srt", "vtt", "log"].contains(ext) { return Found(type: .sheet, ext: s == "\t" ? "tsv" : "csv") }
        let f = named(ext)
        // The name may say more than "words" (a script, a page of notes); it may not say it's a photo.
        return f.type == .text ? f : [.sheet, .contact, .event, .email, .link, .web].contains(f.type) && ext != "xls" && ext != "xlsx" ? f : Found(type: .text, ext: "txt")
    }

    /// Rows with the same number of commas, tabs or semicolons in each: a table.
    private static func columns(_ t: String) -> Character? {
        let rows = t.split(whereSeparator: \.isNewline).prefix(12)
        guard rows.count >= 3, !t.hasPrefix("{"), !t.hasPrefix("[") else { return nil }
        for c in ["\t", ",", ";"] as [Character] {
            let n = rows.map { r in r.filter { $0 == c }.count }
            // Commas also stand in sentences: there every row needs the same number, and short cells.
            if let f = n.first, f >= 1, n.allSatisfy({ $0 == f }), c == "\t" || rows.allSatisfy({ r in r.split(separator: c).allSatisfy { $0.count < 40 } && !r.hasSuffix(".") }), f >= 2 || c == "\t" || rows.contains(where: { $0.contains(where: \.isNumber) }) { return c }
        }
        return nil
    }

    // MARK: small helpers

    private static func find(_ needle: [UInt8], in hay: ArraySlice<UInt8>, after mark: String? = nil) -> Int? {
        guard let first = needle.first, hay.count >= needle.count else { return nil }
        return hay.withUnsafeBufferPointer { h -> Int? in
            let end = h.count - needle.count; var i = 0
            while i <= end {
                if h[i] == first {
                    var k = 1; while k < needle.count, h[i + k] == needle[k] { k += 1 }
                    if k == needle.count {
                        guard let mark else { return i }
                        // Only where the box called `mark` says it: twelve bytes after its name.
                        let m = Array(mark.utf8); if i >= 12, (0..<4).allSatisfy({ h[i - 12 + $0] == m[$0] }) { return i }
                    }
                }
                i += 1
            }
            return nil
        }
    }

    /// Walks a JPEG's parts to the picture itself; a file cut off before it has nothing to show.
    private static func wholeJPEG(_ size: Int, _ read: Read) -> Bool {
        var at = 2, steps = 0
        while at + 4 <= size, steps < 200 {
            steps += 1
            let h = read(at, 4); guard h.count == 4, h[0] == 0xFF else { return at > 2 }
            if h[1] == 0xDA { return at + 200 < size }
            if h[1] == 0xFF || (0xD0...0xD8).contains(h[1]) { at += h[1] == 0xFF ? 1 : 2; continue }
            at += 2 + (Int(h[2]) << 8) + Int(h[3])
        }
        return false
    }

    /// How many pictures a GIF holds (counting stops at two).
    private static func frames(_ size: Int, _ read: Read) -> Int {
        let b = read(0, min(size, 6_000_000)); guard b.count > 13 else { return 0 }
        var i = 13, n = 0
        if b[10] & 0x80 != 0 { i += 3 << (Int(b[10] & 7) + 1) }
        func skip() { while i < b.count, b[i] != 0 { i += Int(b[i]) + 1 }; i += 1 }
        while i < b.count, n < 2 {
            if b[i] == 0x21 { i += 2; skip() }
            else if b[i] == 0x2C { n += 1; guard i + 9 < b.count else { break }; let f = b[i + 9]; i += 10; if f & 0x80 != 0 { i += 3 << (Int(f & 7) + 1) }; i += 1; skip() }
            else { break }
        }
        return n
    }
}

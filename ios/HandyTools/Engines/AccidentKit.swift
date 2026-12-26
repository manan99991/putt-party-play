import Foundation
import UIKit
import PDFKit
import CoreText
import Vision

/// Car Accident Kit (11 Dec): the calm checklist for the minutes after a crash, the other driver's details read
/// straight from their licence (the barcode on the back holds them exactly) and insurance card, photos of the scene,
/// where and when — and one PDF report to send to the insurer. Everything stays on the phone.
enum AccidentKit {

    struct Driver: Equatable, Codable {
        var name = ""
        var licence = ""
        var state = ""
        var address = ""
        var birth = ""
        var phone = ""
        var insurer = ""
        var policy = ""
        var plate = ""
        var car = ""
        var damage: Set<Spot>?
        var isEmpty: Bool { [name, licence, address, insurer, policy, plate, phone, car].allSatisfy { $0.isEmpty } && damage == nil }
        var all: String { [name, licence, state, address, birth, phone, insurer, policy, plate, car, AccidentKit.spots(damage)].joined(separator: "\u{1}") }
    }

    // MARK: licence barcode (AAMVA, on the back of every US and Canadian licence)

    /// The fields from a licence's PDF417 barcode text.
    static func licence(fromBarcode raw: String) -> Driver? {
        guard raw.contains("ANSI") || raw.contains("AAMVA") || raw.contains("DAQ") else { return nil }
        var f: [String: String] = [:]
        // Fields are lines that start with a three-letter code; the first one can follow the "DL" subfile marker.
        for var line in raw.components(separatedBy: CharacterSet(charactersIn: "\n\r\u{1E}\u{1D}")) {
            if let r = line.range(of: "DLDAQ") { line = String(line[line.index(r.lowerBound, offsetBy: 2)...]) }
            guard line.count > 3 else { continue }
            let code = String(line.prefix(3)), value = String(line.dropFirst(3)).trimmingCharacters(in: .whitespaces)
            if code.allSatisfy({ $0.isUppercase || $0.isNumber }), f[code] == nil { f[code] = value }
        }
        var d = Driver()
        let first = f["DAC"] ?? f["DCT"] ?? "", last = f["DCS"] ?? f["DAB"] ?? ""
        d.name = [first, f["DAD"] ?? "", last].filter { !$0.isEmpty && $0 != "NONE" }.map { $0.capitalized }.joined(separator: " ")
        if d.name.isEmpty, let full = f["DAA"] { d.name = full.replacingOccurrences(of: ",", with: " ").capitalized }
        d.licence = f["DAQ"] ?? ""
        d.state = f["DAJ"] ?? ""
        var parts: [String] = []
        if let street = f["DAG"], !street.isEmpty { parts.append(titleCase(street)) }
        if let city = f["DAI"], !city.isEmpty { parts.append(titleCase(city)) }
        if let st = f["DAJ"], !st.isEmpty { parts.append(st) }
        if let zip = f["DAK"], !zip.isEmpty { parts.append(String(zip.prefix(5))) }
        d.address = parts.joined(separator: ", ")
        if let b = f["DBB"], b.count == 8 { d.birth = "\(b.prefix(2))/\(b.dropFirst(2).prefix(2))/\(b.suffix(4))" }
        return d.licence.isEmpty && d.name.isEmpty ? nil : d
    }

    /// Reads a PDF417 barcode from a photo of the back of a licence.
    static func barcode(in image: UIImage) async -> String? {
        guard let cg = image.normalizedUp().cgImage else { return nil }
        nonisolated(unsafe) let cgSafe = cg
        return await OffPool.run {
            // The older reader too, as the QR tools do: where the newest one can't start, it said "nothing there".
            for revision in [VNDetectBarcodesRequest.currentRevision, VNDetectBarcodesRequestRevision1] {
                let req = VNDetectBarcodesRequest()
                req.revision = revision; req.symbologies = [.pdf417]
                try? VNImageRequestHandler(cgImage: cgSafe, options: [:]).look([req])
                if let v = req.results?.compactMap(\.payloadStringValue).first(where: { !$0.isEmpty }) { return v }
            }
            return nil
        }
    }

    // MARK: insurance card and plate (text)

    static let insurers = ["State Farm", "GEICO", "Progressive", "Allstate", "USAA", "Liberty Mutual", "Farmers", "Nationwide",
                           "American Family", "Travelers", "Erie", "Auto-Owners", "The Hartford", "Mercury", "Safeco", "Esurance",
                           "Root", "Kemper", "MetLife", "Country Financial", "Shelter", "Infinity", "Direct Auto", "The General", "Dairyland"]

    static func insurance(fromText text: String) -> (insurer: String, policy: String) {
        let low = text.lowercased()
        // Whole words: "Erie" must not match "series", nor "Root" "rooted".
        let insurer = insurers.first { low.range(of: "\\b" + NSRegularExpression.escapedPattern(for: $0.lowercased()) + "\\b", options: .regularExpression) != nil } ?? ""
        var policy = ""
        let p = #"(?i)\bpolicy\s*(?:no\.?|number|num|#)?\s*[:#]?\s*([A-Z0-9][A-Z0-9\- ]{4,22}[A-Z0-9])"#
        if let re = try? NSRegularExpression(pattern: p), let m = re.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
           let r = Range(m.range(at: 1), in: text) {
            let v = String(text[r]).components(separatedBy: CharacterSet(charactersIn: "\n")).first ?? ""
            if v.contains(where: \.isNumber) { policy = v.trimmingCharacters(in: .whitespaces) }
        }
        return (insurer, policy)
    }

    /// A plate on a photo of the back of a car: the first line that is 5–8 letters and numbers once its spaces are
    /// taken out ("BK7 4421"), with both letters and numbers in it.
    static func plate(fromText text: String) -> String {
        for line in text.uppercased().components(separatedBy: .newlines) {
            let joined = line.filter { $0.isLetter || $0.isNumber }
            guard line.split(separator: " ").count <= 3, (5...8).contains(joined.count),
                  joined.contains(where: \.isNumber), joined.contains(where: \.isLetter) else { continue }
            return joined
        }
        return ""
    }

    // MARK: the report

    struct Report {
        var when = Date()
        var place = ""
        var mine = Driver()
        var other = Driver()
        var witness = ""
        var notes = ""
        var injuries = false
        var police = ""
        var photos: [UIImage] = []
        /// The third car and any more.
        var others: [Driver] = []
        var sketch: UIImage?
        /// Something worth keeping or sending has been put in.
        var isEmpty: Bool { other.isEmpty && photos.isEmpty && witness.isEmpty && notes.isEmpty && police.isEmpty && !injuries && sketch == nil && mine.damage == nil && others.allSatisfy(\.isEmpty) }
    }

    /// The report that came out: where it is, how many photos couldn't be put in, and whether it holds photos at all.
    struct Made: Equatable { let url: URL; let photos: Int; let leftOut: Int; var withoutPhotos = false }
    enum Problem: Error, Equatable {
        case noSpace, cantWrite
        var words: String {
            switch self {
            case .noSpace: return "There isn't enough free space on your phone for the report. Everything you entered is kept. Free some space and try again, or send the details as text now."
            case .cantWrite: return "The report couldn't be written just now. Everything you entered is kept. Try again, or send the details as text now."
            }
        }
    }
    typealias Writer = (UIGraphicsPDFRenderer, URL, (UIGraphicsPDFRendererContext) -> Void) throws -> Void

    /// Writes the report and reads it back. When there isn't room for it, the photos are made smaller, and then left out, before giving
    /// up: a report with the facts beats none at the side of a road.
    static func write(_ r: Report, to folder: URL = FileManager.default.temporaryDirectory, writer: Writer = { try $0.writePDF(to: $1, withActions: $2) }) -> Result<Made, Problem> {
        var day = Date.ISO8601FormatStyle(timeZone: .current); day = day.year().month().day()
        let url = folder.appendingPathComponent("Accident report \(r.when.formatted(day)).pdf")
        var last = Problem.cantWrite
        for side in [2000, 1200, 700, 0] as [CGFloat] {
            if side == 0, r.photos.isEmpty { break }
            // Kept as JPEG in the PDF, one at a time, so twenty photos don't fill the memory or the phone.
            let photos: [Data] = side == 0 ? [] : r.photos.compactMap { p in autoreleasepool { p.size.width >= 1 && p.size.height >= 1 ? p.resized(maxDimension: side).jpegData(compressionQuality: side > 1500 ? 0.8 : 0.65) : nil } }
            do {
                try? FileManager.default.removeItem(at: url)
                var pages = 0
                try writer(UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 612, height: 792)), url) { pages = draw(r, photos, $0) }
                guard let made = Guarded.pdf(url: url), made.pageCount == pages, pages > 0 else { last = .cantWrite; continue }
                return .success(Made(url: url, photos: photos.count, leftOut: r.photos.count - photos.count, withoutPhotos: side == 0))
            } catch {
                let e = error as NSError, under = e.userInfo[NSUnderlyingErrorKey] as? NSError
                last = [e, under].contains { ($0?.domain == NSCocoaErrorDomain && $0?.code == NSFileWriteOutOfSpaceError) || ($0?.domain == NSPOSIXErrorDomain && $0?.code == Int(ENOSPC)) } ? .noSpace : .cantWrite
            }
        }
        try? FileManager.default.removeItem(at: url)
        return .failure(last)
    }

    static func pdf(_ r: Report) -> Data {
        guard case .success(let m) = write(r, to: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString).madeFolder()) else { return Data() }
        return (try? Data(contentsOf: m.url)) ?? Data()
    }

    /// The facts, as "label: value", in the order an insurer asks for them. The PDF and the text say the same.
    static func facts(_ r: Report) -> [(heading: String?, lines: [String])] {
        func driver(_ title: String, _ d: Driver) -> (String?, [String]) {
            (L(title), [("Name", d.name), ("Phone", d.phone), ("Licence", [d.licence, d.state].filter { !$0.isEmpty }.joined(separator: " · ")), ("Address", d.address),
                        ("Insurer", d.insurer), ("Policy", d.policy), ("Plate", d.plate), ("Car", d.car), ("Damage", spots(d.damage))].filter { !$0.1.isEmpty }.map { L($0.0) + ": " + $0.1 })
        }
        var out: [(String?, [String])] = []
        if !r.other.isEmpty { out.append(driver("Other driver", r.other)) }
        for d in r.others where !d.isEmpty { out.append(driver("Another driver", d)) }
        if !r.mine.isEmpty { out.append(driver("Me", r.mine)) }
        var more = [L("Injuries") + ": " + L(r.injuries ? "Yes" : "None reported")]
        if !r.police.isEmpty { more.append(L("Police report number") + ": " + r.police) }
        if !r.witness.isEmpty { more.append(L("Witness") + ": " + r.witness) }
        out.append((nil, more))
        if !r.notes.isEmpty { out.append((L("What happened"), [r.notes])) }
        return out
    }
    static func whenWhere(_ r: Report) -> String { r.when.formatted(Date.FormatStyle(date: .complete, time: .shortened, locale: Localizer.shared.locale)) + (r.place.isEmpty ? "" : " · " + r.place) }
    /// The same report as a message, for when a file can't be made or sent.
    static func text(_ r: Report) -> String {
        ([L("Accident report"), whenWhere(r)] + facts(r).map { f in ([f.heading].compactMap { $0 } + f.lines).joined(separator: "\n") }).joined(separator: "\n\n")
    }

    /// The facts first, on as many pages as they need, then the photos, two to a page. Returns how many pages it drew.
    private static func draw(_ r: Report, _ photos: [Data], _ ctx: UIGraphicsPDFRendererContext) -> Int {
        var pages = 1, y: CGFloat = 48
        ctx.beginPage()
        func text(_ s: String, _ size: CGFloat, _ w: UIFont.Weight = .regular, color: UIColor = .black) {
            let style = NSMutableParagraphStyle(); style.lineBreakMode = .byWordWrapping
            let whole = NSAttributedString(string: s, attributes: [.font: UIFont.systemFont(ofSize: size, weight: w), .foregroundColor: color, .paragraphStyle: style])
            let setter = CTFramesetterCreateWithAttributedString(whole); var from = 0
            // What doesn't fit goes on to the next page (22 Dec: a long account ran off the bottom of page one and was lost).
            while from < whole.length {
                if 744 - y < size * 1.6 { ctx.beginPage(); pages += 1; y = 48 }
                var fits = CFRange()
                let need = CTFramesetterSuggestFrameSizeWithConstraints(setter, CFRange(location: from, length: 0), nil, CGSize(width: 516, height: 744 - y), &fits)
                guard fits.length > 0 else { if y > 48 { ctx.beginPage(); pages += 1; y = 48; continue }; break }
                let h = ceil(need.height) + 2
                // Drawn by the same setter that measured it: drawn the other way the lines broke elsewhere and the last one was cut off.
                let frame = CTFramesetterCreateFrame(setter, CFRange(location: from, length: fits.length), CGPath(rect: CGRect(x: 0, y: 0, width: 516, height: h), transform: nil), nil)
                let shown = CTFrameGetVisibleStringRange(frame); if shown.length > 0 { fits.length = shown.length }
                let cg = ctx.cgContext; cg.saveGState(); cg.textMatrix = .identity; cg.translateBy(x: 48, y: y + h); cg.scaleBy(x: 1, y: -1)
                CTFrameDraw(frame, cg); cg.restoreGState()
                y += h + 4; from += fits.length
            }
        }
        text(L("Accident report"), 24, .bold)
        text(whenWhere(r), 11, color: .darkGray)
        for f in facts(r) {
            y += 8
            if let t = f.heading { text(t, 14, .semibold) }
            for l in f.lines { text(l, 11) }
        }
        if let s = r.sketch, s.size.width > 0 {
            ctx.beginPage(); pages += 1; y = 48
            text(L("Sketch"), 14, .semibold)
            let k = min(516 / s.size.width, 640 / s.size.height), w = s.size.width * k, h = s.size.height * k, box = CGRect(x: 306 - w / 2, y: y + 6, width: w, height: h)
            s.draw(in: box); UIColor.lightGray.setStroke(); UIBezierPath(rect: box).stroke()
        }
        for (i, d) in photos.enumerated() {
            if i % 2 == 0 { ctx.beginPage(); pages += 1 }
            autoreleasepool {
                guard let img = UIImage(data: d) else { return }
                let box = CGRect(x: 48, y: 48 + CGFloat(i % 2) * 352, width: 516, height: 336)
                let s = min(box.width / img.size.width, box.height / img.size.height), w = img.size.width * s, h = img.size.height * s
                img.draw(in: CGRect(x: box.midX - w / 2, y: box.midY - h / 2, width: w, height: h))
            }
        }
        return pages
    }
}

private extension URL {
    func madeFolder() -> URL { try? FileManager.default.createDirectory(at: self, withIntermediateDirectories: true); return self }
}

/// What's been filled in so far, kept on the phone until a new report is started. At an accident people leave the app to call, and the
/// phone may close it meanwhile.
struct AccidentDraft {
    let folder: URL
    static let standard = AccidentDraft(folder: FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Accident", isDirectory: true))
    private var previous: URL { folder.deletingLastPathComponent().appendingPathComponent(folder.lastPathComponent + "-before", isDirectory: true) }
    private struct Saved: Codable { var when: Date; var place: String; var mine, other: AccidentKit.Driver; var witness, notes: String; var injuries: Bool; var police: String; var photos: [String]; var others: [AccidentKit.Driver]?; var sketch: Bool? }

    /// `names` goes with `report.photos`: a photo is written once, under its own name.
    func save(_ r: AccidentKit.Report, names: [String]) {
        let fm = FileManager.default
        try? fm.createDirectory(at: folder, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.complete])
        for (p, n) in zip(r.photos, names) {
            let u = folder.appendingPathComponent(n)
            if !fm.fileExists(atPath: u.path) { autoreleasepool { try? p.jpegData(compressionQuality: 0.85)?.write(to: u, options: [.atomic, .completeFileProtection]) } }
        }
        let s = Saved(when: r.when, place: r.place, mine: r.mine, other: r.other, witness: r.witness, notes: r.notes, injuries: r.injuries, police: r.police, photos: names, others: r.others.isEmpty ? nil : r.others, sketch: r.sketch == nil ? nil : true)
        let drawing = folder.appendingPathComponent("sketch.png")
        if let d = r.sketch?.pngData() { try? d.write(to: drawing, options: [.atomic, .completeFileProtection]) } else { try? fm.removeItem(at: drawing) }
        try? JSONEncoder().encode(s).write(to: folder.appendingPathComponent("report.json"), options: [.atomic, .completeFileProtection])
        for f in (try? fm.contentsOfDirectory(atPath: folder.path)) ?? [] where f.hasSuffix(".jpg") && !names.contains(f) { try? fm.removeItem(at: folder.appendingPathComponent(f)) }
    }
    func load() -> (AccidentKit.Report, [String])? {
        guard let d = try? Data(contentsOf: folder.appendingPathComponent("report.json")), let s = try? JSONDecoder().decode(Saved.self, from: d) else { return nil }
        var r = AccidentKit.Report(); r.when = s.when; r.place = s.place; r.mine = s.mine; r.other = s.other; r.witness = s.witness; r.notes = s.notes; r.injuries = s.injuries; r.police = s.police; r.others = s.others ?? []
        if s.sketch == true { r.sketch = UIImage(contentsOfFile: folder.appendingPathComponent("sketch.png").path) }
        var names: [String] = []
        for n in s.photos { if let img = UIImage(contentsOfFile: folder.appendingPathComponent(n).path) { r.photos.append(img); names.append(n) } }
        return (r, names)
    }
    /// A new report. The one before is kept until the next new one, and can be brought back.
    func startOver() {
        try? FileManager.default.removeItem(at: previous); try? FileManager.default.moveItem(at: folder, to: previous)
    }
    var canBringBack: Bool { FileManager.default.fileExists(atPath: previous.appendingPathComponent("report.json").path) }
    func bringBack() { guard canBringBack else { return }; try? FileManager.default.removeItem(at: folder); try? FileManager.default.moveItem(at: previous, to: folder) }
}

/// "2570 24TH STREET" -> "2570 24th Street": capitalise words that start with a letter, lowercase the rest
/// ("24TH" stays "24th", where `.capitalized` would give "24Th").
func titleCase(_ text: String) -> String {
    var words: [String] = []
    for w in text.split(separator: " ") {
        let lower = w.lowercased()
        if let first = lower.first, first.isLetter {
            words.append(first.uppercased() + String(lower.dropFirst()))
        } else {
            words.append(lower)
        }
    }
    return words.joined(separator: " ")
}

import Foundation
import UIKit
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
        var isEmpty: Bool { [name, licence, insurer, policy, plate, phone].allSatisfy { $0.isEmpty } }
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
        return await withCheckedContinuation { cont in
            DispatchQueue.global(qos: .userInitiated).async {
                let req = VNDetectBarcodesRequest()
                req.symbologies = [.pdf417]
                try? VNImageRequestHandler(cgImage: cgSafe, options: [:]).perform([req])
                cont.resume(returning: req.results?.compactMap(\.payloadStringValue).first)
            }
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
    }

    /// A one-file report for the insurer: the facts first, on as many pages as they need, the photos after, two to a page.
    static func pdf(_ r: Report) -> Data {
        let page = CGRect(x: 0, y: 0, width: 612, height: 792)
        return UIGraphicsPDFRenderer(bounds: page).pdfData { ctx in
            ctx.beginPage()
            var y: CGFloat = 48
            func text(_ s: String, _ size: CGFloat, _ w: UIFont.Weight = .regular, color: UIColor = .black) {
                let style = NSMutableParagraphStyle(); style.lineBreakMode = .byWordWrapping
                let whole = NSAttributedString(string: s, attributes: [.font: UIFont.systemFont(ofSize: size, weight: w), .foregroundColor: color, .paragraphStyle: style])
                let setter = CTFramesetterCreateWithAttributedString(whole); var from = 0
                // What doesn't fit goes on to the next page (22 Dec: a long account ran off the bottom of page one and was lost).
                while from < whole.length {
                    if 744 - y < size * 1.6 { ctx.beginPage(); y = 48 }
                    var fits = CFRange()
                    let need = CTFramesetterSuggestFrameSizeWithConstraints(setter, CFRange(location: from, length: 0), nil, CGSize(width: 516, height: 744 - y), &fits)
                    guard fits.length > 0 else { if y > 48 { ctx.beginPage(); y = 48; continue }; break }
                    let h = ceil(need.height) + 2
                    // Drawn by the same setter that measured it, so no line is cut off at the end of a page.
                    let frame = CTFramesetterCreateFrame(setter, CFRange(location: from, length: fits.length), CGPath(rect: CGRect(x: 0, y: 0, width: 516, height: h), transform: nil), nil)
                    let shown = CTFrameGetVisibleStringRange(frame); if shown.length > 0 { fits.length = shown.length }
                    let cg = ctx.cgContext; cg.saveGState(); cg.textMatrix = .identity; cg.translateBy(x: 48, y: y + h); cg.scaleBy(x: 1, y: -1)
                    CTFrameDraw(frame, cg); cg.restoreGState()
                    y += h + 4; from += fits.length
                }
            }
            text(L("Accident report"), 24, .bold)
            text(r.when.formatted(date: .complete, time: .shortened) + (r.place.isEmpty ? "" : " · " + r.place), 11, color: .darkGray)
            y += 8
            func driver(_ title: String, _ d: Driver) {
                text(L(title), 15, .semibold)
                for (k, v) in [("Name", d.name), ("Phone", d.phone), ("Licence", [d.licence, d.state].filter { !$0.isEmpty }.joined(separator: " · ")),
                               ("Address", d.address), ("Insurer", d.insurer), ("Policy", d.policy), ("Plate", d.plate), ("Car", d.car)] where !v.isEmpty {
                    text(L(k) + ": " + v, 11)
                }
                y += 6
            }
            driver("Other driver", r.other)
            if !r.mine.isEmpty { driver("Me", r.mine) }
            text(L("Injuries") + ": " + L(r.injuries ? "Yes" : "None reported"), 11)
            if !r.police.isEmpty { text(L("Police report number") + ": " + r.police, 11) }
            if !r.witness.isEmpty { text(L("Witness") + ": " + r.witness, 11) }
            if !r.notes.isEmpty { y += 4; text(L("What happened"), 13, .semibold); text(r.notes, 11) }
            var i = 0
            while i < r.photos.count {
                ctx.beginPage()
                for (k, img) in r.photos[i..<min(i + 2, r.photos.count)].enumerated() {
                    let box = CGRect(x: 48, y: 48 + CGFloat(k) * 352, width: 516, height: 336)
                    let s = min(box.width / img.size.width, box.height / img.size.height)
                    let w = img.size.width * s, h = img.size.height * s
                    img.draw(in: CGRect(x: box.midX - w / 2, y: box.midY - h / 2, width: w, height: h))
                }
                i += 2
            }
        }
    }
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

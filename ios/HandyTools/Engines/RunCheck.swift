import UIKit
import AVFoundation
import PDFKit
import ImageIO

/// Before an own tool starts: is there room for it, can the file be opened, will the battery last, how long does it take here?
/// Only what is certain stops a run; the rest is said and the run goes on. Pure where it can be, so it's tested without a phone.
enum RunCheck {
    struct Phone: Equatable {
        var free: Int64? = nil          // bytes the system says a big save may use
        var battery: Double? = nil      // 0…1
        var charging = false
    }
    struct Thing: Equatable { var kind: ChainKind; var bytes: Int; var seconds: Double? = nil }
    struct Answer: Equatable { var stop: String? = nil; var notes: [String] = []; var expected: Double? = nil }

    /// Room a run needs: the result, plus the copies made on the way. Video steps each write a whole new file.
    static func room(_ c: Chain, _ t: Thing) -> Int64 {
        guard t.kind == .video else { return Int64(t.bytes) * 2 + 20_000_000 }
        let writes = c.steps.filter { $0.block.takes == .video }.count
        return Int64(t.bytes) * Int64(max(1, min(3, writes))) + 100_000_000
    }

    /// `rate`: seconds this tool has taken here for each unit of work, learned from its own runs; nil until it has run once.
    static func check(_ c: Chain, _ t: Thing, phone: Phone, rate: Double?) -> Answer {
        var a = Answer()
        let need = room(c, t)
        if let free = phone.free, free < need {
            a.stop = String(format: L("This needs about %@ free and the phone has %@. Free some space, then try again."), size(need), size(free))
            return a
        }
        a.expected = rate.map { $0 * units(t) }
        // A long job on a nearly empty battery may be cut off by the phone, so it's said before it starts.
        let long = (a.expected ?? (t.kind == .video ? (t.seconds ?? 0) * 0.5 : 0)) > 60
        if long, !phone.charging, let b = phone.battery, b >= 0, b < 0.15 {
            a.notes.append(String(format: L("The battery is at %d%% and this may take a few minutes. Plug in if you can."), Int((b * 100).rounded())))
        }
        if let s = a.expected, s >= 5 { a.notes.append(String(format: L("Usually about %@ on this phone."), time(s))) }
        return a
    }

    /// Work is measured in minutes of sound or video, or in megabytes for anything else.
    static func units(_ t: Thing) -> Double {
        if [.video, .audio].contains(t.kind), let s = t.seconds, s > 0 { return max(0.05, s / 60) }
        return max(0.1, Double(t.bytes) / 1_000_000)
    }
    static func key(_ c: Chain) -> String { "tool." + c.steps.map(\.block.rawValue).joined(separator: ".") }
    static func size(_ b: Int64) -> String { ByteCountFormatter.string(fromByteCount: b, countStyle: .file) }
    static func time(_ s: Double) -> String {
        let f = DateComponentsFormatter(); f.allowedUnits = s < 90 ? [.second] : [.minute]; f.unitsStyle = .full
        return f.string(from: s < 90 ? (s / 5).rounded() * 5 : (s / 60).rounded() * 60) ?? "\(Int(s)) s"
    }

    // MARK: On the phone

    static func rate(_ c: Chain) -> Double? { let v = WorkClock.expected(key(c), fallback: 0); return v > 0 ? v : nil }
    static func learn(_ c: Chain, _ t: Thing, took: Double) { WorkClock.record(key(c), seconds: took / units(t)) }

    @MainActor static func phone() -> Phone {
        let d = UIDevice.current, was = d.isBatteryMonitoringEnabled
        d.isBatteryMonitoringEnabled = true
        defer { d.isBatteryMonitoringEnabled = was }
        let free = try? URL(fileURLWithPath: NSTemporaryDirectory()).resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]).volumeAvailableCapacityForImportantUsage
        return Phone(free: (free ?? nil).flatMap { $0 > 0 ? $0 : nil }, battery: d.batteryLevel >= 0 ? Double(d.batteryLevel) : nil, charging: [.charging, .full].contains(d.batteryState))
    }

    /// What was given, measured; and why it can't be used at all, when that's already plain.
    static func measure(_ p: ChainPayload) async -> (Thing, String?) {
        switch p {
        case .text(let t): return (Thing(kind: .text, bytes: t.utf8.count), t.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? L("There are no words to work on yet.") : nil)
        case .image(let i): return (Thing(kind: .image, bytes: Int(i.size.width * i.scale * i.size.height * i.scale / 4)), i.size.width < 1 ? L("That photo is empty.") : nil)
        case .video(let u):
            let s = (try? await AVURLAsset(url: u).load(.duration))?.seconds
            let b = (try? u.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
            let plays = ((try? await AVURLAsset(url: u).loadTracks(withMediaType: .video)) ?? []).isEmpty == false
            return (Thing(kind: .video, bytes: b, seconds: s.flatMap { $0.isFinite ? $0 : nil }),
                    b == 0 ? L("That video is empty or didn't finish downloading.") : plays ? nil : L("That video can't be played. It may be damaged, or not have finished downloading."))
        case .file(let d, _):
            if d.isEmpty { return (Thing(kind: p.kind, bytes: 0), L("That file is empty. It may not have finished downloading.")) }
            if p.kind == .pdf, let doc = PDFDocument(data: d), !doc.isLocked, doc.pageCount > 0 { return (Thing(kind: .pdf, bytes: d.count), nil) }
            if p.kind == .pdf { return (Thing(kind: .pdf, bytes: d.count), L(PDFOpen.problem(d))) }
            if p.kind == .photoFile, CGImageSourceCreateWithData(d as CFData, nil).flatMap({ CGImageSourceCreateThumbnailAtIndex($0, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceThumbnailMaxPixelSize: 64] as CFDictionary) }) == nil {
                return (Thing(kind: p.kind, bytes: d.count), L("That photo can't be opened. It may be damaged, or not have finished downloading."))
            }
            return (Thing(kind: p.kind, bytes: d.count), nil)
        }
    }
}

extension ChainRunner {
    /// The same thing given once more in a different form, for "This isn't right": a photo to be read is brightened and
    /// sharpened first, anything else is rewritten in its plainest form. nil: there's no other way to give it.
    static func anotherWay(_ input: ChainPayload, for chain: Chain) async -> ChainPayload? {
        let img: UIImage? = { switch input { case .image(let i): return i; case .file(let d, let e) where ChainPayload.isPhoto(e): return UIImage(data: d); default: return nil } }()
        if let img, chain.steps.contains(where: { $0.block.takes == .image && $0.block.gives == .text }) {
            return ImageStudio.enhance(img, upscale: max(img.size.width * img.scale, img.size.height * img.scale) < 1600).map { .image($0) }
        }
        return await plainForm(of: input)
    }
}

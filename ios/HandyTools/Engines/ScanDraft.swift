import PencilKit
import UIKit

/// The scan being worked on, kept on the phone as it grows. Until 23 Dec twelve scanned pages were gone after a phone call
/// that closed the app, or one tap on Back. The next scan takes its place; after 30 days it is let go.
enum ScanDraft {
    struct Mark: Codable { var text: String?; var picture: String?; var x, y, width: CGFloat }
    struct Sheet: Codable {
        var id: String; var rotation: Int; var filter: Int
        var photo = false; var edges: PageFlatten.Quad?
        var ink: Data?; var inkWidth: CGFloat = 0; var inkHeight: CGFloat = 0; var marks: [Mark] = []
    }
    struct Kept: Codable { var saved: Date; var sheets: [Sheet] }

    nonisolated(unsafe) static var folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("ScanDraft", isDirectory: true)
    private static var index: URL { folder.appendingPathComponent("scan.json") }
    private static let line = DispatchQueue(label: "tenzy.scandraft")

    /// How many pages wait, and since when. Quick: reads the list only.
    static func waiting(now: Date = Date()) -> (pages: Int, saved: Date)? {
        guard let d = try? Data(contentsOf: index), let k = try? JSONDecoder().decode(Kept.self, from: d), !k.sheets.isEmpty else { return nil }
        guard now.timeIntervalSince(k.saved) < 30 * 86_400 else { clear(); return nil }
        return (k.sheets.count, k.saved)
    }

    /// Pictures are written once each; only the list changes when a page is turned, moved or signed.
    static func save(_ pages: [DocEngine.Page], now: Date = Date()) {
        line.sync {
            let fm = FileManager.default
            try? fm.createDirectory(at: folder, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.completeUnlessOpen])
            func put(_ name: String, _ data: () -> Data?) -> Bool {
                let u = folder.appendingPathComponent(name)
                return fm.fileExists(atPath: u.path) || (data().map { (try? $0.write(to: u, options: [.atomic, .completeFileProtectionUnlessOpen])) != nil } ?? false)
            }
            var sheets: [Sheet] = [], used: Set<String> = ["scan.json"]
            for p in pages {
                let ok = autoreleasepool { put("\(p.id).jpg") { p.source.jpegData(compressionQuality: 0.9) } }
                guard ok else { continue }
                var s = Sheet(id: p.id.uuidString, rotation: p.rotation, filter: p.filter.rawValue, edges: p.edges)
                used.insert("\(p.id).jpg")
                if let whole = p.photo, autoreleasepool(invoking: { put("\(p.id)-whole.jpg") { whole.jpegData(compressionQuality: 0.9) } }) { s.photo = true; used.insert("\(p.id)-whole.jpg") }
                if !p.ink.strokes.isEmpty { s.ink = p.ink.dataRepresentation(); s.inkWidth = p.inkCanvas.width; s.inkHeight = p.inkCanvas.height }
                for m in p.stamps {
                    var mark = Mark(x: m.center.x, y: m.center.y, width: m.width)
                    switch m.kind {
                    case .text(let t): mark.text = t
                    case .signature(let img): let n = "\(m.id).png"; if put(n, { img.pngData() }) { mark.picture = n; used.insert(n) }
                    }
                    s.marks.append(mark)
                }
                sheets.append(s)
            }
            guard !sheets.isEmpty, let d = try? JSONEncoder().encode(Kept(saved: now, sheets: sheets)), (try? d.write(to: index, options: [.atomic, .completeFileProtectionUnlessOpen])) != nil else { return }
            for f in (try? fm.contentsOfDirectory(atPath: folder.path)) ?? [] where !used.contains(f) { try? fm.removeItem(at: folder.appendingPathComponent(f)) }
        }
    }

    static func load() -> [DocEngine.Page] {
        line.sync {
            guard let d = try? Data(contentsOf: index), let k = try? JSONDecoder().decode(Kept.self, from: d) else { return [] }
            func picture(_ n: String) -> UIImage? { (try? Data(contentsOf: folder.appendingPathComponent(n))).flatMap { UIImage(data: $0) } }
            return k.sheets.compactMap { s in
                guard let img = picture("\(s.id).jpg") else { return nil }
                var p = DocEngine.Page(source: img); p.rotation = s.rotation; p.filter = DocEngine.Filter(rawValue: s.filter) ?? .color
                if s.photo { p.photo = picture("\(s.id)-whole.jpg"); p.edges = s.edges }
                if let i = s.ink, let ink = try? PKDrawing(data: i) { p.ink = ink; p.inkCanvas = CGSize(width: s.inkWidth, height: s.inkHeight) }
                p.stamps = s.marks.compactMap { m in
                    guard let kind = m.text.map(DocEngine.Stamp.Kind.text) ?? m.picture.flatMap(picture).map(DocEngine.Stamp.Kind.signature) else { return nil }
                    var st = DocEngine.Stamp(kind: kind); st.center = CGPoint(x: m.x, y: m.y); st.width = m.width; return st
                }
                return p
            }
        }
    }

    static func clear() { line.sync { try? FileManager.default.removeItem(at: folder) } }
}

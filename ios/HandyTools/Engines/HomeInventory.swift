import Foundation
import UIKit
import ImageIO

/// Home Inventory (11 Dec): photograph what you own, room by room, with what it is and roughly what it's worth, and
/// keep one list with photos for insurance — the thing everyone wishes they had after a fire, flood or break-in.
/// Kept on the phone (photos in Tenzy's own folder, never the camera roll), exported as one PDF.
enum HomeInventory {
    struct Item: Codable, Identifiable, Equatable {
        var id = UUID()
        var room: String
        var name: String
        var value: Double?
        var photo: String          // file name in the inventory folder
        var serial = ""
        var added = Date()
    }

    static let rooms = ["Living room", "Kitchen", "Bedroom", "Office", "Bathroom", "Garage", "Other"]

    static var folder: URL {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Inventory", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
    static var listURL: URL { folder.appendingPathComponent("items.json") }

    static func load() -> [Item] { (try? SafeList.decode([Item].self, from: Data(contentsOf: listURL))) ?? [] }
    static func save(_ items: [Item]) { try? JSONEncoder().encode(items).write(to: listURL, options: [.atomic, .completeFileProtection]) }

    static func store(_ image: UIImage) -> String? {
        let name = UUID().uuidString + ".jpg"
        guard let d = image.normalizedUp().resized(maxDimension: 1600).jpegData(compressionQuality: 0.8) else { return nil }
        do { try d.write(to: folder.appendingPathComponent(name), options: .completeFileProtection); return name } catch { return nil }
    }
    static func image(_ name: String) -> UIImage? { UIImage(contentsOfFile: folder.appendingPathComponent(name).path) }

    nonisolated(unsafe) private static let small = NSCache<NSString, UIImage>()
    /// The picture for a row in the list: small, and kept, so scrolling never opens the full photos.
    static func thumb(_ name: String) -> UIImage? {
        if let i = small.object(forKey: name as NSString) { return i }
        guard let src = CGImageSourceCreateWithURL(folder.appendingPathComponent(name) as CFURL, nil),
              let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceThumbnailMaxPixelSize: 170, kCGImageSourceCreateThumbnailWithTransform: true] as CFDictionary) else { return nil }
        let i = UIImage(cgImage: cg); small.setObject(i, forKey: name as NSString); return i
    }
    /// The list as rows for a spreadsheet, which is what most insurers' claim forms ask for.
    static func rows(_ items: [Item]) -> [[String]] {
        [[L("Room"), L("Item"), L("Value"), L("Serial"), L("Added")]] + items.sorted { ($0.room, $0.name) < ($1.room, $1.name) }.map { i in
            [L(i.room), i.name, i.value.map { $0 == $0.rounded() ? String(Int($0)) : String(format: "%.2f", $0) } ?? "", i.serial, i.added.formatted(.iso8601.year().month().day())]
        }
    }

    /// Totals by room, biggest first, and the grand total.
    static func totals(_ items: [Item]) -> (rooms: [(room: String, count: Int, value: Double)], total: Double) {
        var by: [String: (Int, Double)] = [:]
        for i in items {
            let old: (Int, Double) = by[i.room] ?? (0, 0)
            let add: Double = i.value ?? 0
            by[i.room] = (old.0 + 1, old.1 + add)
        }
        typealias Row = (room: String, count: Int, value: Double)
        var rooms: [Row] = []
        for (room, pair) in by { rooms.append((room: room, count: pair.0, value: pair.1)) }
        rooms.sort { (a: Row, b: Row) -> Bool in
            if a.value == b.value { return a.room < b.room }
            return a.value > b.value
        }
        var total: Double = 0
        for i in items { total += i.value ?? 0 }
        return (rooms, total)
    }

    /// The insurance PDF: a summary page, then every item with its photo, three to a page.
    static func pdf(_ items: [Item], now: Date = Date()) -> Data {
        let page = CGRect(x: 0, y: 0, width: 612, height: 792)
        let t = totals(items)
        return UIGraphicsPDFRenderer(bounds: page).pdfData { ctx in
            func draw(_ s: String, _ r: CGRect, _ size: CGFloat, _ w: UIFont.Weight = .regular, _ c: UIColor = .black) {
                (s as NSString).draw(in: r, withAttributes: [.font: UIFont.systemFont(ofSize: size, weight: w), .foregroundColor: c])
            }
            ctx.beginPage()
            draw(L("Home inventory"), CGRect(x: 48, y: 48, width: 516, height: 32), 24, .bold)
            draw(now.formatted(date: .long, time: .omitted) + " · \(items.count) " + L("items") + " · " + SubFinder.money(t.total), CGRect(x: 48, y: 84, width: 516, height: 20), 12, .regular, .darkGray)
            var y: CGFloat = 120
            for r in t.rooms {
                draw(L(r.room), CGRect(x: 48, y: y, width: 300, height: 18), 13, .semibold)
                draw("\(r.count) · " + SubFinder.money(r.value), CGRect(x: 360, y: y, width: 204, height: 18), 13)
                y += 22
            }
            let sorted = items.sorted { ($0.room, $0.name) < ($1.room, $1.name) }
            for (n, i) in sorted.enumerated() {
                if n % 3 == 0 { ctx.beginPage() }
                let top = 48 + CGFloat(n % 3) * 236
                if let img = image(i.photo) {
                    let box = CGRect(x: 48, y: top, width: 220, height: 220)
                    let s = min(box.width / img.size.width, box.height / img.size.height)
                    img.draw(in: CGRect(x: box.minX, y: box.minY, width: img.size.width * s, height: img.size.height * s))
                }
                // A long name takes a second and third line, and what follows moves down (22 Dec: it was cut off after the first).
                let need = (i.name as NSString).boundingRect(with: CGSize(width: 280, height: 60), options: .usesLineFragmentOrigin, attributes: [.font: UIFont.systemFont(ofSize: 15, weight: .semibold)], context: nil).height
                let nameH = min(58, max(22, ceil(need) + 2)), down = nameH - 22
                draw(i.name, CGRect(x: 284, y: top, width: 280, height: nameH), 15, .semibold)
                draw(L(i.room), CGRect(x: 284, y: top + down + 26, width: 280, height: 18), 12, .regular, .darkGray)
                if let v = i.value { draw(SubFinder.money(v), CGRect(x: 284, y: top + down + 48, width: 280, height: 18), 13) }
                if !i.serial.isEmpty { draw(L("Serial") + ": " + i.serial, CGRect(x: 284, y: top + down + 70, width: 280, height: 18), 12) }
                draw(L("Added") + " " + i.added.formatted(date: .abbreviated, time: .omitted), CGRect(x: 284, y: top + down + 92, width: 280, height: 18), 11, .regular, .gray)
            }
        }
    }
}

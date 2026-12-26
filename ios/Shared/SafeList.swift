import Foundation

/// Reading a saved list. 22 Dec: every list (invoices, receipts, own tools, reminders…) was read all or nothing, so one entry
/// that couldn't be read made the whole list look empty, and the next save wrote that emptiness over everything. Here each
/// entry is read on its own; the ones that can't be are left out, and the file as it was is put aside first.
enum SafeList {
    struct Maybe<T: Decodable>: Decodable {
        let value: T?
        init(from decoder: Decoder) throws { value = try? T(from: decoder) }
    }

    /// Throws only when the data isn't a list at all.
    static func decode<T: Decodable>(_ type: [T].Type, from data: Data, aside: URL? = asideFolder) throws -> [T] {
        if let all = try? JSONDecoder().decode(type, from: data) { return all }
        if let aside { putAside(data, name: String(describing: T.self), in: aside) }
        return try JSONDecoder().decode([Maybe<T>].self, from: data).compactMap(\.value)
    }

    /// The same for a saved dictionary (26 Dec): each value read on its own, the file as it was put aside first.
    static func decodeMap<V: Decodable>(_ type: [String: V].Type, from data: Data, aside: URL? = asideFolder) throws -> [String: V] {
        if let all = try? JSONDecoder().decode(type, from: data) { return all }
        if let aside { putAside(data, name: "map-" + String(describing: V.self), in: aside) }
        return try JSONDecoder().decode([String: Maybe<V>].self, from: data).compactMapValues(\.value)
    }

    static var asideFolder: URL? {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first?.appendingPathComponent("Unreadable", isDirectory: true)
    }

    /// One copy per different content, the newest five of each kind.
    static func putAside(_ data: Data, name: String, in folder: URL) {
        let fm = FileManager.default
        try? fm.createDirectory(at: folder, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.complete])
        let mine = ((try? fm.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? [])
            .filter { $0.lastPathComponent.hasPrefix(name + "-") }.sorted { $0.lastPathComponent < $1.lastPathComponent }
        if mine.contains(where: { (try? Data(contentsOf: $0)) == data }) { return }
        for old in mine.dropLast(4) { try? fm.removeItem(at: old) }
        try? data.write(to: folder.appendingPathComponent("\(name)-\(Int(Date().timeIntervalSince1970 * 1000)).json"), options: [.atomic, .completeFileProtection])
    }
}

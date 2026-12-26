import Foundation
import UIKit
import UniformTypeIdentifiers

/// Getting photos ready before they're zipped: smaller for email (long side 2560 px, good JPEG) and/or
/// without where they were taken. Re-encoding as JPEG drops the location and camera details. Pure parts
/// unit-tested.
enum ZipPrep {
    static let emailLimit = 25 * 1_000_000      // what most email services accept

    static func isPhoto(_ name: String) -> Bool {
        guard let t = UTType(filenameExtension: (name as NSString).pathExtension.lowercased()) else { return false }
        return t.conforms(to: .image) && !t.conforms(to: .gif)   // a GIF would lose its animation
    }

    /// "IMG_0042.HEIC" → "IMG_0042.jpg" once it's re-saved as a JPEG.
    static func jpegName(_ name: String) -> String {
        ((name as NSString).deletingPathExtension.isEmpty ? "Photo" : (name as NSString).deletingPathExtension) + ".jpg"
    }

    /// The photo again as a JPEG — shrunk when asked — with no location or camera details. nil keeps the original.
    static func prepared(_ data: Data, shrink: Bool) -> Data? {
        guard let img = UIImage(data: data) else { return nil }
        let out = shrink ? img.resized(maxDimension: 2560) : img
        return out.jpegData(compressionQuality: shrink ? 0.72 : 0.92)
    }

    static func isVideo(_ name: String) -> Bool { UTType(filenameExtension: (name as NSString).pathExtension.lowercased())?.conforms(to: .movie) == true }

    /// Small enough for every mail service once the mail has made it a third bigger, as mail does with every attachment.
    static let mailPart = 18 * 1_000_000

    /// Files shared out over as few zips as go, each small enough to mail, in the order they stand. A file that is too big by itself gets its own.
    static func parts(_ sizes: [Int], limit: Int = mailPart) -> [[Int]] {
        var out: [(files: [Int], used: Int)] = []
        for (i, n) in sizes.enumerated() {
            if let k = out.firstIndex(where: { $0.used + n <= limit }) { out[k].files.append(i); out[k].used += n } else { out.append(([i], n)) }
        }
        return out.map(\.files)
    }

    /// The files of a folder, with their place in it: "Trip/day 1/IMG_1.jpg". Hidden files (".DS_Store") stay out.
    static func files(in folder: URL) -> [(path: String, url: URL)] {
        let root = folder.standardizedFileURL.resolvingSymlinksInPath().path, name = folder.lastPathComponent
        guard let all = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: [.isRegularFileKey], options: [.skipsHiddenFiles]) else { return [] }
        var out: [(String, URL)] = []
        for case let u as URL in all where (try? u.resourceValues(forKeys: [.isRegularFileKey]))?.isRegularFile == true {
            let p = u.standardizedFileURL.resolvingSymlinksInPath().path
            out.append((name + "/" + (p.hasPrefix(root + "/") ? String(p.dropFirst(root.count + 1)) : u.lastPathComponent), u))
        }
        return out.sorted { $0.0.localizedStandardCompare($1.0) == .orderedAscending }
    }

    /// Plain words about the size against the email limit. The "Make photos smaller" tip only makes sense when the zip
    /// actually has photos — on an audio or document zip it's noise, so leave it out and just point to a link.
    static func emailNote(bytes: Int, hasPhotos: Bool = false) -> String? {
        guard bytes > emailLimit else { return nil }
        return hasPhotos
            ? "Over 25 MB — too big for most email. Turn on Make photos smaller, or send it through a link (iCloud, Drive)."
            : "Over 25 MB — too big for most email. Send it through a link (iCloud, Drive)."
    }
}

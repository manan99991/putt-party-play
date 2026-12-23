import SwiftUI
import UniformTypeIdentifiers

// Lets ShareLink hand off raw bytes as real, named files with the right type. Shared by every tool.
//
// 28 Nov (Manan's recording): an animated sticker sent to WhatsApp from the Share sheet got "This item can't be
// shared. Select a different item." These used to hand over bare bytes; WhatsApp (and other apps' share
// extensions) take a file. Each now hands over a named file in its own temp folder, the way KeepShare does.

enum ShareTemp {
    static func write(_ data: Data, name: String, ext: String) -> URL? { try? file(data, name: name, ext: ext).file }
    static func file(_ data: Data, name: String, ext: String) throws -> SentTransferredFile {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("share-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let safe = name.replacingOccurrences(of: "/", with: "-").trimmingCharacters(in: .whitespaces)
        let url = dir.appendingPathComponent("\(safe.isEmpty ? "Tenzy" : safe).\(ext)")
        try data.write(to: url, options: .atomic)
        return SentTransferredFile(url)
    }
}

struct PNGFile: Transferable {
    let data: Data
    var name = "Image"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .png) { try ShareTemp.file($0.data, name: $0.name, ext: "png") }
    }
}

/// An animated GIF to share (an animated sticker).
struct GIFFile: Transferable {
    let data: Data
    var name = "Sticker"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .gif) { try ShareTemp.file($0.data, name: $0.name, ext: "gif") }
    }
}

struct JPEGFile: Transferable {
    let data: Data
    var name = "Photo"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .jpeg) { try ShareTemp.file($0.data, name: $0.name, ext: "jpg") }
    }
}

struct HEICFile: Transferable {
    let data: Data
    var name = "Photo"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .heic) { try ShareTemp.file($0.data, name: $0.name, ext: "heic") }
    }
}

struct PDFFile: Transferable {
    let data: Data
    var name = "Document"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .pdf) { try ShareTemp.file($0.data, name: $0.name, ext: "pdf") }
    }
}

struct VCardFile: Transferable {
    let data: Data
    var name = "Contact"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .vCard) { try ShareTemp.file($0.data, name: $0.name, ext: "vcf") }
    }
}

struct CSVFile: Transferable {
    let data: Data
    var name = "Table"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .commaSeparatedText) { try ShareTemp.file($0.data, name: $0.name, ext: "csv") }
    }
}

struct ICSFile: Transferable {
    let data: Data
    var name = "Event"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .calendarEvent) { try ShareTemp.file($0.data, name: $0.name, ext: "ics") }
    }
}

struct TextFile: Transferable {
    let data: Data
    var name = "Text"
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .plainText) { try ShareTemp.file($0.data, name: $0.name, ext: "txt") }
    }
}

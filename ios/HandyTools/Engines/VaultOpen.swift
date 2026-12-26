import Foundation
import CryptoKit
import UniformTypeIdentifiers

/// Opening something kept in the Vault (26 Dec, Manan on 1.2.71/1.2.72: a video in the Vault opened to a blank sheet that said
/// only a bare fallback line).
///
/// Why it broke: the sheet's content read a second piece of screen state (the decrypted file's address) that was set in the
/// same tap as the sheet itself. SwiftUI built the sheet from the old value (nil), so every video and document landed on the
/// fallback line. On top of that the file was decrypted on the main thread, written with whatever ending was stored (nil -> ".bin",
/// which nothing can show), and its kind was never read from its own bytes.
///
/// Now: the viewer works out everything itself from the item, off the main thread — decrypt, read the real kind from the bytes,
/// write a temporary file with the right ending in a folder of its own, and pick the viewer (picture, player, or Quick Look).
/// When it truly can't be shown, it says exactly why and still offers Export and Tell the developer.
enum VaultOpen {
    enum Show: Equatable { case picture, player, quickLook }

    enum Failure: Error, Equatable {
        case locked, missing, damaged, noRoom, unsupported(String)
        /// What a person reads, in plain words.
        var why: String {
            switch self {
            case .locked: return L("The Vault locked itself. Unlock it and open this again.")
            case .missing: return L("The locked file for this item isn't on this phone any more. It may have been left out of a backup or a phone move.")
            case .damaged: return L("This file couldn't be unlocked. It may be damaged.")
            case .noRoom: return L("There isn't enough free space to open it. Free some space and try again.")
            case .unsupported(let ext): return String(format: L("iPhone can't show this kind of file (%@) inside Tenzy. Export it to an app that opens it."), ext.isEmpty ? L("no ending") : "." + ext)
            }
        }
        /// Short and without content, for the developer.
        var code: String {
            switch self { case .locked: return "locked"; case .missing: return "missing"; case .damaged: return "damaged"; case .noRoom: return "noroom"; case .unsupported(let e): return "unsupported-\(e)" }
        }
        /// Whether the bytes could still be handed to another app.
        var canExport: Bool { if case .unsupported = self { return true }; return false }
    }

    /// Where opened files live while they're on screen; emptied when the viewer closes, when the Vault locks and at launch.
    static var folder: URL { FileManager.default.temporaryDirectory.appendingPathComponent("vault-open", isDirectory: true) }
    static func clear() { try? FileManager.default.removeItem(at: folder) }

    /// The ending the file should carry: the stored one, unless it says nothing or the bytes say it's something else.
    static func realExt(stored: String?, data: Data) -> String {
        let s = (stored ?? "").lowercased().trimmingCharacters(in: CharacterSet(charactersIn: ". "))
        let sniffed = FileSniff.pictureExt(data) ?? FileSniff.ext(head: [UInt8](data.prefix(64)))
        if let sniffed, FileSniff.vague.contains(s) || FileSniff.contradicts(name: s, content: sniffed) { return sniffed }
        if !FileSniff.vague.contains(s) { return s }
        // No ending and nothing known in the bytes: plain words are shown as text.
        if !data.isEmpty, data.count < 5_000_000, let t = String(data: data, encoding: .utf8), !t.contains("\u{0}") { return "txt" }
        return s.isEmpty ? "bin" : s
    }

    /// Which viewer suits that ending.
    static func show(ext: String) -> Show {
        guard let t = UTType(filenameExtension: ext) else { return .quickLook }
        if t.conforms(to: .audiovisualContent) || t.conforms(to: .audio) || t.conforms(to: .movie) { return .player }
        if t.conforms(to: .image) { return .picture }
        return .quickLook
    }

    /// Media endings iPhone's player can't play at all, so they go straight to the explanation (with Export).
    static let unplayable: Set<String> = ["webm", "mkv", "avi", "ogg", "flac", "amr", "wmv", "flv"]

    struct Ready: Equatable { let url: URL; let ext: String; let show: Show; let bytes: Int }

    /// Decrypt `sealed` with `key` into a fresh temp file named for what it really is. Runs off the main thread.
    static func prepare(sealed: URL, key: SymmetricKey, storedExt: String?, id: UUID) async -> Result<Ready, Failure> {
        await Task.detached(priority: .userInitiated) { () -> Result<Ready, Failure> in
            guard FileManager.default.fileExists(atPath: sealed.path) else { return .failure(.missing) }
            guard let box = try? Data(contentsOf: sealed, options: .mappedIfSafe) else { return .failure(.missing) }
            guard let plain = try? VaultCrypto.open(box, with: key) else { return .failure(.damaged) }
            let ext = realExt(stored: storedExt, data: plain)
            let dir = folder.appendingPathComponent(UUID().uuidString, isDirectory: true)
            let url = dir.appendingPathComponent("vault-\(id.uuidString.prefix(6))").appendingPathExtension(ext)
            do {
                try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
                try plain.write(to: url, options: [.completeFileProtection])
            } catch {
                try? FileManager.default.removeItem(at: dir)
                let full = (error as NSError).code == NSFileWriteOutOfSpaceError
                return .failure(full ? .noRoom : .damaged)
            }
            return .success(Ready(url: url, ext: ext, show: show(ext: ext), bytes: plain.count))
        }.value
    }

    /// Lines for a "this didn't open" email: never the file or its name, only what it was.
    static func report(kind: String, ext: String, bytes: Int, failure: String, version: String, os: String) -> String {
        "Tenzy \(version) · iOS \(os)\nVault item didn't open\nkind: \(kind)\nending: \(ext.isEmpty ? "none" : ext)\nsize: \(bytes) bytes\nwhy: \(failure)"
    }
}

/// A locked Vault file handed to another app: decrypted only after the Share tap, off the main thread (until 26 Dec every
/// row's menu decrypted its whole photo or video each time the list was drawn).
struct VaultSealedFile: ShareableFile, @unchecked Sendable {
    let sealed: URL
    let key: SymmetricKey
    let storedExt: String?
    let name: String
    func shareFile() -> URL? {
        guard let box = try? Data(contentsOf: sealed, options: .mappedIfSafe), let plain = try? VaultCrypto.open(box, with: key) else { return nil }
        return ShareTemp.write(plain, name: name, ext: VaultOpen.realExt(stored: storedExt, data: plain))
    }
}

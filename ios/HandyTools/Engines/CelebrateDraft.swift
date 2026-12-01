import Foundation

/// The Video Studio project, kept on disk the moment anything changes — the picked video (copied somewhere safe),
/// every effect, the words — and whether a "Make my video" was in progress. Leave the tool, switch apps, or have
/// iPhone close Tenzy: coming back puts it all back, and an export that was running starts again by itself with its
/// progress showing, so nothing is lost and nothing needs redoing by hand.
struct CelebrateDraft: Codable, Equatable {
    var sourceFile: String          // file name inside `folder`
    var recipe: VideoFX.Recipe
    var captionText: String
    var showWords: Bool
    var themeID: String
    var exporting: Bool

    private static let key = "celebrate.draft.v1"
    static var folder: URL {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("CelebrateDraft", isDirectory: true)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }

    /// Copies the picked video into the draft folder (replacing any older one) and returns its name there.
    static func keep(_ video: URL) -> String? {
        let name = "source." + (video.pathExtension.isEmpty ? "mp4" : video.pathExtension)
        let dest = folder.appendingPathComponent(name)
        if video.standardizedFileURL == dest.standardizedFileURL { return name }
        try? FileManager.default.removeItem(at: dest)
        for f in (try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? [] where f.hasPrefix("source.") && f != name {
            try? FileManager.default.removeItem(at: folder.appendingPathComponent(f))
        }
        do { try FileManager.default.copyItem(at: video, to: dest); return name } catch { return nil }
    }

    static func save(_ d: CelebrateDraft) {
        if let data = try? JSONEncoder().encode(d) { UserDefaults.standard.set(data, forKey: key) }
    }
    /// The saved project, only if its video is still on disk.
    static func load() -> (draft: CelebrateDraft, video: URL)? {
        guard let data = UserDefaults.standard.data(forKey: key), let d = try? JSONDecoder().decode(CelebrateDraft.self, from: data) else { return nil }
        let v = folder.appendingPathComponent(d.sourceFile)
        return FileManager.default.fileExists(atPath: v.path) ? (d, v) : nil
    }
    static func clear() {
        UserDefaults.standard.removeObject(forKey: key)
        for f in (try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? [] { try? FileManager.default.removeItem(at: folder.appendingPathComponent(f)) }
    }
}

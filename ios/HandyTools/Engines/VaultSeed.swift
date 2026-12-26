import Foundation
import AVFoundation
import UIKit

/// UI tests only (`-uitest -vaulttest -vaultseed`): fills the test Vault with one of every kind of file a person keeps there,
/// made on the phone, so the open-every-format check runs on real files. Never runs in a normal launch.
@MainActor enum VaultSeed {
    /// Titles in the order they are added; the UI test opens each one by its title.
    static let titles = ["Seed MOV video", "Seed MP4 video", "Seed M4V video", "Seed HEVC video", "Seed video named wrong", "Seed video no ending",
                         "Seed JPG photo", "Seed HEIC photo", "Seed PDF", "Seed WAV audio", "Seed text file", "Seed broken file"]

    static func fill(_ vault: VaultStore) async {
        guard VaultStore.testMode else { return }
        let mov = await SampleAssets.movie(seconds: 3, size: CGSize(width: 640, height: 360), withSound: true)
        let movData = mov.flatMap { try? Data(contentsOf: $0) }
        let mp4Data = await mov.asyncMap { await export($0, preset: AVAssetExportPresetPassthrough, type: .mp4, ext: "mp4") } ?? nil
        let hevcData = await mov.asyncMap { await export($0, preset: AVAssetExportPresetHEVCHighestQuality, type: .mov, ext: "mov") } ?? nil
        let photo = SampleAssets.photo()
        let add: [(String, VaultStore.Item.Kind, Data?, String?)] = [
            (titles[0], .video, movData, "mov"),
            (titles[1], .video, mp4Data, "mp4"),
            (titles[2], .video, mp4Data, "m4v"),
            (titles[3], .video, hevcData, "mov"),
            (titles[4], .video, mp4Data, "bin"),
            (titles[5], .video, movData, nil),
            (titles[6], .photo, photo.jpegData(compressionQuality: 0.9), "jpg"),
            (titles[7], .photo, photo.heicData() ?? photo.jpegData(compressionQuality: 0.9), "heic"),
            (titles[8], .document, SampleAssets.pdf(), "pdf"),
            (titles[9], .document, SampleAssets.tone(seconds: 3), "wav"),
            (titles[10], .document, Data("Locker 42 — the spare key is under the blue pot.\nWi-Fi at the cabin: pinecone-77".utf8), nil),
            (titles[11], .document, Data((0..<4096).map { UInt8(truncatingIfNeeded: $0 &* 31 &+ 7) }), "xyz"),
        ]
        // Newest first in the list, so add backwards and they read in this order.
        for (title, kind, data, ext) in add.reversed() { if let data { vault.addBlob(data, kind: kind, title: title, ext: ext) } }
        if let mov { try? FileManager.default.removeItem(at: mov) }
    }

    private static func export(_ url: URL, preset: String, type: AVFileType, ext: String) async -> Data? {
        guard let s = AVAssetExportSession(asset: AVURLAsset(url: url), presetName: preset) else { return nil }
        let out = FileManager.default.temporaryDirectory.appendingPathComponent("seed-\(UUID().uuidString.prefix(6)).\(ext)")
        s.outputURL = out; s.outputFileType = type
        guard await ExportGuard.run(s) else { return nil }
        defer { try? FileManager.default.removeItem(at: out) }
        return try? Data(contentsOf: out)
    }
}

private extension Optional {
    func asyncMap<T>(_ f: (Wrapped) async -> T) async -> T? { if let w = self { return await f(w) }; return nil }
}

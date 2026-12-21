import Foundation
import AVFoundation
import UniformTypeIdentifiers

/// The three quick jobs on a video that finish inside the Share sheet (21 Dec): smaller, no sound, only the sound. Apple's
/// own exporter does the work outside this process, so a long video doesn't run into the share sheet's small memory limit.
/// In `Shared` so the app's tests can check what it makes.
enum ShareVideo {
    enum Job: String, CaseIterable, Identifiable {
        case smaller, silent, sound
        var id: String { rawValue }
        var title: String {
            switch self {
            case .smaller: return "Make it smaller to send"
            case .silent: return "Remove the sound"
            case .sound: return "Keep only the sound"
            }
        }
        var icon: String {
            switch self {
            case .smaller: return "arrow.down.right.and.arrow.up.left"
            case .silent: return "speaker.slash.fill"
            case .sound: return "waveform"
            }
        }
    }
    enum Problem: Error, Equatable {
        case noSound, alreadySmall, unreadable
        var words: String {
            switch self {
            case .noSound: return "This video has no sound."
            case .alreadySmall: return "It's already as small as it gets without looking worse."
            case .unreadable: return "This video couldn't be read here. Open it in Tenzy instead."
            }
        }
    }

    static func isVideo(_ u: URL) -> Bool { UTType(filenameExtension: u.pathExtension)?.conforms(to: .movie) == true }
    static func bytes(_ u: URL) -> Int64 { Int64((try? u.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }

    static func run(_ job: Job, on src: URL, in dir: URL, progress: @escaping @Sendable (Double) -> Void = { _ in }) async -> Result<URL, Problem> {
        let asset = AVURLAsset(url: src)
        guard let video = try? await asset.loadTracks(withMediaType: .video).first,
              let length = try? await asset.load(.duration), length.seconds > 0 else { return .failure(.unreadable) }
        let sounds = (try? await asset.loadTracks(withMediaType: .audio)) ?? []
        let base = src.deletingPathExtension().lastPathComponent
        // A folder of its own, so the file keeps its plain name even when two shared videos are called the same.
        let own = dir.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try? FileManager.default.createDirectory(at: own, withIntermediateDirectories: true)

        switch job {
        case .sound:
            guard !sounds.isEmpty else { return .failure(.noSound) }
            let out = own.appendingPathComponent(base + ".m4a")
            return await export(asset, AVAssetExportPresetAppleM4A, to: out, as: .m4a, progress) ? .success(out) : .failure(.unreadable)
        case .silent:
            guard !sounds.isEmpty else { return .failure(.noSound) }
            // The picture is copied, not made again: same quality, seconds even for a long video.
            let mix = AVMutableComposition()
            guard let track = mix.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid),
                  let range = try? await video.load(.timeRange), let turn = try? await video.load(.preferredTransform),
                  (try? track.insertTimeRange(range, of: video, at: .zero)) != nil else { return .failure(.unreadable) }
            track.preferredTransform = turn
            let out = own.appendingPathComponent(base + ".mov")
            return await export(mix, AVAssetExportPresetPassthrough, to: out, as: .mov, progress) ? .success(out) : .failure(.unreadable)
        case .smaller:
            guard let size = try? await video.load(.naturalSize) else { return .failure(.unreadable) }
            let out = own.appendingPathComponent(base + ".mp4")
            let preset = max(size.width, size.height) > 1280 ? AVAssetExportPreset1280x720 : AVAssetExportPreset960x540
            guard await export(asset, preset, to: out, as: .mp4, progress) else { return .failure(.unreadable) }
            // Never hand back a file that isn't clearly smaller.
            guard bytes(out) > 0, Double(bytes(out)) < 0.9 * Double(bytes(src)) else {
                try? FileManager.default.removeItem(at: own)
                return .failure(.alreadySmall)
            }
            return .success(out)
        }
    }

    private static func export(_ asset: AVAsset, _ preset: String, to out: URL, as type: AVFileType, _ progress: @escaping @Sendable (Double) -> Void) async -> Bool {
        guard let s = AVAssetExportSession(asset: asset, presetName: preset) else { return false }
        s.shouldOptimizeForNetworkUse = true
        let watch = Task {
            for await state in s.states(updateInterval: 0.4) {
                if case .exporting(let p) = state { progress(p.fractionCompleted) }
            }
        }
        defer { watch.cancel() }
        do { try await s.export(to: out, as: type); return true } catch { return false }
    }
}

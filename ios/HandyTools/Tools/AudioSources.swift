import SwiftUI
import PhotosUI
import AVFoundation

/// "From my videos": every audio tool takes the sound from videos in the Photos library, not only from Files —
/// a voice memo filmed on the phone, a screen recording, a lecture. Picked videos are copied in and named
/// "Video 1", "Video 2"… so they read well in the tool's list. Shown beside each audio tool's Files button.
struct FromVideosButton: View {
    var title = "From my videos"
    var multiple = false
    var primary = false
    let onURLs: ([URL]) -> Void

    @State private var items: [PhotosPickerItem] = []
    @State private var loading = false

    var body: some View {
        let label = HStack(spacing: 6) {
            if loading { ProgressView().controlSize(.small) } else { Image(systemName: "video") }
            Text(L(loading ? "Getting the videos…" : title))
        }.frame(maxWidth: .infinity)
        Group {
            if primary {
                TenzyPhotosPicker(selection: $items, maxSelectionCount: 50, matching: .videos) { label }.primaryButton()
            } else {
                TenzyPhotosPicker(selection: $items, maxSelectionCount: 50, matching: .videos) { label }.secondaryButton()
            }
        }
        .disabled(loading)
        .accessibilityIdentifier("audio-from-videos")
        .onChange(of: items) { _, picked in
            guard !picked.isEmpty else { return }
            items = []; loading = true
            Task {
                var urls: [URL] = []
                for (i, it) in picked.enumerated() {
                    guard let m = await it.loadMovie() else { continue }
                    let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
                    try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
                    let named = dir.appendingPathComponent("\(L("Video")) \(i + 1).\(m.url.pathExtension.isEmpty ? "mov" : m.url.pathExtension)")
                    if (try? FileManager.default.moveItem(at: m.url, to: named)) != nil { urls.append(named) } else { urls.append(m.url) }
                }
                await MainActor.run { loading = false; if urls.isEmpty { return }
                    // One at a time: the first opens, the rest wait in line on the page.
                    if multiple { onURLs(urls) } else { PickLine.open(urls) { onURLs([$0]) } }
                }
            }
        }
    }
}

/// "Record now" and "Hear it on a sample": every audio tool can start without a file. 10 Dec, on Manan's iPhone: the
/// voice changer, clean-up, trim, shrink and convert pages only offered Files and videos, so a person with no
/// recording at hand never saw the tool work. Record makes a voice memo right there; the sample is a short line
/// spoken by the phone's own voice, made offline, so the tool shows what it does in one tap.
struct RecordOrSampleRow: View {
    var sampleLine = "Hi, this is Tenzy. Here's a quick sample so you can hear what this tool does to a voice."
    let took: (URL) -> Void

    @StateObject private var rec = QuickRecorder()
    @State private var problem: String?
    @State private var making = false

    var body: some View {
        VStack(spacing: HandySpacing.s8) {
            HStack(spacing: HandySpacing.s8) {
                Button {
                    if rec.running {
                        if let u = rec.stop() { took(u) }
                    } else {
                        problem = nil
                        rec.start { p in problem = L(MicCheck.text(p)) }
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: rec.running ? "stop.circle.fill" : "mic.fill")
                        Text(rec.running ? L("Stop") : L("Record now"))
                        if rec.running { RecordingClock(since: rec.startedAt) }
                    }.frame(maxWidth: .infinity)
                }
                .secondaryButton()
                .accessibilityIdentifier("audio-record-now")
                Button {
                    making = true
                    Task {
                        let u = await SpokenSample.make(L(sampleLine))
                        making = false
                        if let u { took(u) } else { problem = L("Couldn't make the sample — try Record now instead.") }
                    }
                } label: {
                    HStack(spacing: 6) {
                        if making { ProgressView().controlSize(.small) } else { Image(systemName: "waveform") }
                        Text(L("Try a sample"))
                    }.frame(maxWidth: .infinity)
                }
                .secondaryButton()
                .disabled(making || rec.running)
                .accessibilityIdentifier("audio-try-sample")
            }
            if rec.running, rec.silent { MicSilence() }
            if rec.interrupted { Text(L(MicCheck.cut)).font(HandyFont.caption).foregroundStyle(HandyColor.amber) }
            if let problem { SayText(problem).font(HandyFont.caption).foregroundStyle(HandyColor.amber).multilineTextAlignment(.center) }
        }
        .onDisappear { if rec.running { _ = rec.stop() } }
    }
}

/// A line spoken by the phone's own voice, written to an .m4a — offline, no download.
enum SpokenSample {
    @MainActor private static var memo: [String: URL] = [:]
    @MainActor private static let synth = AVSpeechSynthesizer()

    @MainActor static func make(_ text: String) async -> URL? {
        if let u = memo[text], FileManager.default.fileExists(atPath: u.path) { return u }
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = AVSpeechSynthesisVoice(language: Localizer.shared.language) ?? AVSpeechSynthesisVoice(language: "en-US")
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(L("Sample")) \(UUID().uuidString.prefix(4)).caf")
        let box = Box()
        let said = Once<Bool>()
        do {
            var finished = false
            synth.write(utterance) { buffer in
                guard !finished else { return }
                guard let pcm = buffer as? AVAudioPCMBuffer else { return }
                if pcm.frameLength == 0 {
                    finished = true; box.file = nil; said.finish(box.wrote); return
                }
                if box.file == nil { box.file = try? AVAudioFile(forWriting: url, settings: pcm.format.settings, commonFormat: pcm.format.commonFormat, interleaved: pcm.format.isInterleaved) }
                if (try? box.file?.write(from: pcm)) != nil { box.wrote = true }
            }
        }
        // The phone's voice service can stop answering (9 Dec).
        guard await Deadline.wait(for: .speech, 20, { await said.value(ifStopped: false) }) == true else { synth.stopSpeaking(at: .immediate); return nil }
        memo[text] = url
        return url
    }
    private final class Box { var file: AVAudioFile?; var wrote = false }
}

/// Said under a recording for as long as nothing at all comes in.
struct MicSilence: View {
    var body: some View {
        Label(MicCheck.text(.silent), systemImage: "mic.slash.fill").font(HandyFont.caption).foregroundStyle(HandyColor.amber)
            .fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("mic-silent")
    }
}

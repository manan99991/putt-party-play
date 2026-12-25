import SwiftUI
import AVFoundation
import CoreMedia
import UIKit

/// Plays an old video (DVD VOB, MPEG-2, WMV, Flash, RealVideo, DivX, camcorder) straight away: `LegacyVideoDecoder` hands
/// decoded pictures and sound on the fly and an `AVSampleBufferRenderSynchronizer` plays them in step — so Open starts
/// within a second or two, never a blocking "converting…" wait. Making a saveable MP4 is a separate job, run only when the
/// person taps Save or share. Nothing leaves the phone. (18 Dec, Manan's .vob that sat on "converting".)
final class LegacyPlayer: ObservableObject {
    @Published private(set) var state: State = .loading
    enum State { case loading, playing, paused, ended, failed }

    let synchronizer = AVSampleBufferRenderSynchronizer()
    let displayLayer = AVSampleBufferDisplayLayer()
    // iOS 17+ wants the layer's own renderer for enqueueing off the main thread (the decode pump runs on a background queue).
    private var videoRenderer: AVSampleBufferVideoRenderer { displayLayer.sampleBufferRenderer }
    private let audioRenderer = AVSampleBufferAudioRenderer()
    private let url: URL
    /// The decode loop has this queue to itself for as long as the page is open. 21 Dec: Pause and Stop used to wait their turn
    /// on this same queue, so they did nothing until the video was over; now they are messages the loop reads as it goes.
    private let queue = DispatchQueue(label: "tenzy.legacy.play", qos: .userInitiated)
    private let lock = NSLock()
    private var running = false, wantsPlay = true, jump: Double?, stateNow: State = .loading

    /// The file's length in seconds (0 until it's open, or when the file doesn't say).
    @Published private(set) var duration = 0.0
    /// Where playback is now.
    var position: Double {
        lock.lock(); let j = jump; lock.unlock()
        let t = j ?? synchronizer.currentTime().seconds
        return t.isFinite ? max(0, duration > 0 ? min(t, duration) : t) : 0
    }

    init(url: URL) {
        self.url = url
        displayLayer.videoGravity = .resizeAspect
        synchronizer.addRenderer(displayLayer.sampleBufferRenderer)
        synchronizer.addRenderer(audioRenderer)
    }

    private func locked<T>(_ f: () -> T) -> T { lock.lock(); defer { lock.unlock() }; return f() }
    private func set(_ s: State) { locked { stateNow = s }; DispatchQueue.main.async { self.state = s } }

    func start() {
        guard locked({ let go = !running; running = true; return go }) else { return }
        queue.async { [weak self] in self?.play() }
    }

    func stop() {
        locked { running = false }
        synchronizer.setRate(0, time: .invalid)
    }

    func toggle() {
        switch locked({ stateNow }) {
        case .playing: locked { wantsPlay = false }; synchronizer.setRate(0, time: .invalid); set(.paused)
        case .paused: locked { wantsPlay = true }; synchronizer.setRate(1, time: .invalid); set(.playing)
        case .ended: locked { wantsPlay = true }; seek(to: 0)
        default: break
        }
    }

    /// Goes to a moment; the picture there shows even while paused. Several in a row (a finger on the bar) keep only the last.
    func seek(to seconds: Double) { locked { jump = max(0, seconds) } }

    /// Pulls one sample at a time and hands it to the renderer it belongs to, never decoding ahead of what the renderers can
    /// take (so memory stays small and the two stay in step). Stays on after the end, ready to jump back.
    private func play() {
        let dec: LegacyVideoDecoder
        do { dec = try LegacyVideoDecoder(url: url) } catch { set(.failed); return }
        let length = dec.duration
        DispatchQueue.main.async { self.duration = length }
        let vr = videoRenderer
        var video: CMSampleBuffer?, audio: CMSampleBuffer?, drained = false, saw = false, ended = false
        synchronizer.setRate(1, time: .zero); set(.playing)
        while locked({ running }) {
            if let to = locked({ jump }) {
                synchronizer.setRate(0, time: CMTime(seconds: to, preferredTimescale: 600))
                vr.flush(); audioRenderer.flush()
                video = nil; audio = nil; drained = false; ended = false
                dec.seek(to: to)
                let go = locked { () -> Bool in if jump == to { jump = nil }; return wantsPlay }
                synchronizer.setRate(go ? 1 : 0, time: CMTime(seconds: to, preferredTimescale: 600))
                set(go ? .playing : .paused)
            }
            if let v = video, vr.isReadyForMoreMediaData { vr.enqueue(v); video = nil; saw = true }
            if let a = audio, audioRenderer.isReadyForMoreMediaData { audioRenderer.enqueue(a); audio = nil }
            if video != nil || audio != nil { usleep(4_000); continue }      // wait for the renderers to drain
            if drained {
                if !saw { set(.failed); break }
                // The tail plays out, then "ended": the loop waits here for a jump back.
                if !ended, length <= 0 || synchronizer.currentTime().seconds >= length - 0.15 { ended = true; synchronizer.setRate(0, time: .invalid); set(.ended) }
                usleep(25_000); continue
            }
            switch dec.next() {
            case .video(let s): video = s
            case .audio(let s): audio = s
            case .end: drained = true
            }
        }
        vr.flush(); audioRenderer.flush()
    }
}

/// The bar under an old video: drag to any moment, with the time played and the length.
struct LegacyScrubber: View {
    @ObservedObject var player: LegacyPlayer
    @State private var held: Double?
    var body: some View {
        if player.duration > 0 {
            TimelineView(.periodic(from: .now, by: 0.25)) { _ in
                let at = held ?? player.position
                HStack(spacing: HandySpacing.s8) {
                    Text(RecordingClock.text(at)).accessibilityIdentifier("legacy-at")
                    Slider(value: Binding(get: { at }, set: { held = $0; player.seek(to: $0) }), in: 0...player.duration) { editing in if !editing { held = nil } }
                        .tint(HandyColor.accent).accessibilityLabel(L("Position")).accessibilityIdentifier("legacy-scrubber")
                    Text(RecordingClock.text(player.duration))
                }
                .font(HandyFont.caption.monospacedDigit()).foregroundStyle(HandyColor.textSecondary)
            }
        }
    }
}

/// The view that hosts the live picture: a UIView backed by the display layer, sized to fit.
struct LegacyPlayerSurface: UIViewRepresentable {
    let player: LegacyPlayer
    func makeUIView(context: Context) -> PlayerUIView { PlayerUIView(layer: player.displayLayer) }
    func updateUIView(_ uiView: PlayerUIView, context: Context) {}

    final class PlayerUIView: UIView {
        private let display: AVSampleBufferDisplayLayer
        init(layer: AVSampleBufferDisplayLayer) {
            self.display = layer
            super.init(frame: .zero)
            backgroundColor = .black
            self.layer.addSublayer(display)
        }
        required init?(coder: NSCoder) { fatalError() }
        override func layoutSubviews() { super.layoutSubviews(); display.frame = bounds }
    }
}

/// Open, for an old video: it plays here at once, with a play/pause tap and a button to keep it as an MP4 (converted in the
/// background, with its own progress). If the file can't be read at all, `fallback` — never a dead end, never a blocking wait.
struct LegacyVideoPlayerView<Fallback: View>: View {
    let source: URL
    let kind: String
    @ViewBuilder var fallback: () -> Fallback
    @StateObject private var player: LegacyPlayer

    init(source: URL, kind: String, @ViewBuilder fallback: @escaping () -> Fallback) {
        self.source = source; self.kind = kind; self.fallback = fallback
        _player = StateObject(wrappedValue: LegacyPlayer(url: source))
    }

    var body: some View {
        Group {
            if player.state == .failed { fallback() }
            else {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    ZStack {
                        Color.black
                        LegacyPlayerSurface(player: player)
                        if player.state == .loading { ProgressView().tint(.white) }
                        if player.state == .paused || player.state == .ended {
                            Image(systemName: player.state == .ended ? "arrow.counterclockwise.circle.fill" : "play.circle.fill")
                                .font(.system(size: 54)).foregroundStyle(.white.opacity(0.9))
                        }
                    }
                    .aspectRatio(16.0 / 9.0, contentMode: .fit)
                    .frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .contentShape(Rectangle())
                    .onTapGesture { player.toggle() }
                    .accessibilityIdentifier("legacy-player")
                    .accessibilityAddTraits(.isButton)
                    .accessibilityLabel(player.state == .playing ? L("Pause") : L("Play"))

                    LegacyScrubber(player: player)
                    Button { player.toggle() } label: {
                        Label(L(player.state == .playing ? "Pause" : player.state == .ended ? "Play again" : "Play"),
                              systemImage: player.state == .playing ? "pause.fill" : "play.fill").frame(maxWidth: .infinity)
                    }.secondaryButton().accessibilityIdentifier("legacy-playpause")

                    Text(L("Playing straight from the file on your phone — nothing to wait for. Save it as an MP4 to keep or share it anywhere."))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    LegacySaveButton(source: source)
                }
                .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier("legacy-view")
            }
        }
        .task { player.start() }
        .onDisappear { player.stop() }
    }
}

/// Keep the old video as an ordinary MP4. The convert runs only on a tap (not while merely viewing), with real progress and
/// the time left; then Save or share. The player keeps playing meanwhile.
struct LegacySaveButton: View {
    let source: URL
    @State private var mp4: URL?
    @State private var progress: Double?
    @State private var started = Date()
    @State private var failed = false
    @State private var cancel = ConvertVideoCard.CancelFlag()

    var body: some View {
        if let mp4 {
            ShareButton(item: mp4) { Label(L("Save or share the MP4"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                .primaryButton().accessibilityIdentifier("legacy-saveshare")
        } else if let progress {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Getting a saveable MP4 ready…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                ProgressView(value: progress)
                TimelineView(.periodic(from: started, by: 1)) { ctx in
                    Text(left(ctx.date, progress)).font(HandyFont.caption.monospacedDigit()).foregroundStyle(HandyColor.textSecondary)
                }
            }.accessibilityIdentifier("legacy-saving")
        } else if failed {
            EmptyView()
        } else {
            Button { convert() } label: {
                Label(L("Save or share the MP4"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity)
            }.primaryButton().accessibilityIdentifier("legacy-saveshare")
        }
    }

    private func left(_ now: Date, _ p: Double) -> String {
        let spent = now.timeIntervalSince(started)
        guard p > 0.03 else { return L("Starting…") }
        let rest = max(1, spent / p - spent)
        return Duration.seconds(rest).formatted(.units(allowed: [.hours, .minutes, .seconds], width: .abbreviated, maximumUnitCount: 2)) + " " + L("left")
    }

    private func convert() {
        let out = LegacyVideo.cachedOutput(for: source)
        if FileManager.default.fileExists(atPath: out.path) { mp4 = out; return }
        progress = 0; started = Date(); cancel = ConvertVideoCard.CancelFlag()
        let flag = cancel, src = source
        Task {
            let ok: Bool = await Task.detached(priority: .userInitiated) {
                do { try LegacyVideo.convert(src, to: out, progress: { p in Task { @MainActor in progress = p } }, cancelled: { flag.on }); return true }
                catch { return false }
            }.value
            if ok { mp4 = out } else { progress = nil; failed = true }
        }
    }
}

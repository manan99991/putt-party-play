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
    // Every AV operation and the decode pump run on this one queue, so they never race; state is published on main.
    private let queue = DispatchQueue(label: "tenzy.legacy.play")
    private var running = false
    private var sawVideo = false

    init(url: URL) {
        self.url = url
        displayLayer.videoGravity = .resizeAspect
        synchronizer.addRenderer(displayLayer.sampleBufferRenderer)
        synchronizer.addRenderer(audioRenderer)
    }

    private func publish(_ s: State) { DispatchQueue.main.async { self.state = s } }

    func start() {
        queue.async { [weak self] in
            guard let self, !self.running else { return }
            self.running = true
            self.open()
        }
    }

    func stop() {
        queue.async { [weak self] in
            guard let self else { return }
            self.running = false
            self.synchronizer.setRate(0, time: self.synchronizer.currentTime())
            self.videoRenderer.flush()
            self.audioRenderer.flush()
        }
    }

    func toggle() {
        queue.async { [weak self] in
            guard let self else { return }
            switch self.stateNow {
            case .playing: self.synchronizer.setRate(0, time: self.synchronizer.currentTime()); self.stateNow = .paused; self.publish(.paused)
            case .paused: self.synchronizer.setRate(1, time: self.synchronizer.currentTime()); self.stateNow = .playing; self.publish(.playing)
            case .ended: self.restart()
            default: break
            }
        }
    }

    // The player's own copy of the state, read and written only on `queue` (so toggle/open don't race the published copy).
    private var stateNow: State = .loading

    private func restart() {
        running = false
        synchronizer.setRate(0, time: synchronizer.currentTime())
        videoRenderer.flush(); audioRenderer.flush()
        sawVideo = false
        stateNow = .loading; publish(.loading)
        running = true
        open()
    }

    private func open() {
        let dec: LegacyVideoDecoder
        do { dec = try LegacyVideoDecoder(url: url) } catch { stateNow = .failed; publish(.failed); return }
        synchronizer.setRate(1, time: .zero)
        stateNow = .playing; publish(.playing)
        pumpLoop(dec)
    }

    /// Pulls one sample at a time and hands it to the renderer it belongs to, never decoding ahead of what the renderers
    /// can take (so memory stays small and the two stay in step). Runs on the background queue, so a slow decode never
    /// freezes the screen.
    private func pumpLoop(_ dec: LegacyVideoDecoder) {
        var pendingVideo: CMSampleBuffer?
        var pendingAudio: CMSampleBuffer?
        var ended = false
        let vr = videoRenderer
        while running {
            if let v = pendingVideo, vr.isReadyForMoreMediaData { vr.enqueue(v); pendingVideo = nil; sawVideo = true }
            if let a = pendingAudio, audioRenderer.isReadyForMoreMediaData { audioRenderer.enqueue(a); pendingAudio = nil }
            if pendingVideo != nil || pendingAudio != nil { usleep(4_000); continue }   // wait for the renderers to drain
            if ended { break }
            switch dec.next() {
            case .video(let s): pendingVideo = s
            case .audio(let s): pendingAudio = s
            case .end: ended = true
            }
        }
        guard ended, running else { return }
        // Let the queued tail play out, then show "ended" so the person can replay.
        queue.asyncAfter(deadline: .now() + 0.4) { [weak self] in
            guard let self, self.running else { return }
            if self.stateNow == .playing || self.stateNow == .paused {
                self.stateNow = self.sawVideo ? .ended : .failed; self.publish(self.stateNow)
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
            ShareLink(item: mp4) { Label(L("Save or share the MP4"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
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

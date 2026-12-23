import SwiftUI
import AVFoundation
import UniformTypeIdentifiers

/// Trim & Fade. 4 Dec rebuild after review ("thin, blocks long files, junk error"):
/// - any length: the engine streams, nothing is refused for being long;
/// - the clip opens as a real waveform with two drag handles, already trimmed of quiet ends;
/// - smart fixes say what they'll do before you tap: "23 long pauses · saves 4:12", "+6 dB, steady";
/// - hear the cut points straight from the waveform, then hear the finished clip before Save / Share.
struct AudioEditView: View {
    enum Ends: String, CaseIterable, Identifiable {
        case cut, soft, slow
        var id: String { rawValue }
        var title: String { self == .cut ? "Hard cut" : self == .soft ? "Soft fade" : "Slow fade" }
        var seconds: (Double, Double) { self == .cut ? (0, 0) : self == .soft ? (0.4, 1.2) : (2, 4) }
    }

    @Kept("AudioEditView.sourceURL") private var sourceURL: URL?
    @Kept("AudioEditView.fileName") private var fileName = "Audio"
    @Kept("AudioEditView.total") private var total: Double = 0
    @Kept("AudioEditView.start") private var start: Double = 0
    @Kept("AudioEditView.end") private var end: Double = 0
    @Kept("AudioEditView.analysis") private var analysis: AudioEdit.Analysis?
    @Kept("AudioEditView.bars") private var bars: [Float] = []
    @Kept("AudioEditView.reading") private var reading: Double = 0
    @Kept("AudioEditView.autoNote") private var autoNote: String?
    @Kept("AudioEditView.cutPauses") private var cutPauses = false
    @Kept("AudioEditView.evenVolume") private var evenVolume = false
    @Kept("AudioEditView.ends") private var ends: Ends = .soft
    @Kept("AudioEditView.format") private var format: AudioConvert.Format = .m4a
    @Kept("AudioEditView.cutOut") private var cutOut = false            // the chosen part goes, the rest stays
    @Kept("AudioEditView.progress") private var progress: Double = 0
    @Kept("AudioEditView.working") private var working = false
    @Kept("AudioEditView.runTask") private var runTask: Task<Void, Never>?
    @Kept("AudioEditView.resultURL") private var resultURL: URL?
    @Kept("AudioEditView.resultFacts") private var resultFacts: [String] = []
    @Kept("AudioEditView.errorText") private var errorText: String?
    @State private var showFiles = false
    @Kept("AudioEditView.job") private var job: Task<Void, Never>?
    @StateObject private var player = SlicePlayer()

    private let outputFormats: [AudioConvert.Format] = [.m4a, .wav]

    var body: some View {
        ToolPage(title: "Trim & Fade",
                 subtitle: "Keep the part you want, cut the long pauses, make it sound even.",
                 working: working) {
            VStack(spacing: HandySpacing.s16) {
                if sourceURL == nil { pickCard } else { editor }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .keepsWork("AudioEditView", page: "audioedit", title: "Trim & Fade", has: sourceURL != nil)
        .toolFiles(isPresented: $showFiles, accepts: [.audio, .movie, .mpeg4Movie]) { load($0) }
        .handoff("audioedit") { p in if let u = ToolHandoff.fileURL(p) { load(u) } }
        .onDisappear { player.stop() }
    }

    // MARK: - Pick

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "waveform.badge.minus").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Pick a recording, song or video. Tenzy trims the quiet ends for you, finds the long pauses and evens out the volume."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Text(L("Any length. Stays on your phone."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Button { showFiles = true } label: {
                Label(L("Choose audio or video"), systemImage: "folder").frame(maxWidth: .infinity)
            }.primaryButton()
            PickAnyFileButton(accepts: [.audio, .movie, .mpeg4Movie]) { load($0) }
            FromVideosButton { if let u = $0.first { load(u) } }
            RecordOrSampleRow { load($0) }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    // MARK: - Editor

    private var editor: some View {
        VStack(spacing: HandySpacing.s12) {
            fileRow
            if let e = errorText { errorCard(e) }
            if analysis == nil, errorText == nil {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    TrimWave(bars: Array(repeating: 0.08, count: 64), total: 1, start: .constant(0), end: .constant(1),
                             cuts: [], playhead: nil, enabled: false)
                        .frame(height: 112).redacted(reason: .placeholder)
                    ToolProgressBar(value: reading, label: "Reading the sound…")
                }
                .cardStyle(padding: HandySpacing.s12)
            }
            if analysis != nil {
                waveCard
                fixesCard
                if let url = resultURL { result(url) } else {
                    Button { run() } label: {
                        Label(L("Make the clip"), systemImage: "scissors").frame(maxWidth: .infinity)
                    }
                    .primaryButton().disabled(working)
                    .accessibilityIdentifier("audioedit-make")
                    if working { ToolProgressBar(value: progress, label: "Making your clip…") ; StopJob { stop() } }
                }
            }
        }
    }

    private var fileRow: some View {
        HStack(spacing: HandySpacing.s8) {
            Image(systemName: "waveform").foregroundStyle(HandyColor.accent)
            Text(fileName).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                .lineLimit(1).truncationMode(.middle)
            Spacer(minLength: 4)
            if total > 0 {
                Text(Self.clock(total)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).monospacedDigit()
            }
            Button(L("Change")) { reset() }.textButton().font(HandyFont.caption)
        }
        .padding(HandySpacing.s12)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
    }

    private func errorCard(_ e: String) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L(e), systemImage: "exclamationmark.triangle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.amber)
                .fixedSize(horizontal: false, vertical: true)
            Button(L("Pick another file")) { reset(); showFiles = true }.secondaryButton()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: Waveform

    private var pauses: [Range<Double>] {
        guard let a = analysis else { return [] }
        return cutOut ? a.pauses(from: 0, to: start) + a.pauses(from: end, to: total) : a.pauses(from: start, to: end)
    }
    /// How long what's kept is, before the pauses come out.
    private var keptLength: Double { cutOut ? max(0, total - (end - start)) : end - start }

    private var waveCard: some View {
        let cuts = cutPauses ? pauses : []
        let saved = cuts.reduce(0) { $0 + ($1.upperBound - $1.lowerBound) }
        let newLength = max(0, keptLength - saved)
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Segments("", selection: $cutOut) {
                Text(L("Keep this part")).tag(false)
                Text(L("Cut this part out")).tag(true)
            }
            .accessibilityIdentifier("audioedit-cutout")
            .onChange(of: cutOut) { _, out in
                // Nothing would be left if the whole recording is chosen: start with the middle of it.
                if out { autoNote = nil }
                if out, start < 0.5, end > total - 0.5 { start = total * 0.4; end = total * 0.6 }
                edited()
            }
            TrimWave(bars: bars, total: total, start: $start, end: $end, cuts: cuts,
                     playhead: player.now, enabled: !working, takesOut: cutOut)
                .frame(height: 112)
                .onChange(of: start) { _, _ in edited() }
                .onChange(of: end) { _, _ in edited() }
            HStack(spacing: HandySpacing.s8) {
                nudger(value: $start, label: "Start", lo: 0, hi: end - 0.5)
                Spacer(minLength: 0)
                Button { listen() } label: {
                    Image(systemName: player.now == nil ? "play.fill" : "stop.fill")
                        .font(.nunito(size: 18, weight: .semibold)).foregroundStyle(HandyColor.onAccent)
                        .frame(width: 48, height: 48).background(HandyColor.accent, in: Circle())
                }
                .accessibilityLabel(L(player.now == nil ? (cutOut ? "Play the part you're cutting out" : "Play the part you're keeping") : "Stop"))
                Spacer(minLength: 0)
                nudger(value: $end, label: "End", lo: start + 0.5, hi: total)
            }
            if let note = autoNote {
                HStack(spacing: 6) {
                    Image(systemName: "sparkles").foregroundStyle(HandyColor.accent)
                    SayText(note).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 4)
                    Button(L("Undo")) { start = 0; end = total; autoNote = nil }.textButton().font(HandyFont.micro)
                }
            }
            HStack {
                Text("\(L("New length")) \(Self.clock(newLength))")
                    .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                Spacer()
                if total - newLength >= 1 {
                    Text("\(L("was")) \(Self.clock(total)) · −\(Self.clock(total - newLength))")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                }
            }
            .monospacedDigit()
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    private func nudger(value: Binding<Double>, label: String, lo: Double, hi: Double) -> some View {
        HStack(spacing: 2) {
            Button { value.wrappedValue = max(lo, value.wrappedValue - 0.5) } label: {
                Image(systemName: "minus").frame(width: 32, height: 44)
            }
            .buttonRepeatBehavior(.enabled)
            .accessibilityLabel(L("\(label) earlier"))
            VStack(spacing: 0) {
                Text(L(label)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                Text(Self.clock(value.wrappedValue, tenths: true)).font(HandyFont.caption.weight(.semibold))
                    .foregroundStyle(HandyColor.textPrimary).monospacedDigit()
            }
            .frame(minWidth: 58)
            Button { value.wrappedValue = min(hi, value.wrappedValue + 0.5) } label: {
                Image(systemName: "plus").frame(width: 32, height: 44)
            }
            .buttonRepeatBehavior(.enabled)
            .accessibilityLabel(L("\(label) later"))
        }
        .foregroundStyle(HandyColor.accent)
        .disabled(working)
    }

    // MARK: Smart fixes

    private var fixesCard: some View {
        let p = pauses
        let saved = p.reduce(0) { $0 + ($1.upperBound - $1.lowerBound) }
        let gainDB = analysis.map { 20 * log10(Double($0.boost(from: start, to: end))) } ?? 0
        return VStack(alignment: .leading, spacing: HandySpacing.s12) {
            fixRow(on: $cutPauses, icon: "scissors", title: "Cut long pauses",
                   detail: p.isEmpty ? "No long pauses in this part."
                       : "\(p.count) \(L(p.count == 1 ? "pause" : "pauses")) over half a second · \(L("saves")) \(Self.clock(saved)). \(L("A short breath is kept."))",
                   enabled: !p.isEmpty)
                .accessibilityIdentifier("audioedit-silence")
            Divider()
            fixRow(on: $evenVolume, icon: "speaker.wave.2.fill", title: "Even out the volume",
                   detail: abs(gainDB) < 1 ? "Already at a clear, steady level."
                       : gainDB > 0 ? "\(L("Makes it")) +\(Int(gainDB.rounded())) dB \(L("louder, with peaks kept soft."))"
                       : "\(L("Brings it down")) \(Int((-gainDB).rounded())) dB \(L("so it isn't harsh."))",
                   enabled: abs(gainDB) >= 1)
            Divider()
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Start and end")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Segments("", selection: $ends) { ForEach(Ends.allCases) { Text(L($0.title)).tag($0) } }
                Text(L("Save as")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Segments("", selection: $format) { ForEach(outputFormats) { Text($0.title).tag($0) } }
                    .accessibilityIdentifier("audioedit-format")
                Text(L(format == .m4a ? "Small, plays everywhere." : "Full quality, larger file."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .onChange(of: cutPauses) { _, _ in clearResult() }
        .onChange(of: evenVolume) { _, _ in clearResult() }
        .onChange(of: ends) { _, _ in clearResult() }
        .onChange(of: format) { _, _ in clearResult() }
        .disabled(working)
        .cardStyle(padding: HandySpacing.s12)
    }

    private func fixRow(on: Binding<Bool>, icon: String, title: String, detail: String, enabled: Bool) -> some View {
        Toggle(isOn: Binding(get: { on.wrappedValue && enabled }, set: { on.wrappedValue = $0 })) {
            HStack(alignment: .top, spacing: HandySpacing.s12) {
                Image(systemName: icon).foregroundStyle(HandyColor.accent).frame(width: 22)
                VStack(alignment: .leading, spacing: 2) {
                    Text(L(title)).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                    Text(L(detail)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .tint(HandyColor.accent)
        .disabled(!enabled)
    }

    // MARK: Result

    private func result(_ url: URL) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("Your clip is ready. Play it, then save or share."), systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
            if !resultFacts.isEmpty {
                Text(resultFacts.map { L($0) }.joined(separator: " · "))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).monospacedDigit()
            }
            AudioPlayBar(url: url)
            KeepShare(url, tool: "Edit audio")
            Button(L("Change something")) { clearResult() }.textButton().font(HandyFont.caption)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: - Actions

    /// Stop: the page is free at once, what was picked stays, and whatever the stopped job still hands back is ignored.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progress = 0; errorText = nil; HandyHaptics.light() }

    private func load(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let took = AudioIntake.local(url) else {
            sourceURL = url; fileName = url.deletingPathExtension().lastPathComponent
            errorText = "Tenzy couldn't open that file. If it came from another app, save it to Files first and pick it from there."
            return
        }
        job?.cancel(); player.stop()
        sourceURL = took.url; fileName = took.name
        total = 0; start = 0; end = 0; analysis = nil; bars = []; reading = 0; autoNote = nil
        cutPauses = false; evenVolume = false; ends = .soft; cutOut = false
        clearResult()
        let local = took.url
        job = Task {
            let a = await AudioEdit.analyze(local) { p in Task { @MainActor in reading = p } }
            await MainActor.run {
                guard sourceURL == local else { return }
                guard let a, a.duration > 0 else {
                    errorText = AudioEdit.Failure.noAudioTrack.message; return
                }
                analysis = a; total = a.duration; bars = a.bars(90)
                let span = a.soundSpan()
                start = span.start; end = span.end
                let lead = span.start, trail = a.duration - span.end
                if lead >= 0.4 || trail >= 0.6 {
                    var parts: [String] = []
                    if lead >= 0.4 { parts.append("\(Self.secs(lead)) \(L("at the start"))") }
                    if trail >= 0.6 { parts.append("\(Self.secs(trail)) \(L("at the end"))") }
                    autoNote = "\(L("Skipped quiet:")) \(parts.joined(separator: ", "))."
                } else {
                    start = 0; end = a.duration
                }
                cutPauses = a.pauses(from: start, to: end).count >= 3
                evenVolume = abs(20 * log10(Double(a.boost(from: start, to: end)))) >= 2
                clearResult()
            }
        }
    }

    private func edited() {
        player.stop()
        clearResult()
    }

    private func listen() {
        guard let src = sourceURL else { return }
        if player.now != nil { player.stop() } else { player.play(src, from: start, to: end) }
    }

    private func reset() {
        job?.cancel(); player.stop()
        sourceURL = nil; fileName = "Audio"; total = 0; start = 0; end = 0
        analysis = nil; bars = []; autoNote = nil; clearResult()
    }

    private func clearResult() {
        resultURL = nil; resultFacts = []; progress = 0
        if analysis != nil { errorText = nil }
    }

    private func run() {
        guard let src = sourceURL, let a = analysis, end > start else { return }
        player.stop()
        working = true; errorText = nil; progress = 0
        let (fi, fo) = ends.seconds
        let p = cutPauses ? pauses : []
        let saved = p.reduce(0) { $0 + ($1.upperBound - $1.lowerBound) }
        let gainDB = evenVolume ? 20 * log10(Double(a.boost(from: start, to: end))) : 0
        let opts = AudioEdit.Options(start: start, end: end, fadeIn: fi, fadeOut: fo,
                                     removeSilence: cutPauses && !p.isEmpty, keepPause: 0.3,
                                     normalize: evenVolume, cutOut: cutOut)
        let target = format, name = safeName(fileName)
        var facts = ["\(Self.clock(max(0, keptLength - saved))) \(L("long"))"]
        if cutOut { facts.append("\(L("Cut out")) \(Self.clock(start)) – \(Self.clock(end))") }
        if !p.isEmpty { facts.append("\(p.count) \(L(p.count == 1 ? "pause cut" : "pauses cut"))") }
        if abs(gainDB) >= 1 { facts.append(String(format: "%+d dB", Int(gainDB.rounded()))) }
        if ends != .cut { facts.append(ends.title) }
        runTask = Task {
            let outcome = await AudioEdit.edit(src, options: opts, format: target, analysis: a) { v in
                Task { @MainActor in progress = v }
            }
            await MainActor.run {
                if Task.isCancelled { return }      // stopped: this result is nobody's
                working = false
                switch outcome {
                case .success(let tmp):
                    let named = ResultFile.spot("\(name)-edited.\(target.ext)")
                    resultURL = (try? FileManager.default.moveItem(at: tmp, to: named)) != nil ? named : tmp
                    resultFacts = facts
                    HandyHaptics.success()
                case .failure(let f):
                    errorText = f.message
                }
            }
        }
    }

    static func clock(_ s: Double, tenths: Bool = false) -> String {
        let s = max(0, s)
        let t = Int(s)
        let h = t / 3600, m = (t % 3600) / 60, sec = t % 60
        let base = h > 0 ? String(format: "%d:%02d:%02d", h, m, sec) : String(format: "%d:%02d", m, sec)
        return tenths && h == 0 ? base + ".\(Int((s - Double(t)) * 10))" : base
    }

    private static func secs(_ s: Double) -> String { s < 60 ? String(format: "%.1f s", s) : clock(s) }

    private func safeName(_ raw: String) -> String {
        let trimmed = raw.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "Audio" : String(trimmed.prefix(60))
    }
}

// MARK: - Waveform with drag handles

/// The clip's loudness as bars; two handles set the kept part, stretches outside it fade back, and pauses
/// that will be cut show as hollow gaps. A line follows playback.
struct TrimWave: View {
    let bars: [Float]
    let total: Double
    @Binding var start: Double
    @Binding var end: Double
    let cuts: [Range<Double>]
    let playhead: Double?
    let enabled: Bool
    var takesOut = false      // the part between the handles goes, the rest stays

    var body: some View {
        GeometryReader { g in
            let w = g.size.width, h = g.size.height
            let x = { (t: Double) -> CGFloat in total > 0 ? CGFloat(t / total) * w : 0 }
            ZStack(alignment: .topLeading) {
                Canvas { ctx, size in
                    let n = max(1, bars.count)
                    let step = size.width / CGFloat(n)
                    for (i, v) in bars.enumerated() {
                        let t = (Double(i) + 0.5) / Double(n) * total
                        let inside = (t >= start && t <= end) != takesOut
                        let cut = cuts.contains { $0.contains(t) }
                        let bh = max(3, CGFloat(v) * size.height * 0.9)
                        let r = CGRect(x: CGFloat(i) * step + step * 0.18, y: (size.height - bh) / 2,
                                       width: max(1.5, step * 0.64), height: bh)
                        let color: Color = !inside ? HandyColor.textSecondary.opacity(0.22)
                            : cut ? HandyColor.accent.opacity(0.28) : HandyColor.accent
                        ctx.fill(Path(roundedRect: r, cornerRadius: r.width / 2), with: .color(color))
                    }
                }
                // Kept-range frame.
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .stroke(HandyColor.accent.opacity(0.55), lineWidth: 1.5)
                    .frame(width: max(0, x(end) - x(start)), height: h)
                    .offset(x: x(start))
                if let p = playhead {
                    Rectangle().fill(HandyColor.textPrimary).frame(width: 2, height: h).offset(x: x(p) - 1)
                }
                handle(at: x(start), h: h, w: w, isStart: true)
                handle(at: x(end), h: h, w: w, isStart: false)
            }
            .coordinateSpace(name: "trimwave")
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(L(takesOut ? "Waveform. Drag the handles to choose the part to cut out." : "Waveform. Drag the handles to choose the part to keep."))
    }

    private func handle(at px: CGFloat, h: CGFloat, w: CGFloat, isStart: Bool) -> some View {
        Capsule()
            .fill(HandyColor.accent)
            .frame(width: 12, height: h * 0.72)
            .overlay(Capsule().fill(.white.opacity(0.85)).frame(width: 2, height: 16))
            .shadow(color: .black.opacity(0.18), radius: 3, y: 1)
            .frame(width: 44, height: h)
            .contentShape(Rectangle())
            .offset(x: px - 22)
            .gesture(DragGesture(minimumDistance: 0, coordinateSpace: .named("trimwave")).onChanged { v in
                guard enabled, w > 0, total > 0 else { return }
                let t = max(0, min(total, Double(v.location.x / w) * total))
                if isStart { start = min(t, end - 0.5) } else { end = max(t, start + 0.5) }
            })
            .allowsHitTesting(enabled)
    }
}

// MARK: - Hear the kept part

/// Plays the source between two times and reports where it is, for the waveform's playhead.
@MainActor final class SlicePlayer: ObservableObject {
    @Published var now: Double?
    private var player: AVPlayer?
    private var tick: Any?
    private var stopAt = 0.0

    func play(_ url: URL, from: Double, to: Double) {
        stop()
        try? AVAudioSession.sharedInstance().setCategory(.playback, options: [.mixWithOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
        let p = AVPlayer(url: url)
        player = p; stopAt = to; now = from
        p.seek(to: CMTime(seconds: from, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.player === p else { return }
                p.play()
                self.tick = p.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 20), queue: .main) { [weak self] t in
                    Task { @MainActor in
                        guard let self else { return }
                        if t.seconds >= self.stopAt { self.stop() } else { self.now = t.seconds }
                    }
                }
            }
        }
    }

    func stop() {
        if let t = tick { player?.removeTimeObserver(t) }
        tick = nil
        player?.pause(); player = nil
        now = nil
    }
}

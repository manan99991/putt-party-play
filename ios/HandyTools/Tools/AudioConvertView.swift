import SwiftUI
import AVFoundation
import UniformTypeIdentifiers

/// Convert an audio file between the common phone formats — M4A, WAV, AIFF or CAF — on your phone.
/// Pick a file, choose the output format (M4A is the sensible default: small and plays everywhere),
/// and convert with a live progress bar and honest time-left. You preview the result with a built-in
/// player before you ever Save or Share, and it lands straight in the share sheet. MP3 can be read but
/// not written on an iPhone, so the tool says so and steers you to M4A instead of failing silently.
struct AudioConvertView: View {
    @Kept("AudioConvertView.sourceURL") private var sourceURL: URL?
    @Kept("AudioConvertView.fileName") private var fileName = "Audio"
    @Kept("AudioConvertView.sourceIsMP3") private var sourceIsMP3 = false
    @Kept("AudioConvertView.format") private var format: AudioConvert.Format = .m4a
    @Kept("AudioConvertView.progress") private var progress: Double = 0
    @Kept("AudioConvertView.working") private var working = false
    @Kept("AudioConvertView.runTask") private var runTask: Task<Void, Never>?
    @Kept("AudioConvertView.resultURL") private var resultURL: URL?
    @Kept("AudioConvertView.errorText") private var errorText: String?
    @State private var showFiles = false
    @Kept("AudioConvertView.purpose") private var purpose: String?
    @Kept("AudioConvertView.seconds") private var seconds: Double = 0
    @Kept("AudioConvertView.sourceBytes") private var sourceBytes: Int = 0
    @Kept("AudioConvertView.resultBytes") private var resultBytes: Int = 0
    /// The source is a video: its size isn't compared with the sound's (54 MB → 14 KB "100% smaller" said nothing).
    @Kept("AudioConvertView.sourceIsVideo") private var sourceIsVideo = false
    /// The result has no sound in it (11 Dec: a screen recording made with the sound off gave a 14 KB silent file).
    @Kept("AudioConvertView.silent") private var silent = false
    // Several files at once: converted one after another, then shared together.
    @Kept("AudioConvertView.batch") private var batch: [URL] = []
    @Kept("AudioConvertView.batchDone") private var batchDone: [URL] = []
    @Kept("AudioConvertView.batchFailed") private var batchFailed = 0

    var body: some View {
        ToolPage(title: "Audio Convert",
                 subtitle: "Swap audio between M4A, WAV, AIFF and CAF — one file or a whole batch — picked by what it's for, on your phone.",
                 working: working) {
            VStack(spacing: HandySpacing.s16) {
                HowTo("audioconvert", [
                    "Choose one audio file — or several voice memos at once.",
                    "Tap what it's for (email it, GarageBand, a CD…) and the right format is picked for you.",
                    "Play the preview, then Save or Share. The size before and after is shown.",
                ])
                if !batch.isEmpty {
                    batchCard
                } else if sourceURL == nil {
                    pickCard
                } else {
                    editor
                }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .toolFilesMany(isPresented: $showFiles, accepts: [.audio, .movie]) { urls in
            if urls.count == 1 { load(urls[0]) } else { loadBatch(urls) }
        }
        .keepsWork("AudioConvertView", page: "audioconvert", title: "Audio Convert", has: sourceURL != nil || !batch.isEmpty)
        .onChange(of: format) { _, _ in clearResult() }
        .handoff("audioconvert") { p in if let u = ToolHandoff.fileURL(p) { load(u) } }
    }

    // MARK: - Pick

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            Image(systemName: "waveform.path").font(.nunito(size: 44)).foregroundStyle(HandyColor.accent)
            Text(L("Choose an audio file, then convert it to another format."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Text(L("Works with M4A, MP3, WAV, AIFF, CAF and the audio from a video. Pick several to convert them all at once."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Button { showFiles = true } label: {
                Label(L("Choose audio"), systemImage: "folder").frame(maxWidth: .infinity)
            }.primaryButton()
            PickAnyFileButton(accepts: [.audio, .movie]) { load($0) }
            FromVideosButton(multiple: true) { urls in if urls.count == 1 { load(urls[0]) } else { loadBatch(urls) } }
            RecordOrSampleRow { load($0) }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    // MARK: - Editor

    private var editor: some View {
        VStack(spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s8) {
                Image(systemName: "waveform").foregroundStyle(HandyColor.accent)
                Text(fileName).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(1).truncationMode(.middle)
                Spacer()
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(HandySpacing.s12)
            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))

            if seconds > 0 {
                Text("\(GeoFormat.duration(seconds)) · \(ByteCountFormatter.string(fromByteCount: Int64(sourceBytes), countStyle: .file)) → \(L("about")) \(ByteCountFormatter.string(fromByteCount: Int64(AudioConvert.Format.estimatedBytes(format, seconds: seconds)), countStyle: .file)) \(L("as")) \(format.ext.uppercased())")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
            }
            purposeChips
            formatPicker

            if sourceIsMP3 {
                Label(L(AudioConvert.mp3Note), systemImage: "info.circle")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            if let e = errorText {
                Text(L(e)).font(HandyFont.caption).foregroundStyle(HandyColor.danger)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            if let url = resultURL {
                result(url)
            } else {
                Button { run() } label: {
                    Label(L("Convert"), systemImage: "arrow.right.circle").frame(maxWidth: .infinity)
                }.primaryButton().disabled(working)
            }

            if working {
                ToolProgressBar(value: progress, label: "Converting to \(format.ext.uppercased())…")
                StopJob { stop() }
            }

            Button(L("Choose a different file")) { reset() }.textButton().font(HandyFont.caption)
        }
    }

    private var purposeChips: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("What's it for?")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(AudioConvert.Format.purposes, id: \.label) { p in
                    HChip(text: L(p.label), selected: purpose == p.label) { purpose = p.label; format = p.format }
                }
            }
            if let p = AudioConvert.Format.purposes.first(where: { $0.label == purpose }) {
                Text(L(p.why)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private var batchCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Text("\(batch.count) \(L("files"))").font(HandyFont.bodyStrong)
            ForEach(batch, id: \.self) { u in
                HStack {
                    Image(systemName: "waveform").foregroundStyle(HandyColor.accent)
                    Text(u.lastPathComponent).font(HandyFont.caption).lineLimit(1).truncationMode(.middle)
                }
            }
            purposeChips
            formatPicker
            if !working, !batchDone.isEmpty, batchDone.count + batchFailed == batch.count {
                Label("\(batchDone.count) \(L("converted"))" + (batchFailed > 0 ? " · \(batchFailed) \(L("couldn't be read"))" : ""), systemImage: "checkmark.circle.fill")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                AudioPlayBar(url: batchDone[0])
                KeepShare(batchDone.map(KeepItem.file), tool: "Convert audio")
            } else {
                Button { runBatch() } label: { Label("\(L("Convert all to")) \(format.ext.uppercased())", systemImage: "arrow.right.circle").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(working).accessibilityIdentifier("audio-convert-all")
            }
            if working { ToolProgressBar(value: progress, label: "\(L("Converting")) \(min(batchDone.count + batchFailed + 1, batch.count)) / \(batch.count)…") ; StopJob { stop() } }
            Button(L("Choose different files")) { batch = []; batchDone = []; batchFailed = 0 }.textButton().font(HandyFont.caption)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    /// Stop: the page is free at once, what was picked stays, and whatever the stopped job still hands back is ignored.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; progress = 0; errorText = nil; HandyHaptics.light() }

    private func loadBatch(_ urls: [URL]) {
        runTask?.cancel(); errorText = nil
        runTask = Task {
            // However many were picked, off the main thread: fifty was the most, and the rest were left out (24 Dec).
            let out = await Task.detached(priority: .userInitiated) { Self.copies(urls) }.value
            guard !Task.isCancelled else { return }
            batch = out; batchDone = []; batchFailed = 0; sourceURL = nil; clearResult()
            if out.count < urls.count { errorText = String(format: L("%d of %d files are here. The others couldn't be opened."), out.count, urls.count) }
            if out.contains(where: { $0.pathExtension.lowercased() == "mp3" }) { format = .m4a }
        }
    }
    nonisolated private static func copies(_ urls: [URL]) -> [URL] {
        var out: [URL] = []
        for url in urls {
            let access = url.startAccessingSecurityScopedResource()
            defer { if access { url.stopAccessingSecurityScopedResource() } }
            let local = FileManager.default.temporaryDirectory.appendingPathComponent("batch-\(UUID().uuidString.prefix(6))", isDirectory: true)
            try? FileManager.default.createDirectory(at: local, withIntermediateDirectories: true)
            let dest = local.appendingPathComponent(url.lastPathComponent)
            if (try? FileManager.default.copyItem(at: url, to: dest)) != nil {
                // Voice notes (Ogg-Opus) are decoded first, the same as every other audio tool does.
                if AudioIntake.isOggOpus(dest), let m4a = Transcriber.oggOpusToM4A(dest) {
                    let named = local.appendingPathComponent(AudioIntake.cleanName(url.deletingPathExtension().lastPathComponent) + ".m4a")
                    out.append((try? FileManager.default.moveItem(at: m4a, to: named)) != nil ? named : m4a)
                } else { out.append(dest) }
            }
        }
        return out
    }

    private func runBatch() {
        let list = batch, target = format
        working = true; batchDone = []; batchFailed = 0; progress = 0
        let outDir = FileManager.default.temporaryDirectory.appendingPathComponent("converted-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try? FileManager.default.createDirectory(at: outDir, withIntermediateDirectories: true)
        runTask = Task {
            for (i, src) in list.enumerated() {
                if Task.isCancelled { return }
                let outcome = await AudioConvert.convert(src, to: target) { p in
                    Task { @MainActor in progress = (Double(i) + p) / Double(list.count) }
                }
                await MainActor.run {
                    if Task.isCancelled { return }
                    switch outcome {
                    case .success(let tmp):
                        var named = outDir.appendingPathComponent("\(safeName(src.deletingPathExtension().lastPathComponent)).\(target.ext)")
                        if FileManager.default.fileExists(atPath: named.path) { named = outDir.appendingPathComponent("\(safeName(src.deletingPathExtension().lastPathComponent)) \(i + 1).\(target.ext)") }
                        batchDone.append((try? FileManager.default.moveItem(at: tmp, to: named)) != nil ? named : tmp)
                    case .failure:
                        batchFailed += 1
                    }
                }
            }
            await MainActor.run { if Task.isCancelled { return }; working = false; progress = 1; if !batchDone.isEmpty { HandyHaptics.success() } }
        }
    }

    private var formatPicker: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Convert to")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Segments("", selection: $format) {
                ForEach(AudioConvert.Format.allCases) { Text($0.title).tag($0) }
            }
            .accessibilityIdentifier("audio-format")
            Text(L(format.detail)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }
    }

    // MARK: - Result

    private func result(_ url: URL) -> some View {
        VStack(spacing: HandySpacing.s8) {
            Label(L("Converted — play it below, then save or share."), systemImage: "checkmark.circle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                .frame(maxWidth: .infinity, alignment: .leading)
            if silent {
                Label(L("There's no sound in this recording — it was made with the sound off, so this file is silent."), systemImage: "speaker.slash.fill")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.amber).frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityIdentifier("audioconvert-silent")
            }
            if resultBytes > 0, sourceIsVideo {
                Text("\(L("Just the sound:")) \(ByteCountFormatter.string(fromByteCount: Int64(resultBytes), countStyle: .file))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
            } else if resultBytes > 0, sourceBytes > 0 {
                let change = Double(resultBytes - sourceBytes) / Double(sourceBytes) * 100
                Text("\(ByteCountFormatter.string(fromByteCount: Int64(sourceBytes), countStyle: .file)) → \(ByteCountFormatter.string(fromByteCount: Int64(resultBytes), countStyle: .file)) (\(change < 0 ? "\(Int(-change.rounded()))% \(L("smaller"))" : "\(Int(change.rounded()))% \(L("bigger"))"))")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(maxWidth: .infinity, alignment: .leading)
            }
            AudioPlayBar(url: url)
            KeepShare(url, tool: "Convert audio")
            Button(L("Convert again")) { clearResult() }.textButton().font(HandyFont.caption)
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: - Actions

    private func load(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        // Copy into our own temp dir so the file stays readable after the security-scoped access ends.
        // The shared way in: kept readable, voice notes decoded, the name made readable.
        guard let took = AudioIntake.local(url) else {
            errorText = "Couldn't open that audio file."; return
        }
        let local = took.url
        sourceURL = local
        batch = []
        fileName = took.name
        sourceBytes = ((try? FileManager.default.attributesOfItem(atPath: local.path)[.size]) as? NSNumber)?.intValue ?? 0
        seconds = 0
        Task { if let d = try? await AVURLAsset(url: local).load(.duration), sourceURL == local { seconds = d.seconds.isFinite ? d.seconds : 0 } }
        sourceIsMP3 = url.pathExtension.lowercased() == "mp3"
        sourceIsVideo = ["mov", "mp4", "m4v"].contains(local.pathExtension.lowercased()) || ["mov", "mp4", "m4v"].contains(url.pathExtension.lowercased())
        if sourceIsVideo, fileName.hasPrefix("Tenzy-") || fileName.hasPrefix("Shared") { fileName = L("Video sound") }
        // A sensible default: converting an MP3? aim at M4A. Otherwise keep the current choice.
        if sourceIsMP3 { format = .m4a }
        clearResult()
    }

    private func reset() {
        sourceURL = nil; fileName = "Audio"; sourceIsMP3 = false; sourceIsVideo = false; clearResult()
    }

    private func clearResult() {
        resultURL = nil; errorText = nil; progress = 0; resultBytes = 0; silent = false
    }

    private func run() {
        guard let src = sourceURL else { return }
        working = true; errorText = nil; progress = 0
        let target = format, name = safeName(fileName)
        runTask = Task {
            let outcome = await AudioConvert.convert(src, to: target) { p in
                Task { @MainActor in progress = p }
            }
            await MainActor.run {
                if Task.isCancelled { return }      // stopped: this result is nobody's
                working = false
                switch outcome {
                case .success(let tmp):
                    // Give the shared file a friendly name instead of the random temp one.
                    let named = ResultFile.spot("\(name).\(target.ext)")
                    let final = (try? FileManager.default.moveItem(at: tmp, to: named)) != nil ? named : tmp
                    resultURL = final
                    resultBytes = ((try? FileManager.default.attributesOfItem(atPath: final.path)[.size]) as? NSNumber)?.intValue ?? 0
                    HandyHaptics.success()
                    Task { let loud = await FunnyMoment.loudness(final, hop: 0.25); if resultURL == final { silent = !loud.isEmpty && (loud.max() ?? 0) < 0.003 } }
                case .failure(let f):
                    errorText = f.message
                }
            }
        }
    }

    /// Keep the shared filename to safe characters so the temp file writes and the share sheet shows a
    /// sensible name.
    private func safeName(_ raw: String) -> String {
        let trimmed = raw.components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "Audio" : String(trimmed.prefix(60))
    }
}

/// A simple play/pause preview for a converted audio file, so the user confirms what was built before
/// it leaves the app. Plays through the speaker, resets to the start when it reaches the end, and stops
/// when the screen goes away. Shared by the audio tools (Audio Convert, Ringtone).
struct AudioPlayBar: View {
    let url: URL
    @State private var player: AVPlayer?
    @State private var playing = false

    var body: some View {
        Button {
            let p = player ?? AVPlayer(url: url)
            player = p
            if playing {
                p.pause()
                playing = false
            } else {
                let item = p.currentItem
                let pos = item?.currentTime().seconds ?? 0
                let dur = item?.duration.seconds ?? 0
                if dur > 0, pos >= dur - 0.1 { p.seek(to: .zero) }
                try? AVAudioSession.sharedInstance().setCategory(.playback, options: [.mixWithOthers])
                try? AVAudioSession.sharedInstance().setActive(true)
                p.play()
                playing = true
            }
        } label: {
            Label(playing ? L("Pause preview") : L("Play preview"),
                  systemImage: playing ? "pause.circle.fill" : "play.circle.fill").frame(maxWidth: .infinity)
        }
        .secondaryButton()
        .onDisappear { player?.pause() }
        .onReceive(NotificationCenter.default.publisher(for: .AVPlayerItemDidPlayToEndTime)) { _ in playing = false }
    }
}

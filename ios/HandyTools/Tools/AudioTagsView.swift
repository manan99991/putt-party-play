import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// Name My Audio. 4 Dec rebuild (Manan: the blank tag form was "clearly useless… lacks the wow factor").
/// Pick a file and Tenzy listens to it: a song is recognised (Shazam) and gets its real title, artist, album and the
/// official cover; a voice note or meeting is named from what's said, with a cover drawn from its own waveform.
/// You see the finished cover and name first, change anything with a tap, hear it, then save or share.
struct AudioTagsView: View {
    @State private var sourceURL: URL?
    @State private var fileName = "Audio"
    @State private var guess: AudioNamer.Guess?
    @State private var tags = AudioTags.Tags()
    @State private var step = ""
    @State private var started: Date?
    @State private var editing = false
    @State private var artPick: PhotosPickerItem?
    @State private var working = false
    @State private var resultURL: URL?
    @State private var errorText: String?
    @State private var showFiles = false
    @State private var job: Task<Void, Never>?

    var body: some View {
        ToolPage(title: "Name My Audio",
                 subtitle: "Tenzy listens, then names it and gives it a cover.",
                 working: working || (sourceURL != nil && guess == nil && errorText == nil)) {
            VStack(spacing: HandySpacing.s16) {
                if sourceURL == nil { pickCard }
                else if let e = errorText, guess == nil { problem(e) }
                else if guess == nil { listening }
                else { found }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.audio]) { res in
            if case .success(let url) = res { load(url) }
        }
        .handoff("audiotags") { p in if let u = ToolHandoff.fileURL(p) { load(u) } }
        .onChange(of: artPick) { _, item in
            guard let item else { return }
            Task {
                let data = try? await item.loadTransferable(type: Data.self)
                let jpeg = data.flatMap { UIImage(data: $0) }.flatMap { AudioTags.coverJPEG(from: $0) }
                await MainActor.run { if let jpeg { tags.artwork = jpeg; resultURL = nil } }
            }
        }
        .finishes(working, tool: "Name My Audio")
    }

    // MARK: Pick

    private var pickCard: some View {
        VStack(spacing: HandySpacing.s16) {
            HStack(spacing: -18) {
                ForEach(Array([("Song", 0x8B5CF6), ("Voice note", 0xEA580C), ("Meeting", 0x0EA5E9)].enumerated()), id: \.offset) { i, s in
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .fill(LinearGradient(colors: [Color(hex: UInt32(s.1)), Color(hex: UInt32(s.1)).opacity(0.6)], startPoint: .topLeading, endPoint: .bottomTrailing))
                        .frame(width: 84, height: 84)
                        .overlay(alignment: .bottomLeading) {
                            Text(L(s.0)).font(HandyFont.micro.weight(.bold)).foregroundStyle(.white)
                                .lineLimit(2).minimumScaleFactor(0.8).frame(maxWidth: 56, alignment: .leading).padding(8)   // the next card covers the right 18 pt ("Voice not")
                        }
                        .rotationEffect(.degrees(Double(i - 1) * 8))
                        .shadow(color: .black.opacity(0.15), radius: 6, y: 3)
                }
            }
            .padding(.top, HandySpacing.s8)
            .accessibilityHidden(true)
            Text(L("Pick a song, voice note or recording. Tenzy listens to it, then fills in the name, artist and cover for you."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Button { showFiles = true } label: {
                Label(L("Choose a song or recording"), systemImage: "folder").frame(maxWidth: .infinity)
            }.primaryButton()
            RecordOrSampleRow(sampleLine: "Reminder for Friday: pick up the dry cleaning, call the dentist, and book the table for Saturday.") { load($0) }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    // MARK: Listening

    private var listening: some View {
        VStack(spacing: HandySpacing.s16) {
            ZStack {
                RoundedRectangle(cornerRadius: 22, style: .continuous).fill(HandyColor.accent.opacity(0.12))
                TimelineView(.animation) { t in
                    let p = t.date.timeIntervalSinceReferenceDate
                    HStack(spacing: 5) {
                        ForEach(0..<14, id: \.self) { i in
                            Capsule().fill(HandyColor.accent)
                                .frame(width: 6, height: 18 + 50 * abs(sin(p * 3 + Double(i) * 0.55)))
                        }
                    }
                }
            }
            .frame(width: 220, height: 220)
            .accessibilityHidden(true)
            Text(L(step.isEmpty ? "Listening…" : step)).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
            if let s = started {
                TimelineView(.periodic(from: s, by: 1)) { t in
                    Text("\(Int(t.date.timeIntervalSince(s))) s").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).monospacedDigit()
                }
            }
            Text(fileName).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1).truncationMode(.middle)
        }
        .frame(maxWidth: .infinity)
        .cardStyle(padding: HandySpacing.s16)
    }

    private func problem(_ e: String) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Label(L(e), systemImage: "exclamationmark.triangle.fill")
                .font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
            Button(L("Pick another file")) { reset(); showFiles = true }.secondaryButton()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s12)
    }

    // MARK: Found

    private var found: some View {
        VStack(spacing: HandySpacing.s12) {
            VStack(spacing: HandySpacing.s12) {
                coverView.frame(width: 240, height: 240)
                VStack(spacing: 4) {
                    Text(tags.title.isEmpty ? fileName : tags.title)
                        .font(HandyFont.title).foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.center)
                        .accessibilityIdentifier("namer-title")
                    if !tags.artist.isEmpty {
                        Text(tags.artist).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.accent)
                    }
                    if !tags.album.isEmpty {
                        Text(tags.album).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                }
                sourceBadge
            }
            .frame(maxWidth: .infinity)
            .cardStyle(padding: HandySpacing.s16)

            if editing { editCard }

            if let url = resultURL {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Label(L("Saved into the file. Play it, then keep or share it."), systemImage: "checkmark.circle.fill")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.success)
                    AudioPlayBar(url: url)
                    KeepShare(url, tool: "Audio tags")
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .cardStyle(padding: HandySpacing.s12)
            } else {
                Button { save() } label: {
                    Label(L("Use this name and cover"), systemImage: "checkmark").frame(maxWidth: .infinity)
                }
                .primaryButton().disabled(working)
                .accessibilityIdentifier("namer-save")
                if working { ToolProgressBar(value: 0.6, label: "Saving into the file…") }
            }
            HStack {
                Button(L(editing ? "Done changing" : "Change something")) { withAnimation { editing.toggle() } }
                    .textButton().font(HandyFont.caption)
                Spacer()
                Button(L("Pick another file")) { reset() }.textButton().font(HandyFont.caption)
            }
        }
    }

    private var coverView: some View {
        ZStack {
            if let d = tags.artwork, let img = UIImage.downsampled(d, maxDimension: 720) {
                Image(uiImage: img).resizable().scaledToFill()
            } else {
                HandyColor.accent.opacity(0.15)
                Image(systemName: "music.note").font(.system(size: 64)).foregroundStyle(HandyColor.accent)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        .shadow(color: .black.opacity(0.22), radius: 16, y: 8)
        .accessibilityLabel(L("Cover art"))
    }

    @ViewBuilder private var sourceBadge: some View {
        if let g = guess {
            switch g.source {
            case .song:
                badge("Recognised as a song — real cover from Apple Music", icon: "shazam.logo")
            case .speech:
                VStack(spacing: 6) {
                    badge("Named from what's said", icon: "text.bubble")
                    if !g.heard.isEmpty {
                        Text("“\(String(g.heard.prefix(110)))\(g.heard.count > 110 ? "…" : "")”")
                            .font(HandyFont.micro).italic().foregroundStyle(HandyColor.textSecondary)
                            .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
                    }
                }
            case .date:
                badge("No words or song found — named from when it was made", icon: "calendar")
            }
        }
    }

    private func badge(_ text: String, icon: String) -> some View {
        Label(L(text), systemImage: icon)
            .font(HandyFont.micro.weight(.semibold)).foregroundStyle(HandyColor.accent)
            .padding(.horizontal, 10).padding(.vertical, 6)
            .background(HandyColor.accent.opacity(0.12), in: Capsule())
    }

    private var editCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            field("Name", $tags.title)
            field("Artist", $tags.artist)
            field("Album", $tags.album)
            HStack(spacing: HandySpacing.s8) {
                PhotosPicker(selection: $artPick, matching: .images) {
                    Label(L("Cover from Photos"), systemImage: "photo").frame(maxWidth: .infinity)
                }.secondaryButton()
                Button { newCover() } label: {
                    Label(L("New cover"), systemImage: "sparkles").frame(maxWidth: .infinity)
                }.secondaryButton()
            }
        }
        .onChange(of: tags.title) { _, _ in resultURL = nil }
        .onChange(of: tags.artist) { _, _ in resultURL = nil }
        .onChange(of: tags.album) { _, _ in resultURL = nil }
        .cardStyle(padding: HandySpacing.s12)
    }

    private func field(_ label: String, _ text: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(L(label)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            TextField(L(label), text: text)
                .font(HandyFont.body).padding(HandySpacing.s12)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        }
    }

    // MARK: Actions

    private func load(_ url: URL) {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        let local = FileManager.default.temporaryDirectory
            .appendingPathComponent("atag-\(UUID().uuidString.prefix(6)).\(url.pathExtension.isEmpty ? "m4a" : url.pathExtension)")
        job?.cancel()
        fileName = url.deletingPathExtension().lastPathComponent
        guess = nil; tags = AudioTags.Tags(); resultURL = nil; editing = false; step = ""
        guard (try? FileManager.default.copyItem(at: url, to: local)) != nil else {
            sourceURL = url
            errorText = "Tenzy couldn't open that file. If it came from another app, save it to Files first and pick it from there."
            return
        }
        sourceURL = local; errorText = nil; started = Date()
        let name = fileName
        job = Task {
            let g = await AudioNamer.guess(local, fileName: name) { s in Task { @MainActor in step = s } }
            await MainActor.run {
                guard sourceURL == local else { return }
                guess = g; tags = g.tags; started = nil
                HandyHaptics.success()
            }
        }
    }

    private func newCover() {
        let sub = tags.artist.isEmpty ? AudioNamer.dayLine(Date()) : tags.artist
        tags.artwork = AudioNamer.cover(title: tags.title.isEmpty ? fileName : tags.title, subtitle: sub, bars: [])
        resultURL = nil
    }

    private func reset() {
        job?.cancel()
        sourceURL = nil; guess = nil; tags = AudioTags.Tags(); resultURL = nil; errorText = nil; editing = false; started = nil
    }

    private func save() {
        guard let src = sourceURL else { return }
        working = true; errorText = nil
        let t = tags
        Task {
            // Videos and formats that can't carry a name are turned into M4A first (AudioTags handles the rest).
            var input = src
            if AudioTags.route(for: src) == .convert,
               case .success(let m4a) = await AudioEdit.edit(src, options: AudioEdit.Options(), format: .m4a) { input = m4a }
            let outcome = await AudioTags.write(input, tags: t)
            await MainActor.run {
                working = false
                switch outcome {
                case .success(let tmp):
                    let named = FileManager.default.temporaryDirectory.appendingPathComponent("\(AudioNamer.fileName(t)).\(tmp.pathExtension)")
                    try? FileManager.default.removeItem(at: named)
                    resultURL = (try? FileManager.default.moveItem(at: tmp, to: named)) != nil ? named : tmp
                    HandyHaptics.success()
                case .failure(let f):
                    errorText = f.message
                }
            }
        }
    }
}

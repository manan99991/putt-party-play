import SwiftUI

/// Name My Audio for a whole folder at once: every file is listened to in turn and named; names and artists can be changed in
/// the list, then all are saved together. (Until 23 Dec several files waited in line, one page each.)
struct AudioNameMany: View {
    let files: [URL]
    let again: () -> Void

    struct Row: Identifiable {
        let id = UUID(); let url: URL; let was: String
        var tags = AudioTags.Tags(); var source: AudioNamer.Source?; var failed = false
        var ready: Bool { source != nil && !failed }
    }
    @State private var rows: [Row] = []
    @State private var at = 0
    @State private var listening = false
    @State private var saving = false
    @State private var results: [URL] = []
    @State private var note: String?
    @State private var job: Task<Void, Never>?

    private var ready: Int { rows.filter(\.ready).count }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if listening || saving {
                ToolProgressBar(value: Double(at) / Double(max(1, rows.count)), label: "\(L(saving ? "Saving" : "Listening…")) \(min(at + 1, rows.count)) / \(rows.count)")
                StopJob { job?.cancel(); listening = false; saving = false }
            }
            ForEach($rows) { $r in
                HStack(spacing: HandySpacing.s12) {
                    ZStack {
                        if let d = r.tags.artwork, let img = UIImage.downsampled(d, maxDimension: 160) { Image(uiImage: img).resizable().scaledToFill() }
                        else { HandyColor.accentSoft; Image(systemName: r.failed ? "exclamationmark.triangle" : "music.note").foregroundStyle(HandyColor.accent) }
                    }
                    .frame(width: 56, height: 56).clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous)).accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        if r.ready {
                            TextField(L("Name"), text: $r.tags.title).font(HandyFont.bodyStrong).accessibilityIdentifier("namer-row")
                            TextField(L("Artist"), text: $r.tags.artist).font(HandyFont.caption).foregroundStyle(HandyColor.accent)
                        } else {
                            Text(L(r.failed ? "Couldn't read this one" : "Waiting")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                        Text(r.was).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(1).truncationMode(.middle)
                    }
                    Spacer(minLength: 0)
                }
                .cardStyle(padding: HandySpacing.s8).disabled(saving)
                .onChange(of: r.tags) { _, _ in if !saving { results = [] } }
            }
            if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.amber) }
            if results.isEmpty {
                if ready > 0, !listening {
                    Button { save() } label: { Label(String(format: L("Save all %d with these names"), ready), systemImage: "checkmark").frame(maxWidth: .infinity) }
                        .primaryButton().disabled(saving).accessibilityIdentifier("namer-save-all")
                }
            } else { KeepShare(results.map(KeepItem.file), tool: "Audio tags") }
            Button(L("Pick other files")) { job?.cancel(); again() }.textButton().font(HandyFont.caption)
        }
        .onAppear(perform: listen)
        .onDisappear { job?.cancel() }
    }

    private func listen() {
        guard rows.isEmpty else { return }
        rows = files.map { Row(url: $0, was: $0.lastPathComponent) }; listening = true
        job = Task {
            for i in rows.indices {
                if Task.isCancelled { return }
                at = i
                guard let got = AudioIntake.local(rows[i].url) else { rows[i].failed = true; continue }
                rows[i] = Row(url: got.url, was: rows[i].was)
                let g = await AudioNamer.guess(got.url, fileName: got.name) { _ in }
                if Task.isCancelled { return }
                rows[i].tags = g.tags; rows[i].source = g.source
            }
            listening = false; HandyHaptics.success()
        }
    }

    private func save() {
        saving = true; note = nil; at = 0
        let todo = rows.filter(\.ready)
        job = Task {
            var made: [URL] = [], failed: [String] = []
            for (i, r) in todo.enumerated() {
                at = i
                switch await AudioNamer.save(r.url, tags: r.tags) {
                case .success(let u): made.append(u)
                case .failure: failed.append(r.was)
                }
                if Task.isCancelled { return }
            }
            results = made; saving = false
            if !failed.isEmpty { note = "\(L("Couldn't save")): \(failed.joined(separator: ", "))" }
            HandyHaptics.success()
        }
    }
}

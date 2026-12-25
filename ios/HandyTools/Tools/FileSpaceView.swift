import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Free up space, Files: big videos, PDFs and recordings in Tenzy's own files and in folders you add, made smaller in one go.
/// Old files are shown to tick by hand. Each copy is checked and can be opened before anything changes.
struct FileSpaceView: View {
    enum Stage { case start, looking, picking, working, results, done }
    @State private var stage = Stage.start
    @State private var folders = FileSpace.folders()
    @State private var adding = false
    @State private var found: [FileSpace.Item] = []
    @State private var picked: Set<String> = []
    @State private var made: [FileSpace.Made] = []
    @State private var skipped: [(String, String)] = []
    @State private var done = 0
    @State private var job: Task<Void, Never>?
    @State private var outcome: (freed: Int, kept: Int, inTenzyBin: Int, failed: Int)?
    @State private var opening: URL?
    @State private var note: String?

    private var roots: [URL] { [FileSpace.own] + folders }

    var body: some View {
        ToolPage(title: "Files", subtitle: "Big videos, PDFs and recordings, made smaller in one go.", working: stage == .working) {
            switch stage {
            case .start, .looking: startCard
            case .picking: pickCard
            case .working: ToolProgressBar(value: picked.isEmpty ? nil : Double(done) / Double(max(1, picked.count)), label: "Making checked copies…", showsTime: true)
                Button(L("Stop")) { job?.cancel() }.textButton().frame(maxWidth: .infinity)
            case .results: resultsCard
            case .done: doneCard
            }
            if let note { Label(L(note), systemImage: "info.circle.fill").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
        }
        .fileImporter(isPresented: $adding, allowedContentTypes: [.folder]) { r in
            if case .success(let u) = r, FileSpace.add(u) { folders = FileSpace.folders() } else if case .success = r { note = "That folder couldn't be added. Try another." }
        }
        .sheet(item: Binding(get: { opening.map { FileOpen(url: $0) } }, set: { opening = $0?.url })) { p in FileLook(url: p.url) }
        .onDisappear { if stage != .working { job?.cancel() } }
    }

    private var startCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Tenzy can only look in folders you add.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            Label(L("Tenzy's own files"), systemImage: "folder.fill").font(HandyFont.body)
            ForEach(folders, id: \.self) { f in
                HStack { Label(f.lastPathComponent, systemImage: "folder").font(HandyFont.body).lineLimit(1); Spacer()
                    Button { FileSpace.remove(f); folders = FileSpace.folders() } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(HandyColor.textSecondary) }.buttonStyle(.plain).accessibilityLabel(L("Remove")) }
            }
            Button { adding = true } label: { Label(L("Add a folder"), systemImage: "folder.badge.plus").frame(maxWidth: .infinity) }.secondaryButton().accessibilityIdentifier("files-add")
            Button { look() } label: { Label(L(stage == .looking ? "Looking…" : "Find big files"), systemImage: "magnifyingglass").frame(maxWidth: .infinity) }
                .primaryButton().disabled(stage == .looking).accessibilityIdentifier("files-find")
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func kindName(_ k: FileRules.Kind) -> String { ["video": "Video", "pdf": "PDF", "audio": "Recording", "old": "Not opened for 90 days"][k.rawValue] ?? "" }

    private var pickCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if found.isEmpty {
                Label(L("Nothing big found. Add another folder, or look again later."), systemImage: "checkmark.seal.fill").font(HandyFont.bodyStrong).foregroundStyle(HandyColor.success)
                Button(L("Look again")) { stage = .start }.compactButton()
            } else {
                Text("\(found.count) \(L("files")) · \(Shrinker.size(found.reduce(0) { $0 + $1.bytes })) \(L("in all"))").font(HandyFont.bodyStrong)
                Text(L("Nothing is ticked for you. Old files are only shown: tick one to put it in Recently Deleted.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                Button { make() } label: { Label("\(L("Make smaller")) · \(picked.count)", systemImage: "arrow.down.right.and.arrow.up.left").frame(maxWidth: .infinity) }
                    .primaryButton().disabled(picked.isEmpty).accessibilityIdentifier("files-make")
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                ForEach(found) { it in
                    Button { if picked.contains(it.id) { picked.remove(it.id) } else { picked.insert(it.id) } } label: {
                        HStack(spacing: HandySpacing.s12) {
                            Image(systemName: picked.contains(it.id) ? "checkmark.circle.fill" : "circle").font(.title3).foregroundStyle(HandyColor.accent)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(it.url.lastPathComponent).font(HandyFont.body).lineLimit(1).truncationMode(.middle).foregroundStyle(HandyColor.textPrimary)
                                Text("\(L(kindName(it.kind))) · \(Shrinker.size(it.bytes))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                            }
                            Spacer(minLength: 0)
                        }.contentShape(Rectangle())
                    }.buttonStyle(.plain).swipeCell(it.id, in: "files-list")
                }
                }
                .coordinateSpace(name: "files-list")
                .swipeToSelect(found.map(\.id), selected: $picked, in: "files-list")
            }
        }.cardStyle(padding: HandySpacing.s12)
    }

    private var resultsCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            let total = made.filter(\.keep).reduce(0) { $0 + $1.saving }
            Text(String(format: L("You'll get back %@."), Shrinker.size(total))).font(HandyFont.title)
            if !skipped.isEmpty { ForEach(skipped, id: \.0) { n, w in Text("\(n): \(L(w))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2) } }
            ForEach($made) { $m in
                VStack(alignment: .leading, spacing: 4) {
                    Text(m.item.url.lastPathComponent).font(HandyFont.bodyStrong).lineLimit(1).truncationMode(.middle)
                    Text("\(Shrinker.size(m.item.bytes)) → \(Shrinker.size(m.after)) · \(L(m.note))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    HStack {
                        Button(L("Open the original")) { opening = m.item.url }.compactButton()
                        Button(L("Open the copy")) { opening = m.copy }.compactButton()
                        Spacer()
                        Toggle(L("Keep"), isOn: $m.keep).labelsHidden().tint(HandyColor.accent)
                    }
                }.padding(.vertical, 4)
            }
            Button { keep() } label: { Label("\(L("Keep")) \(made.filter(\.keep).count) \(L("smaller copies"))", systemImage: "checkmark").frame(maxWidth: .infinity) }
                .primaryButton().disabled(!made.contains(where: \.keep)).accessibilityIdentifier("files-keep")
            Text(L("The originals go to Recently Deleted for 30 days.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }.cardStyle(padding: HandySpacing.s12)
    }

    private var doneCard: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if let o = outcome {
                Label(String(format: L("%@ freed."), Shrinker.size(o.freed)), systemImage: "checkmark.seal.fill").font(HandyFont.title).foregroundStyle(HandyColor.success)
                if o.inTenzyBin > 0 { Text(String(format: L("%d are in Tenzy's Recently deleted, for 30 days."), o.inTenzyBin)).font(HandyFont.caption) }
                if o.failed > 0 { Text(String(format: L("%d stayed as they were: their copy couldn't be put next to them."), o.failed)).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
            }
            Button(L("Look again")) { stage = .start; made = []; found = []; picked = [] }.compactButton()
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func look() {
        stage = .looking; note = nil; let r = roots
        Task { let f = await Task.detached(priority: .userInitiated) { FileSpace.scan(r) }.value
            await MainActor.run { found = f; picked = []; stage = .picking } }
    }
    private func make() {
        let chosen = found.filter { picked.contains($0.id) }, r = roots
        let old = chosen.filter { $0.kind == .old }, rest = chosen.filter { $0.kind != .old }
        stage = .working; done = 0; made = []; skipped = []
        job = Task {
            var out: [FileSpace.Made] = [], no: [(String, String)] = []
            // Old files have nothing to shrink: kept as they are, to put in Recently Deleted.
            for o in old { out.append(FileSpace.Made(item: o, copy: FileManager.default.temporaryDirectory.appendingPathComponent("none-\(UUID().uuidString)/x"), after: 0, note: "Goes to Recently Deleted")) }
            for it in rest {
                if Task.isCancelled { break }
                if let m = await FileSpace.shrink(it, roots: r) { out.append(m) } else { no.append((it.url.lastPathComponent, FileSpace.why)) }
                await MainActor.run { done += 1 }
            }
            let a = out, b = no, stopped = Task.isCancelled
            await MainActor.run { made = a; skipped = b; stage = .results; if stopped { note = "Stopped. What was made is below." }; if !stopped, UIApplication.shared.applicationState != .active { Completion.notifyDone("Free up space", body: String(format: L("%d smaller copies ready to look at."), a.count), open: "reclaim") } }
        }
    }
    private func keep() {
        let m = made, r = roots
        let olds = m.filter { $0.item.kind == .old && $0.keep }
        var o = FileSpace.keep(m.filter { $0.item.kind != .old }, roots: r)
        for x in olds {
            let root = r.indices.contains(x.item.folder) ? r[x.item.folder] : nil, s = root?.startAccessingSecurityScopedResource() ?? false
            var t: NSURL?; if (try? FileManager.default.trashItem(at: x.item.url, resultingItemURL: &t)) != nil { o.freed += x.item.bytes; o.kept += 1 }
            else if AppBin.keep(.result, title: x.item.url.lastPathComponent, item: x.item.url.lastPathComponent, files: [x.item.url]) != nil, !FileManager.default.fileExists(atPath: x.item.url.path) { o.freed += x.item.bytes; o.kept += 1; o.inTenzyBin += 1 }
            else { o.failed += 1 }
            if s { root?.stopAccessingSecurityScopedResource() }
        }
        outcome = o; stage = .done; if o.kept > 0 { DeletedNote.show(.app); HandyHaptics.success() }
    }
}

private struct FileOpen: Identifiable { let url: URL; var id: String { url.path } }

/// A file opened to look at: video and audio play, a PDF shows its pages.
private struct FileLook: View {
    let url: URL
    var body: some View {
        if url.pathExtension.lowercased() == "pdf", let d = try? Data(contentsOf: url) { PDFPreview(data: d) } else { MediaPlayerSheet(url: url) }
    }
}

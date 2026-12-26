import SwiftUI
import UniformTypeIdentifiers
import AVFoundation
import PDFKit

/// 14 Dec (Manan: "whatever way a file gets into Tenzy, it lands on the File options screen… never an error line or a dead
/// end"). A tool's own file picker never refuses a file or shows an error for the wrong kind:
/// - a file the tool takes and can read goes into the tool, as before;
/// - anything else (a PDF picked in an audio tool, a DVD .vob that the audio picker lets through as "a movie" but iPhone
///   can't play, a damaged PDF) goes to its file page: Open first, then every Tenzy tool for that kind (an old video is
///   made into an MP4 there first).
/// Pickers keep their limit (the system picker greys out other kinds); "Pick any file" beside them takes anything.
enum PickedFile {
    /// True when `url` is a kind in `accepts` and actually readable as that kind on this phone.
    nonisolated static func fits(_ url: URL, accepts: [UTType]) -> Bool {
        guard !accepts.isEmpty else { return false }
        let ext = url.pathExtension.lowercased()
        let type = (try? url.resourceValues(forKeys: [.contentTypeKey]).contentType) ?? UTType(filenameExtension: ext)
        guard let type, accepts.contains(where: { type.conforms(to: $0) }) else { return false }
        if type.conforms(to: .pdf) { return Guarded.pdf(url: url) != nil }
        if type.conforms(to: .audiovisualContent) || type.conforms(to: .audio) {
            // Old video iPhone can't decode (VOB, WMV…) is "a movie" to the picker but not to the tool.
            if FileReaders.legacyVideoExts.contains(ext) && !AVURLAsset(url: url).isPlayable { return false }
            return AVURLAsset(url: url).isPlayable
        }
        if type.conforms(to: .image) { return UIImage(contentsOfFile: url.path) != nil }
        return true
    }

    /// One picked file: into the tool when it fits, otherwise onto its file page.
    @MainActor static func take(_ url: URL, accepts: [UTType], load: @escaping @MainActor (URL) -> Void) {
        takeAll([url], accepts: accepts) { urls in if let u = urls.first { load(u) } }
    }

    /// Several picked files: all into the tool when every one fits; otherwise all of them onto one file page (each file
    /// there has its own page), so nothing is dropped and nothing errors.
    @MainActor static func takeAll(_ urls: [URL], accepts: [UTType], keepLocked: Bool = false, load: @escaping @MainActor ([URL]) -> Void) {
        guard !urls.isEmpty else { return }
        Task {
            let urls = keepLocked ? urls : await LockedPDF.opened(urls)
            // Copied in under the picker's permission, then checked off the main thread (a big video is never copied on main).
            let (staged, ok): ([URL], Bool) = await Task.detached(priority: .userInitiated) {
                let s = urls.compactMap { FileLanding.stage($0) }
                return (s, !s.isEmpty && s.count == urls.count && s.allSatisfy { fits($0, accepts: accepts) })
            }.value
            Diagnostics.shared.crumb("PickedFile: \(urls.count) picked, fits=\(ok)")
            print("DIAG| picked \(urls.map(\.lastPathComponent)) fits=\(ok)")
            if ok { load(staged) } else { FileLanding.openedFromOutside(staged.isEmpty ? urls : staged) }
        }
    }

    /// UI tests: `-toolpick <path>` hands that file to the first tool picker on screen, as if picked in Files.
    @MainActor static func runTestHook(accepts: [UTType], load: @escaping @MainActor ([URL]) -> Void) {
        guard Launch.uitest, !testHookUsed, let urls = FileLanding.testURLs("-toolpick") else { return }
        testHookUsed = true
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            takeAll(urls, accepts: accepts, load: load)
        }
    }
    @MainActor private static var testHookUsed = false
}

extension View {
    /// A tool's Files picker, limited to `accepts`; a file it can't use goes to its file page instead of an error.
    /// `keepLocked`: the tool deals with a PDF's password itself (Protect).
    func toolFiles(isPresented: Binding<Bool>, accepts: [UTType], keepLocked: Bool = false, load: @escaping @MainActor (URL) -> Void) -> some View {
        fileImporter(isPresented: isPresented, allowedContentTypes: accepts, allowsMultipleSelection: true) { r in
            if case .success(let us) = r { PickedFile.takeAll(us, accepts: accepts, keepLocked: keepLocked) { PickLine.open($0) { load($0) } } }
        }
        .onAppear { PickedFile.runTestHook(accepts: accepts) { urls in if let u = urls.first { load(u) } } }
    }

    /// The same for a picker that takes several files at once.
    func toolFilesMany(isPresented: Binding<Bool>, accepts: [UTType], loadAll: @escaping @MainActor ([URL]) -> Void) -> some View {
        fileImporter(isPresented: isPresented, allowedContentTypes: accepts, allowsMultipleSelection: true) { r in
            if case .success(let us) = r { PickedFile.takeAll(us, accepts: accepts, load: loadAll) }
        }
        .onAppear { PickedFile.runTestHook(accepts: accepts, load: loadAll) }
    }
}

/// "Pick any file": beside a tool's own (limited) picker. A file the tool takes goes into the tool; any other file goes
/// to its file page (Open first, then every tool for it). With no `accepts` (a video tool that picks from Photos), every
/// file picked here goes to its file page, where an old video is made into an MP4 for the video tools.
struct PickAnyFileButton: View {
    var accepts: [UTType] = []
    let load: @MainActor (URL) -> Void
    @State private var show = false

    var body: some View {
        Button { show = true } label: {
            Label(L("Pick any file"), systemImage: "doc.badge.ellipsis").frame(maxWidth: .infinity)
        }
        .textButton()
        .accessibilityIdentifier("pick-any-file")
        .fileImporter(isPresented: $show, allowedContentTypes: [.item], allowsMultipleSelection: true) { r in
            if case .success(let us) = r { PickedFile.takeAll(us, accepts: accepts) { PickLine.open($0) { load($0) } } }
        }
        .onAppear { PickedFile.runTestHook(accepts: accepts) { urls in if let u = urls.first { load(u) } } }
    }
}

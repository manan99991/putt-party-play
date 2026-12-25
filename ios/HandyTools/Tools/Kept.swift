import SwiftUI
import UIKit

/// A page's work, kept while Tenzy runs: the file, the choices, a job that's going and its finished result all live here and not in the page,
/// so closing the page loses nothing. A job that was going writes to the same place, and opening the tool again shows where it is.
/// (23 Dec: Convert, Photo Studio and Redact threw everything away on Back, and a job's result with it.)
@MainActor final class KeptWork {
    static let shared = KeptWork()
    private var boxes: [String: any KeptValue] = [:]
    private var open: [String: Int] = [:]                       // how many of this page are on screen
    private var closed: [String] = []                           // closed with work in them, newest last
    private var pages: [String: (id: String, title: String)] = [:]
    /// The last time anything of a page changed: a page opened with a new file isn't "where you left off".
    private(set) var changed: [String: Date] = [:]
    static let most = 4                                         // pages kept at once; photos and PDFs are big

    private init() {
        NotificationCenter.default.addObserver(forName: UIApplication.didReceiveMemoryWarningNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { KeptWork.shared.closed.filter { !KeptWork.shared.busy($0) }.forEach(KeptWork.shared.forget) }
        }
    }

    func box<T>(_ key: String, first: @autoclosure () -> T) -> KeptBox<T> {
        if let b = boxes[key] as? KeptBox<T> { return b }
        let b = KeptBox(key, first()); boxes[key] = b; return b
    }
    func busy(_ name: String) -> Bool { ["working", "videoWorking"].contains { (boxes["\(name).\($0)"] as? KeptBox<Bool>)?.value == true } }
    func isKept(_ name: String) -> Bool { closed.contains(name) }

    func opened(_ name: String, page: String, title: String) { open[name, default: 0] += 1; pages[name] = (page, title) }
    func left(_ name: String, has: Bool) {
        open[name] = max(0, (open[name] ?? 1) - 1)
        guard open[name] == 0 else { return }
        closed.removeAll { $0 == name }
        guard has || busy(name) else { forget(name); return }
        closed.append(name)
        for old in closed.dropLast(Self.most) where !busy(old) { forget(old) }
    }
    func back(_ name: String) { closed.removeAll { $0 == name } }

    /// A new file was sent to this tool: the page starts clean, and a job still going for the old one is stopped.
    func fresh(page: String) { for (n, p) in pages where p.id == page && (open[n] ?? 0) == 0 { forget(n) } }
    private func forget(_ name: String) {
        for (k, b) in boxes where k.hasPrefix(name + ".") { b.stop(); boxes[k] = nil }
        closed.removeAll { $0 == name }; changed[name] = nil
    }
    /// "Start over", with the page open.
    func startOver(_ name: String) { for (k, b) in boxes where k.hasPrefix(name + ".") { b.stop(); b.reset() } }

    /// What each page calls its finished file, and how it's named in My stuff › Results (as its own Save and Share do).
    static let results: [String: (tool: String, name: String, ext: String)] = [
        "PDFConvertView.imageURLs": ("Convert a PDF", "", ""), "PDFConvertView.textURL": ("Convert a PDF", "", ""), "PDFConvertView.wordURL": ("Convert a PDF", "", ""), "FormatFixView.outputs": ("Format Fixer", "", ""),
        "AudioConvertView.batchDone": ("Convert audio", "", ""), "AudioConvertView.resultURL": ("Convert audio", "", ""), "AudioCompressView.resultURL": ("Shrink audio", "", ""),
        "AudioEditView.resultURL": ("Edit audio", "", ""), "AudioCleanView.resultURL": ("Clean up audio", "", ""), "StitchView.resultPNG": ("Long screenshot", "Long screenshot", "png"),
        "PDFAnnotateView.result": ("Annotate a PDF", L("Annotated PDF"), "pdf"), "PDFFormView.resultURL": ("Fill a form", "", ""), "PDFPagesView.splitURLs": ("Organize PDF pages", "", ""),
        "PDFPagesView.resultURL": ("Organize PDF pages", "", ""), "SignPDFView.resultURL": ("Sign a PDF", "", ""), "PDFRedactView.result": ("Redact a PDF", L("Redacted PDF"), "pdf"),
        "ScrubView.result": ("Privacy Scrubber", "Clean copy", "jpg"), "ScrubView.videoOutURL": ("Privacy Scrubber", "", ""), "StudioView.output": ("Photo Studio", "Studio", ""), "FitItView.output": ("Fit Under a Limit", "", ""),
    ]
    private static func items(_ v: Any, _ as: (tool: String, name: String, ext: String)) -> [KeepItem] {
        if let r = v as? KeptResult { return r.keep }
        if let u = v as? URL { return [.file(u)] }
        if let all = v as? [URL] { return all.map(KeepItem.file) }
        if let d = v as? Data { return [.data(d, name: `as`.name, ext: `as`.ext)] }
        return []
    }

    fileprivate func wrote(_ key: String, _ value: Any) {
        guard let dot = key.lastIndex(of: ".") else { return }
        let name = String(key[..<dot]); changed[name] = Date()
        // Finished with its page closed: kept on the phone too, so it's in Results even after Tenzy itself is closed.
        if (open[name] ?? 0) == 0, var r = Self.results[key] {
            // A copy covered by hand isn't called clean in Results either.
            if key == "ScrubView.result", (boxes["ScrubView.byHand"] as? KeptBox<Bool>)?.value == true { r.name = "Covered by hand" }
            KeepFiles.record(Self.items(value, r), tool: r.tool)
        }
        // A job that ends after its page was closed: said, and tapping it opens the page with the result on it.
        if key.hasSuffix(".working") || key.hasSuffix(".videoWorking"), value as? Bool == false, (open[name] ?? 0) == 0, let p = pages[name], isKept(name) {
            Completion.notifyDone(p.title, ok: nil, open: p.id)
        }
    }
}

/// A page's own kind of finished result, as the files to keep.
protocol KeptResult { var keep: [KeepItem] { get } }

@MainActor private protocol KeptValue { func reset(); func stop() }
@MainActor final class KeptBox<T>: ObservableObject {
    private let key: String, first: T
    @Published fileprivate(set) var value: T
    fileprivate init(_ key: String, _ v: T) { self.key = key; first = v; value = v }
    func set(_ v: T) { let was = value as? Bool; value = v; if was == nil || was != (v as? Bool) { KeptWork.shared.wrote(key, v) } }
}
extension KeptBox: KeptValue {
    fileprivate func reset() { value = first }
    fileprivate func stop() { (value as? Task<Void, Never>)?.cancel() }
}

/// Like @State, but it outlives the page. The key is "PageName.property".
@MainActor @propertyWrapper struct Kept<T>: DynamicProperty {
    @ObservedObject private var box: KeptBox<T>
    init(wrappedValue: T, _ key: String) { _box = ObservedObject(wrappedValue: KeptWork.shared.box(key, first: wrappedValue)) }
    init(_ key: String) where T: ExpressibleByNilLiteral { _box = ObservedObject(wrappedValue: KeptWork.shared.box(key, first: nil)) }
    var wrappedValue: T { get { box.value } nonmutating set { box.set(newValue) } }
    var projectedValue: Binding<T> { let b = box; return Binding(get: { b.value }, set: { b.set($0) }) }
}

private struct KeepsWork: ViewModifier {
    let name: String, page: String, title: String, has: Bool
    @State private var mine = false         // this page was opened now, not come back to from a page it opened
    @State private var before = false
    @Environment(\.startAgain) private var startAgain
    func body(content: Content) -> some View {
        content
            .environment(\.keptHere, has ? name : nil)
            .safeAreaInset(edge: .top, spacing: 0) {
                if before, has {
                    HStack(spacing: HandySpacing.s8) {
                        Text(L("Where you left off")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        Spacer(minLength: 0)
                        Button(L("Start over")) { KeptWork.shared.startOver(name); before = false; startAgain?() }.compactButton().accessibilityIdentifier("kept-start-over")
                    }
                    .padding(.horizontal, HandySpacing.gutter).padding(.vertical, 6).background(.regularMaterial)
                }
            }
            .onAppear {
                KeptWork.shared.opened(name, page: page, title: title)
                let was = KeptWork.shared.isKept(name); KeptWork.shared.back(name)
                guard !mine else { return }
                mine = true
                guard was else { return }
                let at = Date()
                Task { @MainActor in
                    try? await Task.sleep(nanoseconds: 400_000_000)
                    before = (KeptWork.shared.changed[name] ?? .distantPast) < at
                }
            }
            .onDisappear { KeptWork.shared.left(name, has: has) }
    }
}
extension View {
    /// Goes with `@Kept`: says when the page shows earlier work, with a way to start over, and keeps it when the page closes.
    func keepsWork(_ name: String, page: String, title: String, has: Bool) -> some View { modifier(KeepsWork(name: name, page: page, title: title, has: has)) }
}

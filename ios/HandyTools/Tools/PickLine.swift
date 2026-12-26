import SwiftUI
import PhotosUI

/// Several things picked for a tool that works on one at a time (20 Dec, Manan: "multi-select everywhere… let the tool
/// decide"): the first opens at once and the rest wait in line, with one button on the tool's own page to bring up the
/// next. Nothing picked is ever dropped. Tools that take several together (a collage, joining, a Zip) get them all.
@MainActor final class PickLine: ObservableObject {
    static let shared = PickLine()
    @Published private(set) var waiting: [() -> Void] = []
    @Published private(set) var total = 0
    /// The page the line belongs to; a different tool opened meanwhile never shows it.
    @Published private(set) var owner: UUID?
    @Published private(set) var visible: UUID?

    var at: Int { total - waiting.count }

    /// `rest`: how to open each of the others. `arriving`: handed over with the tool, which may not be on screen yet.
    func start(_ rest: [() -> Void], arriving: Bool = false) {
        waiting = rest; total = rest.isEmpty ? 0 : rest.count + 1
        owner = arriving ? nil : visible
    }
    func next() { guard !waiting.isEmpty else { return }; let go = waiting.removeFirst(); go() }
    func clear() { waiting = []; total = 0; owner = nil }
    func appeared(_ page: UUID) { visible = page; if owner == nil, !waiting.isEmpty { owner = page } }
    func shows(on page: UUID) -> Bool { !waiting.isEmpty && (owner == page || owner == nil && visible == page) }

    /// Opens the first and lines up the rest, whatever they are.
    static func open<T>(_ items: [T], arriving: Bool = false, _ use: @escaping (T) -> Void) {
        guard let first = items.first else { return }
        shared.start(items.dropFirst().map { x in { use(x) } }, arriving: arriving)
        use(first)
    }
}

private struct PickLineBar: ViewModifier {
    let busy: Bool
    @ObservedObject private var line = PickLine.shared
    @State private var page = UUID()
    func body(content: Content) -> some View {
        content
            .onAppear { line.appeared(page) }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if line.shows(on: page) {
                    HStack(spacing: HandySpacing.s8) {
                        Text("\(line.at) \(L("of")) \(line.total)").font(HandyFont.bodyStrong).monospacedDigit().accessibilityIdentifier("pick-line-count")
                        Spacer()
                        Button(L("Skip the rest")) { line.clear() }.textButton().font(HandyFont.caption)
                        Button { line.next() } label: { Label(L("Next one"), systemImage: "arrow.right") }
                            .primaryButton().fixedSize().disabled(busy).accessibilityIdentifier("pick-line-next")
                    }
                    .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s8)
                    .background(.ultraThinMaterial)
                }
            }
    }
}

extension View {
    /// The "2 of 5 · Next one" strip, on every tool page and every ready-made tool's page.
    func pickLine(busy: Bool) -> some View { modifier(PickLineBar(busy: busy)) }
}

/// Apple's picker, letting several be chosen (tap or swipe across them) for a page that works on one: the first is handed
/// over at once, the rest wait in line.
struct LinePhotosPicker<Content: View>: View {
    @Binding var selection: PhotosPickerItem?
    let matching: PHPickerFilter
    @ViewBuilder let label: () -> Content
    @State private var items: [PhotosPickerItem] = []
    var body: some View {
        TenzyPhotosPicker(selection: $items, maxSelectionCount: 100, selectionBehavior: .ordered, matching: matching, photoLibrary: .shared()) { label() }
            .onChange(of: items) { _, picked in
                guard !picked.isEmpty else { return }
                items = []
                let to = $selection
                PickLine.open(picked) { to.wrappedValue = $0 }
            }
    }
}

/// How many can be picked, said beside the button and not found out in the picker.
struct PickUpTo: View {
    let n: Int
    init(_ n: Int) { self.n = n }
    var body: some View {
        if n > 1 { Text(String(format: L("You can pick up to %d at a time."), n)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
    }
}

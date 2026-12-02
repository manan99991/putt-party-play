import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Tenzy's own `ShareLink`. It looks and is called exactly like SwiftUI's (so every Share button in the app uses it),
/// but opens the Share sheet through `SharePresenter`, which learns when the sheet handed the item to WhatsApp and then
/// checks that it really arrived (see `ShareCheck`). Names declared in the app take precedence over SwiftUI's, so no
/// call site changes. 1 Dec: items shared to WhatsApp from tools that used SwiftUI's own ShareLink sat unsent with one
/// grey tick, and nothing in the app could notice — SwiftUI's version gives no word back.
struct ShareLink<Label: View>: View {
    private let items: [Any]
    private let subject: String?
    private let label: Label

    init<T: Transferable, P>(item: T, subject: Text? = nil, message: Text? = nil, preview: P, @ViewBuilder label: () -> Label) {
        self.items = [Self.prepare(item)]; self.subject = nil; self.label = label()
    }
    init<T: Transferable>(item: T, subject: Text? = nil, message: Text? = nil, @ViewBuilder label: () -> Label) {
        self.items = [Self.prepare(item)]; self.subject = nil; self.label = label()
    }
    init<S: Sequence>(items: S, subject: Text? = nil, message: Text? = nil, @ViewBuilder label: () -> Label) where S.Element: Transferable {
        self.items = items.map { Self.prepare($0) }; self.subject = nil; self.label = label()
    }
    init<S: Sequence, P>(items: S, subject: Text? = nil, message: Text? = nil, preview: @escaping (S.Element) -> P, @ViewBuilder label: () -> Label) where S.Element: Transferable {
        self.items = items.map { Self.prepare($0) }; self.subject = nil; self.label = label()
    }

    /// Words and links go as themselves; everything else (files made by Transferable types, images) as an item provider.
    private static func prepare<T: Transferable>(_ item: T) -> Any {
        if let s = item as? String { return s }
        if let u = item as? URL { return u }
        let p = NSItemProvider()
        p.register(item)
        return p
    }

    @State private var frame: CGRect = .zero
    var body: some View {
        Button { SharePresenter.present(items, from: frame == .zero ? nil : frame) } label: { label }
            .background(GeometryReader { g in Color.clear.onAppear { frame = g.frame(in: .global) }
                .onChange(of: g.frame(in: .global)) { _, f in frame = f } })
    }
}

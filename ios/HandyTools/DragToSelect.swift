import SwiftUI
import UIKit

/// On-screen (global) frames of selectable cells, keyed by a stable string id. Published by
/// `.paintCell(id)` on each cell and read by the paint-to-select gesture so a drag knows which
/// thumbnail or row the finger is currently over.
struct PaintCellFrames: PreferenceKey {
    static var defaultValue: [String: CGRect] = [:]
    static func reduce(value: inout [String: CGRect], nextValue: () -> [String: CGRect]) {
        value.merge(nextValue()) { _, b in b }
    }
}

extension View {
    /// Publish this cell's on-screen frame so a paint-drag can hit-test it.
    func paintCell(_ id: String) -> some View {
        background(GeometryReader { p in
            Color.clear.preference(key: PaintCellFrames.self, value: [id: p.frame(in: .global)])
        })
    }
}

/// Apple Photos-style drag-to-select. Only while `active` (a "Select" mode the user turns on) does a
/// one-finger drag paint a run of cells — adding them, or removing if the sweep starts on an already
/// selected one — and auto-scroll when the finger nears the top or bottom edge. When inactive it adds
/// no gesture at all, so ordinary scrolling and taps behave exactly as before.
struct PaintSelect: ViewModifier {
    let active: Bool
    let frames: [String: CGRect]
    @Binding var selected: Set<String>
    let proxy: ScrollViewProxy

    @State private var adding: Bool? = nil          // nil until the first cell decides add vs remove
    @State private var painted: Set<String> = []    // cells already handled this sweep (no flicker)
    @State private var lastScroll = Date.distantPast

    @ViewBuilder
    func body(content: Content) -> some View {
        if active {
            content.highPriorityGesture(
                DragGesture(minimumDistance: 8, coordinateSpace: .global)
                    .onChanged { paint(at: $0.location) }
                    .onEnded { _ in adding = nil; painted = [] }
            )
        } else {
            content
        }
    }

    private func paint(at loc: CGPoint) {
        if let id = frames.first(where: { $0.value.contains(loc) })?.key {
            if adding == nil { adding = !selected.contains(id) }
            if !painted.contains(id) {
                painted.insert(id)
                if adding == true { selected.insert(id) } else { selected.remove(id) }
                HandyHaptics.light()
            }
            // Edge auto-scroll so a sweep can run past what's on screen, throttled so it glides.
            let screenH = UIScreen.main.bounds.height
            let now = Date()
            if (loc.y > screenH - 150 || loc.y < 170), now.timeIntervalSince(lastScroll) > 0.1 {
                lastScroll = now
                let edge: UnitPoint = loc.y < 170 ? .top : .bottom
                withAnimation(.easeOut(duration: 0.18)) { proxy.scrollTo(id, anchor: edge) }
            }
        }
    }
}

extension View {
    /// Attach to the container that holds the cells (each tagged with `.paintCell(id)`).
    func paintSelect(active: Bool, frames: [String: CGRect], selected: Binding<Set<String>>, proxy: ScrollViewProxy) -> some View {
        modifier(PaintSelect(active: active, frames: frames, selected: selected, proxy: proxy))
    }
}

/// 30 Nov (Manan: "every place where we can select multiple files… I have to click each one"): the Photos-style swipe
/// for any list or grid of pickable things, without a Select mode. Swipe sideways from an item, then keep moving
/// (up, down, along): everything between the first and the current item is picked — or unpicked, when the swipe
/// starts on a picked one. Up-and-down drags still scroll the page. Each item is tagged `.swipeCell(id, in: space)`.
struct SwipeCellFrames: PreferenceKey {
    static var defaultValue: [String: CGRect] = [:]
    static func reduce(value: inout [String: CGRect], nextValue: () -> [String: CGRect]) { value.merge(nextValue()) { $1 } }
}

extension View {
    func swipeCell(_ id: String, in space: String) -> some View {
        background(GeometryReader { g in Color.clear.preference(key: SwipeCellFrames.self, value: [id: g.frame(in: .named(space))]) })
    }
    /// On the container holding the `.swipeCell`s; `order` is the items in the order they're shown.
    func swipeToSelect(_ order: [String], selected: Binding<Set<String>>, in space: String, limit: Int = .max) -> some View {
        modifier(SwipeToSelect(order: order, selected: selected, space: space, limit: limit))
    }
}

struct SwipeToSelect: ViewModifier {
    let order: [String]
    @Binding var selected: Set<String>
    let space: String
    let limit: Int
    @State private var frames: [String: CGRect] = [:]
    @State private var from: Int?
    @State private var base: Set<String> = []
    @State private var adds = true

    func body(content: Content) -> some View {
        content
            .coordinateSpace(name: space)
            .onPreferenceChange(SwipeCellFrames.self) { frames = $0 }
            .gesture(SideSwipe(enabled: order.count > 1, space: space,
                               began: { at($0, first: true) }, moved: { at($0, first: false) }, ended: { from = nil }))
    }

    private func at(_ p: CGPoint, first: Bool) {
        var best: (i: Int, d: CGFloat)?
        for (i, id) in order.enumerated() {
            guard let f = frames[id] else { continue }
            let dx = max(f.minX - p.x, 0, p.x - f.maxX), dy = max(f.minY - p.y, 0, p.y - f.maxY), d = hypot(dx, dy)
            if d <= (first ? .infinity : 40), d < (best?.d ?? .infinity) { best = (i, d) }
        }
        guard let here = best?.i else { return }
        if first || from == nil { from = here; base = selected; adds = !selected.contains(order[here]) }
        guard let start = from else { return }
        let span = Set(order[min(start, here)...max(start, here)])
        let before = selected.count
        if adds {
            var next = base
            for id in order where span.contains(id) && !next.contains(id) && next.count < limit { next.insert(id) }
            selected = next
        } else {
            selected = base.subtracting(span)
        }
        if selected.count != before { HandyHaptics.light() }
    }
}

/// The sideways-start pan (UIKit, so the page's own scroll waits for it to fail; vertical drags scroll as normal).
struct SideSwipe: UIGestureRecognizerRepresentable {
    var enabled: Bool
    var space: String
    var began: (CGPoint) -> Void
    var moved: (CGPoint) -> Void
    var ended: () -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }
    func makeUIGestureRecognizer(context: Context) -> PressPan {
        let g = PressPan(); g.delegate = context.coordinator; g.maximumNumberOfTouches = 1; return g
    }
    func updateUIGestureRecognizer(_ g: PressPan, context: Context) { g.isEnabled = enabled }
    func handleUIGestureRecognizerAction(_ g: PressPan, context: Context) {
        let p = context.converter.location(in: .named(space))
        switch g.state {
        case .began:
            let now = g.location(in: g.view)
            let d = g.pressPoint.map { CGPoint(x: now.x - $0.x, y: now.y - $0.y) } ?? g.translation(in: g.view)
            began(CGPoint(x: p.x - d.x, y: p.y - d.y)); moved(p)
        case .changed: moved(p)
        case .ended: moved(p); ended()
        default: ended()
        }
    }
    final class PressPan: UIPanGestureRecognizer {
        private(set) var pressPoint: CGPoint?
        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            if numberOfTouches == 0 { pressPoint = touches.first?.location(in: view) }
            super.touchesBegan(touches, with: event)
        }
        override func reset() { super.reset(); pressPoint = nil }
    }
    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
            guard let pan = g as? UIPanGestureRecognizer else { return true }
            let v = pan.velocity(in: pan.view), t = pan.translation(in: pan.view)
            return abs(v.x) + abs(t.x) > abs(v.y) + abs(t.y)
        }
        func gestureRecognizer(_ g: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
            other.view is UIScrollView && other is UIPanGestureRecognizer
        }
    }
}

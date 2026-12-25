import SwiftUI

/// Tap where the car was hit.
struct DamagePicker: View {
    let title: String
    @Binding var spots: Set<AccidentKit.Spot>?
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L(title)).font(HandyFont.caption.weight(.semibold))
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 3), spacing: 6) {
                ForEach(AccidentKit.Spot.allCases) { s in
                    let on = spots?.contains(s) == true
                    Button { var n = spots ?? []; if on { n.remove(s) } else { n.insert(s) }; spots = n.isEmpty ? nil : n; HandyHaptics.light() } label: {
                        Text(L(s.title)).font(HandyFont.caption).lineLimit(1).minimumScaleFactor(0.7).frame(maxWidth: .infinity, minHeight: 40)
                            .background(RoundedRectangle(cornerRadius: 8).fill(on ? HandyColor.danger : HandyColor.accent.opacity(0.08))).foregroundStyle(on ? .white : HandyColor.textPrimary)
                    }.buttonStyle(.plain).accessibilityAddTraits(on ? .isSelected : []).accessibilityIdentifier("damage-\(s.rawValue)")
                }
            }
        }
    }
}

/// Draw the road with a finger, put the cars on it, turn them.
struct AccidentSketchPage: View {
    let cars: [String]
    let done: (UIImage) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var strokes: [[CGPoint]] = []
    @State private var live: [CGPoint] = []
    @State private var at: [CGPoint] = []
    @State private var turn: [Double] = []
    @State private var moving: Int?
    @State private var chosen = 0
    @State private var size = CGSize(width: 300, height: 400)

    private var placed: [(at: CGPoint, turn: Double, name: String)] { cars.indices.filter { at.indices.contains($0) }.map { (at[$0], turn[$0], cars[$0]) } }
    var body: some View {
        NavigationStack {
            VStack(spacing: HandySpacing.s12) {
                Text(L("Draw the road with your finger. Drag the cars where they were.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                GeometryReader { g in
                    Image(uiImage: AccidentKit.sketch(strokes + (live.isEmpty ? [] : [live]), cars: placed, size: g.size)).resizable()
                        .gesture(DragGesture(minimumDistance: 0)
                            .onChanged { v in
                                if live.isEmpty, moving == nil { moving = at.indices.min { d(at[$0], v.startLocation) < d(at[$1], v.startLocation) }.flatMap { d(at[$0], v.startLocation) < 40 ? $0 : nil }; if let m = moving { chosen = m } }
                                if let m = moving { at[m] = CGPoint(x: min(max(16, v.location.x), g.size.width - 16), y: min(max(30, v.location.y), g.size.height - 30)) } else { live.append(v.location) }
                            }
                            .onEnded { _ in if moving == nil, !live.isEmpty { strokes.append(live) }; live = []; moving = nil })
                        .onAppear { size = g.size; if at.isEmpty { at = cars.indices.map { CGPoint(x: g.size.width * (0.3 + 0.4 * CGFloat($0 % 2)), y: g.size.height * (0.3 + 0.22 * CGFloat($0 / 2))) }; turn = cars.map { _ in 0 } } }
                        .accessibilityLabel(L("Sketch")).accessibilityIdentifier("accident-canvas")
                }
                .clipShape(RoundedRectangle(cornerRadius: 12)).overlay(RoundedRectangle(cornerRadius: 12).stroke(HandyColor.border))
                HandyFlow(spacing: 8) {
                    if cars.count > 1 { ForEach(cars.indices, id: \.self) { i in Button(cars[i]) { chosen = i }.buttonStyle(.bordered).tint(chosen == i ? HandyColor.accent : .gray) } }
                    Button { if turn.indices.contains(chosen) { turn[chosen] += 45 } } label: { Label(L("Turn the car"), systemImage: "rotate.right") }.compactButton()
                    Button { if !strokes.isEmpty { strokes.removeLast() } } label: { Label(L("Undo"), systemImage: "arrow.uturn.backward") }.compactButton().disabled(strokes.isEmpty)
                }
            }
            .padding(HandySpacing.gutter).navigationTitle(L("Sketch")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L("Cancel")) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button(L("Keep")) { done(AccidentKit.sketch(strokes, cars: placed, size: size)); dismiss() } }
            }
        }
        .interactiveDismissDisabled()
    }
    private func d(_ a: CGPoint, _ b: CGPoint) -> CGFloat { hypot(a.x - b.x, a.y - b.y) }
}

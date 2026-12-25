import SwiftUI

/// Drag the four corners onto the page: for a photo whose edges weren't found, or were found wrong.
struct PageEdges: View {
    let photo: UIImage
    @State var edges: PageFlatten.Quad
    let done: (PageFlatten.Quad?) -> Void

    private static let corners: [(WritableKeyPath<PageFlatten.Quad, CGPoint>, String)] = [
        (\.topLeft, "Top left corner"), (\.topRight, "Top right corner"), (\.bottomRight, "Bottom right corner"), (\.bottomLeft, "Bottom left corner")]

    var body: some View {
        VStack(spacing: HandySpacing.s16) {
            Text(L("Drag the corners onto the page")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
            GeometryReader { g in
                let k = min(g.size.width / max(1, photo.size.width), g.size.height / max(1, photo.size.height)), w = photo.size.width * k, h = photo.size.height * k
                ZStack {
                    Image(uiImage: photo).resizable().frame(width: w, height: h)
                    Path { p in
                        let c = Self.corners.map { spot(edges[keyPath: $0.0], w, h) }
                        p.addLines(c); p.closeSubpath()
                    }.stroke(edges.fits ? HandyColor.accent : HandyColor.danger, lineWidth: 2)
                    ForEach(Self.corners, id: \.1) { key, name in
                        Circle().fill(HandyColor.accent.opacity(0.25)).overlay(Circle().stroke(.white, lineWidth: 2)).overlay(Circle().fill(HandyColor.accent).frame(width: 6, height: 6))
                            .frame(width: 34, height: 34).frame(width: 54, height: 54).contentShape(Circle())
                            .position(spot(edges[keyPath: key], w, h))
                            .gesture(DragGesture(coordinateSpace: .named("photo")).onChanged { v in
                                edges[keyPath: key] = CGPoint(x: min(1, max(0, v.location.x / w)), y: 1 - min(1, max(0, v.location.y / h)))
                            })
                            .accessibilityLabel(L(name)).accessibilityIdentifier("edge-\(name)")
                            .accessibilityAdjustableAction { d in
                                // VoiceOver: a swipe up or down moves the corner in or out by a hundredth.
                                let step: CGFloat = d == .increment ? 0.01 : -0.01, p = edges[keyPath: key]
                                edges[keyPath: key] = CGPoint(x: min(1, max(0, p.x + (p.x < 0.5 ? step : -step))), y: min(1, max(0, p.y + (p.y < 0.5 ? step : -step))))
                            }
                    }
                }
                .frame(width: w, height: h).coordinateSpace(name: "photo")
                .frame(width: g.size.width, height: g.size.height)
            }
            .padding(HandySpacing.s16)
            HStack(spacing: HandySpacing.s8) {
                Button { edges = .whole } label: { Text(L("Whole photo")).frame(maxWidth: .infinity) }.secondaryButton()
                Button { done(edges) } label: { Text(L("Use these edges")).frame(maxWidth: .infinity) }.primaryButton().disabled(!edges.fits).accessibilityIdentifier("edges-use")
            }
            Button(L("Cancel")) { done(nil) }.textButton()
        }
        .padding(HandySpacing.s16).background(HandyColor.bg.ignoresSafeArea())
        .interactiveDismissDisabled()
    }
    private func spot(_ p: CGPoint, _ w: CGFloat, _ h: CGFloat) -> CGPoint { CGPoint(x: p.x * w, y: (1 - p.y) * h) }
}

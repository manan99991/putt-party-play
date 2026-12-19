import SwiftUI
import UIKit

// MARK: - The Figma look (13 Dec, Manan: "it needs to match what you showed")
//
// Every page sits on the same aurora: a deep navy night with blue-violet light sweeping across it. Everything on it is
// glass — a see-through violet panel with a lit edge that is brightest at the top-left. The one action on a page is a
// lime pill; anything else is an outlined pill. These pieces are drawn here once, and the shared styles (cards, buttons,
// chips, the tool header, the page ground) use them, so every page in the app takes the look without being touched.
// Aurora is the default theme; the Pro themes keep their own colours through the same pieces.

enum Look {
    /// True on the Aurora theme: the full Figma glass look.
    static var aurora: Bool { ActiveTheme.shared.theme == .aurora }
    static let navy = Color(hex: 0x070620)
    static let violet = Color(hex: 0x8D7CFF)
    static let blue = Color(hex: 0x4C6BFF)
    static let lime = Color(hex: 0xC8F560)
}

/// The aurora night every page sits on.
/// 13 Dec: drawn once into a picture and reused. Drawn live, its big blurred light ribbons were redone on every frame of
/// any animation on screen (a progress ring, a spinner) — on the test Macs that slowed a flipbook render past its limit,
/// and on a phone it is battery spent on a background that never changes.
/// Process-wide holder for the rendered aurora picture. Lock-backed (like FreezeWatch) so it can be read from a
/// `@State` default — a non-isolated context — without a main-actor hop, while the render itself stays on main.
private final class AuroraCache: @unchecked Sendable {
    static let shared = AuroraCache()
    private let lock = NSLock()
    private var _img: UIImage?
    var image: UIImage? {
        get { lock.lock(); defer { lock.unlock() }; return _img }
        set { lock.lock(); _img = newValue; lock.unlock() }
    }
}

struct AuroraGround: View {
    /// Rendered ONCE per process, then reused by every page for every size. It is a cached picture, not a live
    /// view, for two reasons: 14 Dec — drawing it per size froze All helpers, because the keyboard sliding up
    /// changed the size every frame and it redrew the big blurred ribbons on the main thread each time; and drawn
    /// live those blurs are redone on every frame of any on-screen animation.
    ///
    /// 19 Dec (FreezeGate): the render used to run at full screen resolution the first time *any* page drew, as a
    /// lazy `static let` read from `body`. That landed a ~1.9 s main-thread stall on the cold-launch first frame —
    /// coldlaunch, cleaner and shrinkvideos all render Home, so all three paid it and tripped the 1800 ms gate.
    /// The art is nothing but soft gradients and 46–60 pt blurs, so (a) it rasterises at half scale with no visible
    /// change — a wide-blur source scaled up is pixel-identical, and blur cost falls ~scale³, so this is ~8× cheaper —
    /// and (b) the render is kicked off from `.task`, AFTER the first paint: the navy fallback shows instantly and
    /// the aurora fades in a moment later, so the first frame is never blocked.

    /// Rasterise the aurora once (half scale) and cache it. Cheap on every call after the first (returns the cache).
    @MainActor private static func rendered() -> UIImage? {
        if let c = AuroraCache.shared.image { return c }
        let size = UIScreen.main.bounds.size
        guard size.width > 10, size.height > 10 else { return nil }
        let t0 = CFAbsoluteTimeGetCurrent()
        let r = ImageRenderer(content: AuroraArt().frame(width: size.width, height: size.height))
        r.scale = 0.5   // soft light and wide blurs only: a half-scale source scaled up is pixel-identical and ~8× cheaper
        let img = r.uiImage
        AuroraCache.shared.image = img
        if ProcessInfo.processInfo.arguments.contains("-profile") {
            let line = "TENZY_PROF| aurora.render ms=\(Int((CFAbsoluteTimeGetCurrent() - t0) * 1000)) scale=0.5 size=\(Int(size.width))x\(Int(size.height))"
            NSLog("%@", line); print(line)
        }
        return img
    }

    // Starts from the process-wide cache so a page shown after the first render draws the aurora immediately
    // (no navy flash); nil only before the very first render, which `.task` kicks off after the first paint.
    @State private var img: UIImage? = AuroraCache.shared.image

    var body: some View {
        Group {
            if let img {
                // Takes exactly the space it is given; the picture fills it without ever pushing the layout.
                Color.clear.overlay { Image(uiImage: img).resizable().scaledToFill() }.clipped().contentShape(Rectangle())
            } else {
                Look.navy
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .task {
            // After the first paint (the navy fallback), build the aurora off the first-frame path and fade it in.
            // rendered() returns the process cache instantly after the first time, so this is cheap on later pages.
            // Everything stays inside the MainActor hop — no UIImage crosses an actor boundary (it isn't Sendable).
            await MainActor.run {
                guard img == nil else { return }
                let picture = AuroraGround.rendered()
                withAnimation(.easeOut(duration: 0.35)) { img = picture }
            }
        }
    }
}

/// The aurora itself, as drawn (used once per screen size by AuroraGround).
private struct AuroraArt: View {
    var body: some View {
        ZStack {
            Look.navy
            MeshGradient(width: 4, height: 4, points: [
                [0, 0], [0.33, 0], [0.66, 0], [1, 0],
                [0, 0.30], [0.30, 0.22], [0.70, 0.36], [1, 0.28],
                [0, 0.66], [0.36, 0.72], [0.64, 0.60], [1, 0.70],
                [0, 1], [0.33, 1], [0.66, 1], [1, 1],
            ], colors: [
                Color(hex: 0x0B0A2E), Color(hex: 0x151A6E), Color(hex: 0x2B36C9), Color(hex: 0x1C2390),
                Color(hex: 0x2A1477), Color(hex: 0x1A1A6A), Color(hex: 0x3B2CC8), Color(hex: 0x3A4BFF),
                Color(hex: 0x4A1E9E), Color(hex: 0x2A2190), Color(hex: 0x16145A), Color(hex: 0x2B2299),
                Color(hex: 0x120D45), Color(hex: 0x0A0A2C), Color(hex: 0x1A126A), Color(hex: 0x2E1A86),
            ])
            // The bright ribbon of light sweeping down from the top-right, as in the concepts.
            Ellipse()
                .fill(LinearGradient(colors: [Color(hex: 0x6F8BFF).opacity(0.55), Color(hex: 0x7A3CFF).opacity(0.30), .clear],
                                     startPoint: .topTrailing, endPoint: .bottomLeading))
                .frame(width: 520, height: 150)
                .rotationEffect(.degrees(-32))
                .offset(x: 120, y: -230)
                .blur(radius: 46)
            Ellipse()
                .fill(Color(hex: 0x8A3CFF).opacity(0.30))
                .frame(width: 380, height: 120)
                .rotationEffect(.degrees(-28))
                .offset(x: -150, y: 160)
                .blur(radius: 60)
            // A soft settle at the very bottom so the last row and the tab bar sit on calm ground.
            LinearGradient(colors: [.clear, Look.navy.opacity(0.55)], startPoint: .center, endPoint: .bottom)
        }
        .clipped()
    }
}

/// A glass panel: see-through violet with a lit edge. `tint` washes it in a colour (a category, a tool family).
struct GlassPanel: View {
    var radius: CGFloat = 22
    var tint: Color? = nil
    /// A stronger edge and glow, for the one card a page is built around.
    var hero = false
    var body: some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        let edge = tint ?? Look.violet
        ZStack {
            shape.fill(Color(hex: 0x1A1650).opacity(0.62))
            shape.fill(LinearGradient(colors: [(tint ?? Color(hex: 0x5A4BFF)).opacity(tint == nil ? 0.22 : 0.34), (tint ?? Color(hex: 0x2A2380)).opacity(0.06)],
                                      startPoint: .topLeading, endPoint: .bottomTrailing))
            // Light catching the top edge.
            shape.fill(LinearGradient(colors: [.white.opacity(0.08), .clear], startPoint: .top, endPoint: .center))
        }
        .overlay(shape.strokeBorder(LinearGradient(colors: [edge.opacity(0.95), Look.blue.opacity(0.45), edge.opacity(0.30), edge.opacity(0.60)],
                                                   startPoint: .topLeading, endPoint: .bottomTrailing), lineWidth: hero ? 1.6 : 1.2))
        .shadow(color: edge.opacity(hero ? 0.45 : 0.22), radius: hero ? 18 : 10, y: 2)
        .accessibilityHidden(true)
    }
}

extension View {
    /// Puts the view on a glass panel (Aurora) or the theme's own card (the Pro themes).
    @ViewBuilder func glass(radius: CGFloat = 22, tint: Color? = nil, hero: Bool = false) -> some View {
        if Look.aurora {
            background { GlassPanel(radius: radius, tint: tint, hero: hero) }
        } else {
            background(HandyColor.surfaceRaised, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: radius, style: .continuous).stroke((tint ?? HandyColor.border).opacity(tint == nil ? 1 : 0.4), lineWidth: 1))
        }
    }
}

/// The round glass close button at the top-left of every page.
struct PageCloseButton: View {
    var id = "page-back"
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: "xmark").font(.nunito(size: 16, weight: .bold)).foregroundStyle(HandyColor.textPrimary)
                .frame(width: 44, height: 44)   // spec §4: Close Button 44×44, glass r=22
                .background { if Look.aurora { GlassPanel(radius: 22) } else { Circle().fill(HandyColor.surface) } }
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(L("Close"))
        .accessibilityIdentifier(id)
    }
}

enum GlassAppearance {
    /// System controls drawn by UIKit (segmented pickers, switches) take the look too: lime for the picked choice.
    static func install() {
        let seg = UISegmentedControl.appearance()
        guard Look.aurora else {
            seg.selectedSegmentTintColor = nil; seg.backgroundColor = nil
            seg.setTitleTextAttributes(nil, for: .selected); seg.setTitleTextAttributes(nil, for: .normal)
            UISwitch.appearance().onTintColor = nil
            return
        }
        seg.selectedSegmentTintColor = UIColor(red: 0xC8 / 255, green: 0xF5 / 255, blue: 0x60 / 255, alpha: 1)
        seg.backgroundColor = UIColor(red: 0x1A / 255, green: 0x16 / 255, blue: 0x50 / 255, alpha: 0.75)
        seg.setTitleTextAttributes([.foregroundColor: UIColor(red: 0x0B / 255, green: 0x0A / 255, blue: 0x2A / 255, alpha: 1),
                                    .font: UIFont.nunito(size: 14, weight: .semibold)], for: .selected)
        seg.setTitleTextAttributes([.foregroundColor: UIColor(white: 0.92, alpha: 0.85),
                                    .font: UIFont.nunito(size: 14, weight: .medium)], for: .normal)
        UISwitch.appearance().onTintColor = UIColor(red: 0xC8 / 255, green: 0xF5 / 255, blue: 0x60 / 255, alpha: 1)
    }
}

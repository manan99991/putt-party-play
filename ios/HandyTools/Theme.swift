import SwiftUI

// ---------------------------------------------------------------------------------------------
// Tokens. One accent, two modes. Views reference these — never a raw hex.
// ---------------------------------------------------------------------------------------------

/// Colour tokens now resolve through the active theme (see TenzyTheme / ThemeManager). Every view
/// already reads `HandyColor.*`, so switching the theme re-skins the whole app with no call-site
/// changes. Status colours (danger/success/amber) and the sticky-note/warning tints stay constant.
enum HandyColor {
    // Made for a light page, these three were dark green, dark orange and deep red on the dark blue one (23 Dec, "receipts added" could
    // hardly be read): each has a light twin for a dark look.
    static var danger: Color { twin(0xE53935, 0xFF8A80) }
    static var success: Color { twin(0x2E7D32, 0x7BE495) }
    static var amber: Color { twin(0xB26A00, 0xFFC46B) }
    private static func twin(_ light: UInt32, _ dark: UInt32) -> Color { ActiveTheme.shared.theme.isDark ? Color(hex: dark) : .adaptive(light: light, dark: dark) }
    /// Behind white words.
    static let dangerFill = Color(hex: 0xE53935), successFill = Color(hex: 0x2E7D32)
    static let warningSoft = Color.adaptive(light: 0xFFF4E5, dark: 0x2A2214)
    static let sticky = Color.adaptive(light: 0xFFF6B3, dark: 0x3A3418)

    private static var t: ThemeTokens { ActiveTheme.shared.tokens }
    static var accent: Color { t.accent }
    /// Text/icon colour that sits on an accent-filled button; white on most themes, dark on bright ones (Aurora).
    static var onAccent: Color { t.onAccent }
    static var accentPressed: Color { t.accentPressed }
    static var accentSoft: Color { t.accentSoft }
    static var bg: Color { t.bg }
    static var surface: Color { t.surface }
    static var surfaceRaised: Color { t.surfaceRaised }
    static var textPrimary: Color { t.textPrimary }
    static var textSecondary: Color { t.textSecondary }
    static var border: Color { t.border }
}

/// The five Tenzy looks. Daylight is free and keeps the app's existing light/dark behaviour; the
/// other four are fixed-look Pro themes with the exact tokens from the design handoff.
enum TenzyTheme: String, CaseIterable, Identifiable {
    case daylight, midnight, warmPaper, neoPop, mono, aurora
    var id: String { rawValue }
    var isPro: Bool { self != .aurora }   // exactly one free theme — Aurora, the default look
    var isDark: Bool { self == .midnight || self == .aurora }
    var title: String {
        switch self {
        case .daylight: return "Daylight"; case .midnight: return "Midnight"
        case .warmPaper: return "Warm Paper"; case .neoPop: return "Neo Pop"; case .mono: return "Mono"
        case .aurora: return "Aurora"
        }
    }
    var blurb: String {
        switch self {
        case .daylight: return "Clean and bright"
        case .midnight: return "Dark glass, neon glow"
        case .warmPaper: return "Editorial, warm, matte"
        case .neoPop: return "Bold, playful, punchy"
        case .mono: return "Minimal, stealth"
        case .aurora: return "Bold gradients on dark — the default"
        }
    }
    /// A small swatch gradient for the picker — the theme's tile gradient.
    var swatch: [Color] {
        switch self {
        case .daylight: return [Color(hex: 0x1F5EFF), Color(hex: 0x1649D6)]
        case .midnight: return [Color(hex: 0x1E3A8A), Color(hex: 0x3DE1FF)]
        case .warmPaper: return [Color(hex: 0xC2502E), Color(hex: 0xE0795A)]
        case .neoPop: return [Color(hex: 0xFF2D87), Color(hex: 0xFF8A00)]
        case .mono: return [Color(hex: 0x1A1A1A), Color(hex: 0x000000)]
        case .aurora: return [Color(hex: 0x7B5CFF), Color(hex: 0xFF4FA3)]
        }
    }
    var tokens: ThemeTokens {
        switch self {
        case .daylight:
            return ThemeTokens(
                accent: Color(hex: 0x1F5EFF), accentPressed: Color(hex: 0x1649D6),
                accentSoft: .adaptive(light: 0xE8EEFF, dark: 0x16224A),
                bg: .adaptive(light: 0xF6F7FB, dark: 0x0E0E12),
                surface: .adaptive(light: 0xFFFFFF, dark: 0x16161C),
                surfaceRaised: .adaptive(light: 0xFFFFFF, dark: 0x1C1C24),
                textPrimary: .adaptive(light: 0x0E0E12, dark: 0xF2F2F5),
                textSecondary: .adaptive(light: 0x5C5F6E, dark: 0xA3A6B5),
                border: Color(UIColor { $0.userInterfaceStyle == .dark ? UIColor.white.withAlphaComponent(0.10) : UIColor.black.withAlphaComponent(0.08) }),
                onAccent: .white)
        case .midnight:  return .fixed(accent: 0x3DE1FF, pressed: 0x16B6D6, bg: 0x0B0E14, surface: 0x141925, raised: 0x1C2230, text: 0xEAF2FF, onAccent: 0x04222B)   // white on this bright cyan could not be read
        case .warmPaper: return .fixed(accent: 0xC2502E, pressed: 0x9E3F22, bg: 0xF6F1E7, surface: 0xEFE8D8, raised: 0xFFFFFF, text: 0x1C1A17)
        case .neoPop:    return .fixed(accent: 0xFF2D87, pressed: 0xD81B6C, bg: 0xFBF7F2, surface: 0xFFFFFF, raised: 0xFFFFFF, text: 0x141414)
        case .mono:      return .fixed(accent: 0xFF5A1F, pressed: 0xE04715, bg: 0xFFFFFF, surface: 0xF2F2F2, raised: 0xFFFFFF, text: 0x0A0A0A)
        // Direction C: dark aurora ground, lime action colour with dark text on it.
        // 13 Dec: the Figma glass look. Surfaces are see-through violet so the aurora shows through every card; edges
        // are violet light; the secondary text is a soft lavender; the action colour is the concepts' lime.
        // Tokens aligned exactly to docs/figma_design_spec.md (§1): color/glass #1A1650 @62%, color/line #8D7CFF @40%,
        // color/text2 #C9C2F5, color/ink #0B0A2A, color/lime #C8F560, color/bg #070620, color/text #F5F3FF.
        case .aurora:
            return ThemeTokens(
                accent: Color(hex: 0xC8F560), accentPressed: Color(hex: 0xA9D63F),
                accentSoft: Color(hex: 0xC8F560).opacity(0.16),
                bg: Color(hex: 0x070620),
                surface: Color(hex: 0x1A1650).opacity(0.62), surfaceRaised: Color(hex: 0x1D1953),
                textPrimary: Color(hex: 0xF5F3FF), textSecondary: Color(hex: 0xC9C2F5),
                border: Color(hex: 0x8D7CFF).opacity(0.40), onAccent: Color(hex: 0x0B0A2A))
        }
    }
}

struct ThemeTokens {
    let accent, accentPressed, accentSoft, bg, surface, surfaceRaised, textPrimary, textSecondary, border, onAccent: Color
    /// Fixed-look theme: derive the soft/secondary/border tints from the base tokens.
    static func fixed(accent: UInt32, pressed: UInt32, bg: UInt32, surface: UInt32, raised: UInt32, text: UInt32, onAccent: UInt32 = 0xFFFFFF) -> ThemeTokens {
        let txt = Color(hex: text)
        return ThemeTokens(
            accent: Color(hex: accent), accentPressed: Color(hex: pressed),
            accentSoft: Color(hex: accent).opacity(0.16),
            bg: Color(hex: bg), surface: Color(hex: surface), surfaceRaised: Color(hex: raised),
            textPrimary: txt, textSecondary: txt.opacity(0.62), border: txt.opacity(0.12), onAccent: Color(hex: onAccent))
    }
}

/// Holds the active theme, persists it, and gates the Pro themes: a non-Pro user always renders as
/// Daylight even if a Pro theme is stored (e.g. their subscription lapsed).
/// Non-isolated snapshot the colour tokens read from — so HandyColor stays reachable from any context
/// (it isn't tied to the main actor). ThemeManager writes `theme` on the main actor; the resolved
/// tokens are cached so a colour read never rebuilds them.
final class ActiveTheme {
    static let shared = ActiveTheme()
    var theme: TenzyTheme { didSet { tokens = theme.tokens } }
    private(set) var tokens: ThemeTokens
    private init() {
        let t = TenzyTheme(rawValue: UserDefaults.standard.string(forKey: "tenzyTheme") ?? "") ?? .aurora
        theme = t; tokens = t.tokens
    }
}

/// Holds the user's chosen theme, persists it, and is observed by the UI so a switch re-skins live.
/// Pro themes are gated at selection time (the Settings picker checks Pro), so a free user can't pick
/// one — no gating is needed in the render path.
@MainActor final class ThemeManager: ObservableObject {
    static let shared = ThemeManager()
    private static let key = "tenzyTheme"
    @Published var current: TenzyTheme {
        didSet { UserDefaults.standard.set(current.rawValue, forKey: Self.key); ActiveTheme.shared.theme = current; GlassAppearance.install(); NunitoAppearance.install() }
    }
    private init() {
        // The visual pass (and UI tests) can pin a look with "-theme <name>", so a run can be captured in any theme.
        if (Launch.screenshots || Launch.uitest), let i = Launch.args.firstIndex(of: "-theme"), i + 1 < Launch.args.count, let forced = TenzyTheme(rawValue: Launch.args[i + 1]) {
            current = forced
        } else {
            current = TenzyTheme(rawValue: UserDefaults.standard.string(forKey: Self.key) ?? "") ?? .aurora
        }
        ActiveTheme.shared.theme = current
        GlassAppearance.install()
        NunitoAppearance.install()
    }
}

enum HandySpacing {
    static let s4: CGFloat = 4, s8: CGFloat = 8, s12: CGFloat = 12, s16: CGFloat = 16
    static let s20: CGFloat = 20, s24: CGFloat = 24, s32: CGFloat = 32, s48: CGFloat = 48
    static let gutter: CGFloat = 20
    static let touchTarget: CGFloat = 48
    static let primaryButtonHeight: CGFloat = 52
    static let compactButtonHeight: CGFloat = 44
    static let chipHeight: CGFloat = 44
    static let adReservedHeight: CGFloat = 60
}

enum HandyRadius {
    static let small: CGFloat = 8, input: CGFloat = 12, card: CGFloat = 16, sheet: CGFloat = 24
}

enum HandyFont {
    static let display = Font.nunito(size: 34, weight: .bold)
    static let title = Font.nunito(size: 22, weight: .semibold)
    static let cardTitle = Font.nunito(size: 17, weight: .semibold)
    static let body = Font.nunito(size: 16)
    static let bodyStrong = Font.nunito(size: 16, weight: .semibold)
    static let caption = Font.nunito(size: 13)
    static let micro = Font.nunito(size: 12, weight: .medium)
}

enum HandyMotion {
    static let fast: Double = 0.12, base: Double = 0.20, slow: Double = 0.28
    static let pressScale: CGFloat = 0.98
}

// Motion additions (prompt 1): enter/exit curves, sheet timing, bubble spring spec,
// list-item stagger timing, reduce-motion crossfade, haptics. No existing token values changed.
extension HandyMotion {
    /// Ease-out for enter, ease-in for exit. Things slide and fade; they never bounce.
    static var enter: Animation { .easeOut(duration: base) }
    static var exit: Animation { .easeIn(duration: base) }
    static var sheet: Animation { .easeOut(duration: slow) }
    static var crossfade: Animation { .easeOut(duration: fast) }
    /// List items: fade + 8pt slide, staggered 30ms, max 6 staggered.
    static func listDelay(index: Int) -> Double { Double(min(index, 5)) * 0.03 }
    /// Floating-bubble snap spring: damping ratio 0.8 (stiffness 100 / damping 16 ≈ ζ 0.8).
    /// Overshoot is capped at 2pt at the call site; the bubble dims to 70% after 3s idle.
    static let bubbleSpring: Animation = .interpolatingSpring(stiffness: 100, damping: 16)
    static let bubbleIdleDimDelay: Double = 3.0
    static let bubbleDimOpacity: Double = 0.7
    static let listSlide: CGFloat = 8
}

/** Haptics: light on chip select/toggle, medium on clip saved, success on "Added to home screen". */
enum HandyHaptics {
    static func light() { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
    static func medium() { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
    static func success() { UINotificationFeedbackGenerator().notificationOccurred(.success) }
}

// ---------------------------------------------------------------------------------------------
// Components
// ---------------------------------------------------------------------------------------------

/** Level-1 card: surface + hairline. */
struct HandyCardStyle: ViewModifier {
    var padding: CGFloat = HandySpacing.s16
    func body(content: Content) -> some View {
        if Look.aurora {
            content.padding(padding).background { GlassPanel(radius: 20) }
        } else {
            content
                .padding(padding)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        }
    }
}

/** Level-2 card: a raised surface that catches the light. Same shape as the level-1 card, but on the
    `surfaceRaised` tone with a soft drop shadow so it lifts off the Ground instead of sitting flat on
    it. Shadow is deep on dark themes, feather-light on bright ones, so it reads on every look. Use it
    for the hero cards a screen is built around (the builder starters, the tool catalog). */
struct HandyRaisedCardStyle: ViewModifier {
    var padding: CGFloat = HandySpacing.s16
    var radius: CGFloat = HandyRadius.card
    @Environment(\.colorScheme) private var scheme
    func body(content: Content) -> some View {
        if Look.aurora {
            content.padding(padding).background { GlassPanel(radius: max(radius, 20)) }
        } else {
            raised(content)
        }
    }
    private func raised(_ content: Content) -> some View {
        content
            .padding(padding)
            .background(HandyColor.surfaceRaised, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: radius, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            .shadow(color: .black.opacity(scheme == .dark ? 0.38 : 0.10), radius: 12, x: 0, y: 5)
    }
}

/// The app's "ground": a subtle gradient chassis so a screen reads as a lit surface, not a flat void.
/// Theme-aware — it derives entirely from the active tokens, staying gentle on the bright themes and
/// richer on the dark ones. Drop it behind a screen with `.background(Ground())` in place of a flat
/// `HandyColor.bg` fill.
struct Ground: View {
    /// A faint accent glow in the top-trailing corner. On by default; the per-tool pages that already
    /// carry their own art pass `glow: false` so the two don't fight.
    var glow: Bool = true
    var body: some View {
        if Look.aurora { AuroraGround() } else { plain }
    }
    @ViewBuilder private var plain: some View {
        ZStack {
            HandyColor.bg
            // A soft vertical lift: a little brighter toward the top so content sits on a surface.
            LinearGradient(
                colors: [HandyColor.surface.opacity(0.60), HandyColor.bg.opacity(0.0)],
                startPoint: .top, endPoint: .center
            )
            if glow {
                RadialGradient(
                    colors: [HandyColor.accent.opacity(0.10), .clear],
                    center: .topTrailing, startRadius: 0, endRadius: 440
                )
            }
        }
        .ignoresSafeArea()
    }
}

/** Primary: pill, accent, 52pt, full width. Scales 0.98 while pressed. */
struct HandyPrimaryButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var isEnabled
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(HandyFont.bodyStrong)
            .foregroundStyle(isEnabled ? HandyColor.onAccent : HandyColor.accent.opacity(0.5))
            .frame(maxWidth: .infinity, minHeight: HandySpacing.primaryButtonHeight)
            .background(isEnabled ? (configuration.isPressed ? HandyColor.accentPressed : HandyColor.accent) : HandyColor.accentSoft, in: Capsule())
            // The lime pill glows softly on the aurora, as in the concepts.
            .shadow(color: Look.aurora && isEnabled ? HandyColor.accent.opacity(0.38) : .clear, radius: 12, y: 2)
            .scaleEffect(configuration.isPressed ? HandyMotion.pressScale : 1)
            .animation(.easeOut(duration: HandyMotion.fast), value: configuration.isPressed)
    }
}

/** Secondary: pill, transparent, 1.5pt hairline, primary text. */
/// The app's text box: a raised surface with a hairline border and clear text in both themes. Replaces the system
/// rounded-border look, which drew solid black boxes with near-invisible placeholders on the dark screens.
struct HandyFieldStyle: TextFieldStyle {
    func _body(configuration: TextField<Self._Label>) -> some View {
        configuration
            // The hint in an empty box was drawn at the system's faintest level, hard to read on the dark pages.
            .foregroundStyle(HandyColor.textPrimary, HandyColor.textSecondary, HandyColor.textSecondary)
            .padding(.horizontal, 12).padding(.vertical, 10).frame(minHeight: 44)
            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
    }
}
extension TextFieldStyle where Self == HandyFieldStyle {
    static var handy: HandyFieldStyle { HandyFieldStyle() }
}

struct HandySecondaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(HandyFont.bodyStrong)
            .foregroundStyle(HandyColor.textPrimary)
            .frame(maxWidth: .infinity, minHeight: HandySpacing.primaryButtonHeight)
            // A surface under the label: on a tool page with art, the picture showed straight through the button
            // ("Screen light" over the torch beam, 21 Nov audit).
            .background(Look.aurora ? Color(hex: 0x1A1650).opacity(configuration.isPressed ? 0.9 : 0.55) : HandyColor.surface.opacity(configuration.isPressed ? 0.95 : 0.82), in: Capsule())
            // Aurora: an outlined pill lit violet-to-blue, like "Shrink another" in the concepts.
            .overlay(Capsule().strokeBorder(Look.aurora ? AnyShapeStyle(LinearGradient(colors: [Look.violet, Look.blue, Look.violet.opacity(0.7)], startPoint: .leading, endPoint: .trailing)) : AnyShapeStyle(HandyColor.border), lineWidth: 1.5))
            .shadow(color: Look.aurora ? Look.violet.opacity(0.30) : .clear, radius: 10)
            .contentShape(Capsule())
            .scaleEffect(configuration.isPressed ? HandyMotion.pressScale : 1)
            .animation(.easeOut(duration: HandyMotion.fast), value: configuration.isPressed)
    }
}

/** Text: no chrome, accent label, 44pt. */
struct HandyTextButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(HandyFont.bodyStrong)
            .foregroundStyle(HandyColor.accent.opacity(configuration.isPressed ? 0.7 : 1))
            .frame(minHeight: 44)
    }
}

/** Compact primary used inside cards (40pt). */
struct HandyCompactButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.nunito(size: 14, weight: .semibold))
            .foregroundStyle(HandyColor.onAccent)
            .lineLimit(1)
            .fixedSize(horizontal: true, vertical: false)
            .padding(.horizontal, HandySpacing.s16)
            .frame(minHeight: HandySpacing.compactButtonHeight)
            .background(configuration.isPressed ? HandyColor.accentPressed : HandyColor.accent, in: Capsule())
            .contentShape(Capsule())
    }
}

/** The same size, quiet: for a row of several actions, so only the page's one main button is bright (25 Dec). */
struct HandyQuietCompactButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.nunito(size: 14, weight: .semibold))
            .foregroundStyle(HandyColor.textPrimary)
            .lineLimit(1)
            .fixedSize(horizontal: true, vertical: false)
            .padding(.horizontal, HandySpacing.s16)
            .frame(minHeight: HandySpacing.compactButtonHeight)
            .background(HandyColor.surface.opacity(configuration.isPressed ? 0.95 : 0.7), in: Capsule())
            .overlay(Capsule().stroke(HandyColor.border, lineWidth: 1))
            .contentShape(Capsule())
    }
}

/** Pill chip, 36pt. Selected = accentSoft fill + accent text + accent border. */
struct HChip: View {
    let text: String
    let selected: Bool
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(L(text)).font(.nunito(size: 14, weight: .medium))
                .lineLimit(1).fixedSize(horizontal: true, vertical: false)
                .foregroundStyle(Look.aurora ? (selected ? HandyColor.onAccent : HandyColor.textPrimary) : (selected ? HandyColor.accent : HandyColor.textPrimary))
                .padding(.horizontal, HandySpacing.s16)
                .frame(minHeight: HandySpacing.chipHeight)
                // Aurora: the picked choice is a lime pill with a soft glow ("Under 2 MB" in the concepts).
                .background(Look.aurora ? (selected ? HandyColor.accent : Color(hex: 0x1A1650).opacity(0.6)) : (selected ? HandyColor.accentSoft : HandyColor.surface), in: Capsule())
                .overlay(Capsule().stroke(selected ? HandyColor.accent : HandyColor.border, lineWidth: selected ? 1.5 : 1))
                .shadow(color: Look.aurora && selected ? HandyColor.accent.opacity(0.45) : .clear, radius: 8)
        }
        .buttonStyle(.plain)
        .sensoryFeedback(.selection, trigger: selected)
    }
}

/** Amber permission / setup card. */
struct SetupCard<Content: View>: View {
    let title: String
    @ViewBuilder let content: () -> Content
    var body: some View {
        HStack(alignment: .top, spacing: HandySpacing.s12) {
            Image(systemName: "shield").font(.nunito(size: 22)).foregroundStyle(HandyColor.amber)
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(title).font(HandyFont.bodyStrong)
                content()
            }
        }
        .padding(HandySpacing.s16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(HandyColor.warningSoft, in: RoundedRectangle(cornerRadius: HandyRadius.card, style: .continuous))
    }
}

/** Label + live value, slider under. Monospaced digits so the value doesn't jitter. */
struct SliderRow: View {
    let label: String
    let valueText: String
    @Binding var value: Double
    let range: ClosedRange<Double>
    var step: Double = 1
    var body: some View {
        VStack(spacing: HandySpacing.s8) {
            HStack { Text(label).font(HandyFont.body); Spacer(); Text(valueText).font(HandyFont.bodyStrong).monospacedDigit() }
            Slider(value: $value, in: range, step: step).tint(HandyColor.accent)
        }
        .padding(.vertical, HandySpacing.s8)
    }
}

/** Empty state: icon in accentSoft circle, one line, optional second line. */
struct EmptyState: View {
    let icon: String
    let line: String
    var sub: String? = nil
    var body: some View {
        VStack(spacing: HandySpacing.s16) {
            if let art = UIImage(named: "art-ui-empty") {
                Image(uiImage: art).resizable().scaledToFit().frame(width: 96, height: 96).accessibilityHidden(true)
            } else {
                ZStack {
                    Circle().fill(HandyColor.accentSoft).frame(width: 64, height: 64)
                    Image(systemName: icon).font(.nunito(size: 26)).foregroundStyle(HandyColor.accent)
                }
            }
            Text(line).font(HandyFont.body)
            if let sub { Text(sub).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center) }
        }
        .frame(maxWidth: .infinity)
        .padding(.top, HandySpacing.s48)
    }
}

/** Secondary line under a control: the honest-limit note. */
struct LimitNote: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { SayText(text).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
}

/// A message from a tool, in the person's language. When it says a permission is off, the button that opens Tenzy's page in
/// Settings comes with it, so nobody has to go and find it (22 Dec: most tools only named the place).
struct SayText: View {
    let text: String
    init(_ text: String) { self.text = text }
    /// About something Tenzy isn't allowed to use. Settings of the iPhone itself (Dictation, voices, Apple Intelligence,
    /// Background App Refresh, subscriptions) are elsewhere, and the button would lead to the wrong page.
    static func aboutPermission(_ english: String) -> Bool {
        let t = english.lowercased()
        guard t.contains("settings") else { return false }
        if ["general", "accessibility", "apple intelligence", "voice in", "background app refresh", "subscriptions", "accounts"].contains(where: t.contains) { return false }
        return ["allow", "access is off", "off for tenzy", "permission", "location is off", "microphone is off", "needs the camera", "needs photos access"].contains(where: t.contains)
    }
    static func opensSettings(_ shown: String) -> Bool { aboutPermission(shown) || (shown.count > 12 && Localizer.shared.isTranslation(shown, where: aboutPermission)) }
    var body: some View {
        if Self.opensSettings(text) {
            VStack(alignment: .leading, spacing: 2) {
                Text(L(text)).fixedSize(horizontal: false, vertical: true)
                Button { Permission.openSettings() } label: { Label(L("Open Settings"), systemImage: "gearshape") }.textButton()
            }
        } else { Text(L(text)) }
    }
}

/// Lays its children out left-to-right and WRAPS to a new line when the next one wouldn't fit,
/// instead of running off the right edge. This is the fix for the "controls are cut off / I have to
/// scroll sideways to find a chip" class of bug: a row of mode chips becomes two or three short rows,
/// every one visible on the same page. Drop-in replacement for `ScrollView(.horizontal){ HStack{…} }`
/// around a set of chips — same spacing, no scrolling.
struct HandyFlow: Layout {
    var spacing: CGFloat = HandySpacing.s8
    var lineSpacing: CGFloat = HandySpacing.s8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        // A nil/infinite proposed width (happens during a tab transition) must NOT put every item on one row and
        // then wrap to the real count a frame later (the Home "draws 6 then 3" flicker). Fall back to the screen width.
        let pw = proposal.width ?? .infinity
        let maxW = pw.isFinite ? pw : UIScreen.main.bounds.width
        let rows = layout(subviews, maxW: maxW)
        let height = rows.last.map { $0.y + $0.height } ?? 0
        let width = proposal.width ?? rows.map { $0.width }.max() ?? 0
        return CGSize(width: width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let rows = layout(subviews, maxW: bounds.width)
        for row in rows {
            var x = bounds.minX
            for item in row.items {
                let s = subviews[item.index].sizeThatFits(.unspecified)
                subviews[item.index].place(at: CGPoint(x: x, y: bounds.minY + row.y), anchor: .topLeading, proposal: ProposedViewSize(s))
                x += s.width + spacing
            }
        }
    }

    private struct Row { var items: [(index: Int, width: CGFloat)] = []; var y: CGFloat = 0; var width: CGFloat = 0; var height: CGFloat = 0 }

    private func layout(_ subviews: Subviews, maxW: CGFloat) -> [Row] {
        var rows: [Row] = []
        var row = Row()
        var x: CGFloat = 0
        for (i, v) in subviews.enumerated() {
            let s = v.sizeThatFits(.unspecified)
            if !row.items.isEmpty, x + s.width > maxW {
                rows.append(row)
                let nextY = row.y + row.height + lineSpacing
                row = Row(); row.y = nextY; x = 0
            }
            row.items.append((i, s.width))
            x += s.width + spacing
            row.width = max(row.width, x - spacing)
            row.height = max(row.height, s.height)
        }
        if !row.items.isEmpty { rows.append(row) }
        return rows
    }
}

extension View {
    func cardStyle(padding: CGFloat = HandySpacing.s16) -> some View { modifier(HandyCardStyle(padding: padding)) }
    func primaryButton() -> some View { buttonStyle(HandyPrimaryButtonStyle()) }
    func secondaryButton() -> some View { buttonStyle(HandySecondaryButtonStyle()) }
    func textButton() -> some View { buttonStyle(HandyTextButtonStyle()) }
    func compactButton() -> some View { buttonStyle(HandyCompactButtonStyle()) }
    func quietCompactButton() -> some View { buttonStyle(HandyQuietCompactButtonStyle()) }
}

/// Collapsible "How to use" helper pinned at the top of a tool: a few plain steps so someone opening
/// the tool for the first time knows exactly what to do. Expanded the first time, then remembers per
/// tool (by `id`) whether the user collapsed it, so it never nags on repeat visits.
struct HowTo: View {
    let id: String
    let steps: [String]
    @State private var open: Bool
    // Expanded the first time this tool is ever opened, then collapsed on every visit after — the
    // steps are there to find, but they don't take over the screen once you know the tool.
    init(_ id: String, _ steps: [String]) {
        self.id = id; self.steps = steps
        _open = State(initialValue: !UserDefaults.standard.bool(forKey: "howto.seen.\(id)"))
    }
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Button { withAnimation(.easeInOut(duration: 0.2)) { open.toggle() } } label: {
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: "lightbulb.fill").font(.nunito(size: 13)).foregroundStyle(HandyColor.accent)
                    Text(L("How to use")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    Spacer()
                    Image(systemName: open ? "chevron.up" : "chevron.down").font(.nunito(size: 12, weight: .semibold)).foregroundStyle(HandyColor.textSecondary)
                }.frame(minHeight: 44).contentShape(Rectangle())
            }.buttonStyle(.plain).padding(.vertical, -11)
            if open {
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    ForEach(Array(steps.enumerated()), id: \.offset) { i, s in
                        HStack(alignment: .top, spacing: HandySpacing.s8) {
                            Text("\(i + 1)").font(HandyFont.micro).monospacedDigit().foregroundStyle(HandyColor.onAccent)
                                .frame(width: 18, height: 18).background(HandyColor.accent, in: Circle())
                            Text(L(s)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
            }
        }
        .padding(HandySpacing.s12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(HandyColor.accentSoft.opacity(0.6), in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        .onAppear { UserDefaults.standard.set(true, forKey: "howto.seen.\(id)") }
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255, opacity: 1)
    }
    static func adaptive(light: UInt32, dark: UInt32) -> Color {
        Color(UIColor { trait in
            let h = trait.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat((h >> 16) & 0xFF) / 255, green: CGFloat((h >> 8) & 0xFF) / 255, blue: CGFloat(h & 0xFF) / 255, alpha: 1)
        })
    }
}

// MARK: - Home, My stuff and Settings: the Tenzy ground, the mark, and the tiles

/// The Tenzy ground for Home, My stuff and Settings: the theme's own two colours washing through a soft mesh — deep
/// enough to feel like a place of its own, quiet enough that every word on it stays crisp. Drawn once, never animated.
struct TenzyBackdrop: View {
    @ObservedObject private var theme = ThemeManager.shared
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        if theme.current == .aurora { AuroraGround() } else { mesh }
    }
    @ViewBuilder private var mesh: some View {
        let sw = theme.current.swatch
        let a = sw.first ?? HandyColor.accent, b = sw.last ?? HandyColor.accent
        let dark = theme.current.isDark || (theme.current == .daylight && scheme == .dark)
        let k: Double = dark ? 0.40 : 0.18
        ZStack {
            HandyColor.bg
            MeshGradient(width: 3, height: 3, points: [
                [0, 0], [0.5, 0], [1, 0],
                [0, 0.5], [0.62, 0.40], [1, 0.5],
                [0, 1], [0.5, 1], [1, 1],
            ], colors: [
                a.opacity(k), b.opacity(k * 0.85), a.opacity(k * 0.55),
                b.opacity(k * 0.45), a.opacity(0), b.opacity(k * 0.35),
                a.opacity(0), b.opacity(k * 0.22), a.opacity(0),
            ])
            // Settle toward the bottom so the tab bar and the last row sit on calm ground.
            LinearGradient(colors: [HandyColor.bg.opacity(0), HandyColor.bg.opacity(0.55)], startPoint: .center, endPoint: .bottom)
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// The Tenzy mark, worn like a profile picture: a glowing disc in the theme's colours inside a ring.
struct TenzyMark: View {
    var size: CGFloat = 58
    var symbol: String = "sparkles"
    @ObservedObject private var theme = ThemeManager.shared
    var body: some View {
        let sw = theme.current.swatch
        ZStack {
            Circle().fill(LinearGradient(colors: sw, startPoint: .topLeading, endPoint: .bottomTrailing))
            Image(systemName: symbol).font(.nunito(size: size * 0.42, weight: .bold)).foregroundStyle(.white)
        }
        .frame(width: size, height: size)
        .padding(3)
        .overlay(Circle().stroke(AngularGradient(colors: sw + [sw.first ?? .white], center: .center), lineWidth: 2.5))
        .shadow(color: (sw.first ?? .black).opacity(0.35), radius: 10, y: 4)
        .accessibilityHidden(true)
    }
}

/// The face of a gradient tile: the colour, deepened toward the bottom so white words read, with the tile's own mark
/// large and faint in the corner — like the art on a post.
struct PostTileGround: View {
    let hex: UInt32
    var icon: String? = nil
    var body: some View {
        let tint = Color(hex: hex)
        ZStack(alignment: .topTrailing) {
            LinearGradient(colors: [tint.mix(with: .black, by: 0.12), tint.mix(with: .black, by: 0.38)], startPoint: .topLeading, endPoint: .bottomTrailing)
            if let icon {
                Image(systemName: icon).font(.nunito(size: 50, weight: .bold)).foregroundStyle(.white.opacity(0.13))
                    .rotationEffect(.degrees(-12)).offset(x: 12, y: -6)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(.white.opacity(0.14), lineWidth: 1))
        .shadow(color: tint.opacity(0.28), radius: 8, y: 4)
        .accessibilityHidden(true)
    }
}

/// Tenzy's own colours as a deep, lit gradient: the ground of each tab's hero card (Manan, 24 Nov: "a better background
/// and a gradient design — Tenzy's own branding — it has to pop out"). Follows the theme, so every theme gets its own.
/// The left side, where the words sit, stays the darkest so white text reads on every theme.
struct BrandGround: View {
    var radius: CGFloat = 24
    /// The faint mark in the top corner: the tab's own symbol.
    var symbol: String = "sparkles"
    @ObservedObject private var theme = ThemeManager.shared
    var body: some View {
        let sw = theme.current.swatch
        let a = sw.first ?? HandyColor.accent, b = (sw.last ?? HandyColor.accent).mix(with: .black, by: 0.22)
        ZStack(alignment: .topTrailing) {
            MeshGradient(width: 3, height: 3, points: [
                [0, 0], [0.5, 0], [1, 0],
                [0, 0.5], [0.58, 0.42], [1, 0.5],
                [0, 1], [0.5, 1], [1, 1],
            ], colors: [
                a.mix(with: .black, by: 0.08), a.mix(with: b, by: 0.55), b,
                a.mix(with: .black, by: 0.22), a.mix(with: b, by: 0.4), b.mix(with: .black, by: 0.12),
                a.mix(with: .black, by: 0.38), a.mix(with: b, by: 0.3).mix(with: .black, by: 0.3), b.mix(with: .black, by: 0.32),
            ])
            // Light catching the top edge, like glass.
            LinearGradient(colors: [.white.opacity(0.16), .clear], startPoint: .top, endPoint: .center)
            Image(systemName: symbol).font(.nunito(size: 118, weight: .bold)).foregroundStyle(.white.opacity(0.10))
                .rotationEffect(.degrees(-14)).offset(x: 30, y: -24)
        }
        .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: radius, style: .continuous).stroke(.white.opacity(0.18), lineWidth: 1))
        .shadow(color: a.opacity(0.35), radius: 16, y: 8)
        .accessibilityHidden(true)
    }
}

/// The head of a tab: its hero card in Tenzy's colours — the tab's symbol, its name and what it's for.
struct TabHero<Extra: View>: View {
    let title: String
    let line: String
    let symbol: String
    @ViewBuilder var extra: () -> Extra
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(spacing: HandySpacing.s12) {
                Image(systemName: symbol).font(.nunito(size: 22, weight: .bold)).foregroundStyle(.white)
                    .frame(width: 48, height: 48)
                    .background(.white.opacity(0.18), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(.white.opacity(0.25), lineWidth: 1))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(L(title)).font(.nunito(size: 26, weight: .heavy)).foregroundStyle(.white)
                        .lineLimit(1).minimumScaleFactor(0.7).accessibilityAddTraits(.isHeader)
                    Text(L(line)).font(.nunito(size: 13, weight: .medium)).foregroundStyle(.white.opacity(0.88))
                        .lineLimit(2).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
            extra()
        }
        .padding(HandySpacing.s16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background { BrandGround(symbol: symbol) }
    }
}

extension TabHero where Extra == EmptyView {
    init(title: String, line: String, symbol: String) { self.init(title: title, line: line, symbol: symbol) { EmptyView() } }
}

/// A small "start with what you have" tile on Home: six fit in one row.
struct HaveChip: View {
    let title: String
    let icon: String
    let hex: UInt32
    var height: CGFloat = 58
    var body: some View {
        VStack(spacing: 4) {
            Image(systemName: icon).font(.nunito(size: 17, weight: .bold)).foregroundStyle(.white).accessibilityHidden(true)
            Text(L(title)).font(.nunito(size: 11, weight: .bold)).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: .infinity, minHeight: height, maxHeight: height)
        .background(PostTileGround(hex: hex))
        .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}

/// One tool on Home's picked tab: its own icon and its name, so every tool is visible as itself. `compact` lays the
/// icon beside the name in a shorter tile, for short screens (an iPhone SE, a folded phone) so a full tab still fits.
struct HomeToolTile: View {
    let tool: Tool
    let hex: UInt32
    var compact = false
    /// The job name ("Sign a PDF"), falling back to the tool's own name.
    private var title: String { L(HomeShelves.jobName(tool.id) ?? tool.name) }
    var body: some View {
        Group {
            if compact {
                // Short screens: the words alone, so a two-line job name always fits (an icon beside it left ~9
                // letters a line). The tab's colour on the border keeps the group visible.
                name
                    .padding(.horizontal, 8)
                    .frame(maxWidth: .infinity, minHeight: 48, maxHeight: 48, alignment: .leading)
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    ToolIconBadge(id: tool.id, symbol: tool.icon, size: 28)
                    Spacer(minLength: 0)
                    name
                }
                .padding(10)
                .frame(maxWidth: .infinity, minHeight: 74, maxHeight: 74, alignment: .leading)
            }
        }
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Color(hex: hex).opacity(0.45), lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .combine)
        .accessibilityLabel(title)
        .accessibilityHint(L(tool.blurb))
    }
    /// One size everywhere (23 Nov audit: shrink-to-fit made tile names uneven); names are chosen to fit two lines.
    private var name: some View {
        Text(title).font(.nunito(size: compact ? 12 : 13, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
            .lineLimit(2).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
    }
}

/// One of Home's twelve: the job's icon over a one-line name, four across. A Pro tool shows a small lock for free users.
struct HomePickTile: View {
    let pick: HomePicks.Pick
    var locked = false
    var height: CGFloat = 72
    var body: some View {
        VStack(spacing: 5) {
            ToolIconBadge(id: pick.id == "myreminders" ? "" : pick.id, symbol: pick.icon, size: height < 62 ? 26 : 30)
            Text(L(pick.title)).font(.nunito(size: 12, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                .lineLimit(1).minimumScaleFactor(0.75)
        }
        .padding(.horizontal, 4)
        .frame(maxWidth: .infinity, minHeight: height, maxHeight: height)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Color(hex: pick.hex).opacity(0.45), lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .combine)
        .accessibilityLabel(L(pick.title) + (locked ? ", " + L("Pro") : ""))
    }
}

/// A Business job tile: the same shape as a tool tile, for jobs that run a ready-made chain.
struct HomeJobTile: View {
    let title: String
    let icon: String
    let hex: UInt32
    var compact = false
    /// The tool art to show instead of the plain symbol (Business jobs borrow their tool's picture).
    var artID: String? = nil
    var body: some View {
        Group {
            if compact {
                Text(L(title)).font(.nunito(size: 12, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(2).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 8)
                    .frame(maxWidth: .infinity, minHeight: 48, maxHeight: 48, alignment: .leading)
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    if let artID, ToolArt.image(artID) != nil {
                        ToolIconBadge(id: artID, symbol: icon, size: 28).accessibilityHidden(true)
                    } else {
                        Image(systemName: icon).font(.nunito(size: 14, weight: .bold)).foregroundStyle(.white)
                            .frame(width: 28, height: 28)
                            .background(Color(hex: hex), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .accessibilityHidden(true)
                    }
                    Spacer(minLength: 0)
                    Text(L(title)).font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                        .lineLimit(2).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                }
                .padding(10)
                .frame(maxWidth: .infinity, minHeight: 74, maxHeight: 74, alignment: .leading)
            }
        }
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Color(hex: hex).opacity(0.45), lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .combine)
        .accessibilityLabel(L(title))
    }
}

/// One uniform tile — every tile on Home and My stuff is this one shape, so the grid lines up like a profile's posts.
struct PostTile: View {
    let title: String
    let icon: String
    let hex: UInt32
    var sub: String? = nil
    var height: CGFloat = 76
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Image(systemName: icon).font(.nunito(size: 18, weight: .bold)).foregroundStyle(.white).accessibilityHidden(true)
            Spacer(minLength: 0)
            Text(L(title)).font(.nunito(size: 14, weight: .bold)).foregroundStyle(.white)
                .lineLimit(2).minimumScaleFactor(0.75).multilineTextAlignment(.leading)
            if let sub { Text(L(sub)).font(.nunito(size: 10, weight: .semibold)).foregroundStyle(.white.opacity(0.85)).lineLimit(1) }
        }
        .padding(10)
        .frame(maxWidth: .infinity, minHeight: height, maxHeight: height, alignment: .leading)
        .background(PostTileGround(hex: hex, icon: icon))
        .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}

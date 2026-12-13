import SwiftUI

// MARK: - Per-tool background art
//
// The delivered art set ships as asset-catalog imagesets named
//   bg_<id>_<theme>_<variant>_<card|page>
// where <theme> is the lowercased TenzyTheme raw value, and <variant> is the light/dark cut that
// actually exists for that theme (daylight ships both and follows the system; midnight is dark; the
// paper / pop / mono themes ship light only). This file centralises the name-building, the
// light/dark selection, and the two on-screen treatments: the home-grid card hero and the full
// tool-page background. One environment value carries the active tool id into the shared ToolPage
// scaffold, so no per-tool view has to be touched.

enum TenzyArt {
    enum Kind: String { case card, page }

    static func themeToken(_ t: TenzyTheme) -> String {
        switch t {
        case .daylight: return "daylight"
        case .midnight: return "midnight"
        case .warmPaper: return "warmpaper"
        case .neoPop: return "neopop"
        case .mono: return "mono"
        case .aurora: return "midnight"   // Aurora reuses Midnight's dark per-tool art (no new imagesets)
        }
    }

    static func variant(_ t: TenzyTheme, _ scheme: ColorScheme) -> String {
        switch t {
        case .daylight: return scheme == .dark ? "dark" : "light"
        case .midnight, .aurora: return "dark"
        default: return "light"
        }
    }

    /// New tools reuse the claymorphic art of the tools they replaced, so the set stays visually
    /// consistent with no new imagesets: See & Read inherits Magnifier's art, Identify the Scene
    /// Describer's, File Opener the Lens's, Warranty the Share-Ready's, Price Check the Live Captions'.
    private static let artAlias: [String: String] = [
        "seeread": "magnify",
        "shrinkvideos": "cleaner",
        "shrinkphotos": "cleaner",
        "identify": "describe",
        "fileviewer": "lens",
        "warranty": "shareready",
        "pricecheck": "livecaptions",
        "invoice": "sorted",
        "mileage": "sorted",
        "pricelist": "sorted",
        "pdfredact": "scrub",
        "pdfannotate": "scan",
        "pdfconvert": "scan",
        "pdfpages": "scan",
        "pdfsign": "scan",
        "pdfprotect": "scan",
        "pdfsearchable": "scan",
        "pdfform": "scan",
        "zipmaker": "shareready",
        "animate": "studio",
        "celebrate": "studio",
        "funny": "studio",
        "beatreel": "studio",
        "trailer": "studio",
        "collage": "stitch",
        "faceemoji": "scrub",
        "comicstrip": "studio",
        "sticker": "studio",
        "medreminder": "rest",
        "daydiary": "rest",
        "brief": "rest",
        "pricewatch": "livecaptions",
        "cards": "datagrab",
        "untangle": "explain",
        "menu": "translate",
        "audioconvert": "audiolab",
        "audiocompress": "audiolab",
        "audiomix": "audiolab",
        "audiotags": "audiolab",
        "ringtone": "audiolab",
        "audioedit": "audiolab",
        "audioclean": "audiolab",
        "soundboard": "audiolab",
        "meetingnotes": "voicenotes",
    ]

    static func name(id: String, theme: TenzyTheme, scheme: ColorScheme, kind: Kind) -> String {
        let art = artAlias[id] ?? id
        return "bg_\(art)_\(themeToken(theme))_\(variant(theme, scheme))_\(kind.rawValue)"
    }
}

extension TenzyArt {
    /// Per-theme tool icon (imageset `ic_<id>_<theme>`). Falls back to nil when a themed icon is
    /// missing so callers can show the SF Symbol instead — nothing ever renders blank.
    static func iconName(id: String, theme: TenzyTheme) -> String? {
        let n = "ic_\(id)_\(themeToken(theme))"
        return UIImage(named: n) != nil ? n : nil
    }
}

/// The tool's themed icon at a given size (transparent art, re-skinned per theme), with the tool's
/// SF Symbol as the fallback.
struct ToolIconBadge: View {
    let id: String
    var symbol: String = "square.grid.2x2"
    var size: CGFloat = 36
    @EnvironmentObject var theme: ThemeManager
    @ObservedObject private var store = StoreManager.shared
    /// 28 Nov (Manan): every Pro tool shows a lock wherever its icon appears, for anyone not on Pro — so free and Pro
    /// are clear at a glance on Home, in every list and in search.
    private var locked: Bool { !store.isPremium && !Launch.screenshots && (TOOLS.first { $0.id == id }?.pro ?? false) }
    var body: some View {
        icon
            .overlay(alignment: .bottomTrailing) {
                if locked {
                    Image(systemName: "lock.fill").font(.system(size: max(7, size * 0.24), weight: .bold)).foregroundStyle(.white)
                        .frame(width: max(13, size * 0.42), height: max(13, size * 0.42))
                        .background(Color.black.opacity(0.72), in: Circle())
                        .overlay(Circle().stroke(.white.opacity(0.5), lineWidth: 0.75))
                        .offset(x: size * 0.12, y: size * 0.12)
                        .accessibilityHidden(true)
                }
            }
    }
    @ViewBuilder private var icon: some View {
        if let art = ToolArt.image(id) {
            Image(uiImage: art).resizable().scaledToFit().frame(width: size, height: size).accessibilityHidden(true)
        } else if let n = TenzyArt.iconName(id: id, theme: theme.current) {
            Image(n).resizable().scaledToFit().frame(width: size, height: size).accessibilityHidden(true)
        } else {
            // No drawn art for this tool yet: its own symbol on a glowing tile in the tool family's colour,
            // so every tool reads at a glance (never a generic placeholder).
            let tint = ToolIconBadge.tint(for: id)
            Image(systemName: symbol).font(.system(size: size * 0.46, weight: .semibold)).foregroundStyle(.white)
                .frame(width: size, height: size)
                .background(LinearGradient(colors: [tint, tint.opacity(0.65)], startPoint: .topLeading, endPoint: .bottomTrailing),
                            in: RoundedRectangle(cornerRadius: size * 0.28, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: size * 0.28, style: .continuous).stroke(.white.opacity(0.25), lineWidth: 1))
                .shadow(color: tint.opacity(0.45), radius: size * 0.18)
                .accessibilityHidden(true)
        }
    }
}

extension ToolIconBadge {
    /// One colour per family of tools, so related tools look related.
    static func tint(for id: String) -> Color {
        switch id {
        case "medreminder", "brief", "daydiary", "untangle", "thinking", "pricewatch": return Color(hex: 0x22C55E)
        case "pdfannotate", "pdfconvert", "pdfpages", "pdfsign", "pdfprotect", "pdfsearchable", "pdfform", "zipmaker": return Color(hex: 0xEF4444)
        case "animate", "celebrate", "funny", "beatreel", "trailer", "collage", "faceemoji", "comicstrip", "sticker": return Color(hex: 0xF59E0B)
        case "audioconvert", "audiocompress", "ringtone", "audioedit", "audiomix", "audiotags", "audioclean", "meetingnotes", "soundboard": return Color(hex: 0x8B5CF6)
        case "menu", "cards": return Color(hex: 0x06B6D4)
        default: return Color(hex: 0x3B82F6)
        }
    }
}

// Active tool id, threaded from ToolDestination down into the shared ToolPage scaffold.
private struct ToolIDKey: EnvironmentKey { static let defaultValue: String = "" }
extension EnvironmentValues {
    var toolID: String {
        get { self[ToolIDKey.self] }
        set { self[ToolIDKey.self] = newValue }
    }
}

/// The tool's themed hero illustration shown as an accent strip along the bottom of a home-grid
/// card. The card's icon/title/blurb sit in a solid surface band above this, so text is always
/// fully crisp; the strip's top edge fades into that band so the join reads as one tile.
struct ToolCardStripArt: View {
    let id: String
    @EnvironmentObject var theme: ThemeManager
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        let name = TenzyArt.name(id: id, theme: theme.current, scheme: scheme, kind: .card)
        ZStack {
            HandyColor.surface
            Image(name)
                .resizable()
                .scaledToFill()
            LinearGradient(
                stops: [
                    .init(color: HandyColor.surface, location: 0.0),
                    .init(color: HandyColor.surface.opacity(0.0), location: 0.65)
                ],
                startPoint: .top, endPoint: .bottom
            )
        }
        .clipped()
        .allowsHitTesting(false)
    }
}

/// Full tool-page background. The art is composed with a clear upper area for the tool's controls;
/// a soft scrim that deepens toward the bottom keeps scrolled content legible without reducing the
/// illustration to a whisper.
struct ToolPageArt: View {
    let id: String
    @EnvironmentObject var theme: ThemeManager
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        let name = TenzyArt.name(id: id, theme: theme.current, scheme: scheme, kind: .page)
        // Aurora (the default): every tool page sits on the same aurora night as the concepts; the tool's own art is in
        // its header instead of behind the controls.
        if theme.current == .aurora { AuroraGround() } else {
        ZStack {
            HandyColor.bg
            Image(name)
                .resizable()
                .scaledToFill()
            LinearGradient(
                colors: [
                    // Deeper through the middle, where loose text and buttons sit: the art stays visible but no
                    // longer runs through the words (Contacts and Flashlight+ captions, 21 Nov audit).
                    HandyColor.bg.opacity(0.22),
                    HandyColor.bg.opacity(0.62),
                    HandyColor.bg.opacity(0.86)
                ],
                startPoint: .top, endPoint: .bottom
            )
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        }
    }
}

import SwiftUI
import UIKit

// ---------------------------------------------------------------------------------------------
// Nunito — the Tenzy typeface from the Figma design (docs/figma_design_spec.md §2).
//
// Four static weights are bundled in HandyTools/Fonts (OFL; credit in Fonts/OFL.txt) and declared
// in Info.plist's UIAppFonts, so iOS loads them at launch and SwiftUI's Font.custom / UIKit's
// UIFont can resolve them by PostScript name:
//     Regular 400  -> "Nunito-Regular"
//     Medium  500  -> "Nunito-Medium"
//     SemiBold 600 -> "Nunito-SemiBold"
//     Bold    700  -> "Nunito-Bold"
//
// `Font.nunito(size:weight:)` is a drop-in for `Font.system(size:weight:)`: it takes the same
// arguments and, like `system(size:)`, renders at a FIXED size (no Dynamic-Type scaling) so the
// rebuild changes the typeface only — every layout stays pixel-identical. Font.custom falls back
// to the system font automatically if a face can't be loaded, so this can never crash or blank text
// (e.g. in a target that doesn't bundle the files). Intentional `design: .monospaced / .rounded /
// .serif` faces (timers, numeric displays) are left on the system font on purpose.
// ---------------------------------------------------------------------------------------------

enum NunitoFace {
    static let regular  = "Nunito-Regular"
    static let medium   = "Nunito-Medium"
    static let semibold = "Nunito-SemiBold"
    static let bold     = "Nunito-Bold"

    /// The nearest bundled Nunito face for a SwiftUI weight. We ship four weights (400/500/600/700);
    /// lighter weights round up to Regular, heavier-than-bold (heavy/black) clamp to Bold.
    static func name(for weight: Font.Weight) -> String {
        switch weight {
        case .ultraLight, .thin, .light, .regular: return regular
        case .medium:                               return medium
        case .semibold:                             return semibold
        case .bold, .heavy, .black:                 return bold
        default:                                    return regular
        }
    }

    /// The same mapping for UIKit, used for native chrome (nav bars, alerts).
    static func uiName(for weight: UIFont.Weight) -> String {
        switch weight {
        case .ultraLight, .thin, .light, .regular: return regular
        case .medium:                               return medium
        case .semibold:                             return semibold
        case .bold, .heavy, .black:                 return bold
        default:                                    return regular
        }
    }
}

extension Font {
    /// Drop-in for `Font.system(size:weight:)` in the Nunito typeface, at a fixed size (matches
    /// `system(size:)`, which does not scale with Dynamic Type, so layouts are unchanged).
    static func nunito(size: CGFloat, weight: Font.Weight = .regular) -> Font {
        .custom(NunitoFace.name(for: weight), fixedSize: size)
    }

    /// Nunito at a size that DOES scale with Dynamic Type (relative to a text style). A distinct name,
    /// not an overload of `nunito`, so the common `.nunito(size:weight:)` stays a single, fast-to-resolve
    /// candidate (an extra overload made one heavy chained expression exceed the type-checker's limit).
    static func nunitoRelative(size: CGFloat, weight: Font.Weight = .regular, relativeTo textStyle: Font.TextStyle) -> Font {
        .custom(NunitoFace.name(for: weight), size: size, relativeTo: textStyle)
    }
}

extension UIFont {
    /// Nunito for UIKit chrome. Falls back to the system font if the face isn't loaded.
    static func nunito(size: CGFloat, weight: UIFont.Weight = .regular) -> UIFont {
        UIFont(name: NunitoFace.uiName(for: weight), size: size) ?? .systemFont(ofSize: size, weight: weight)
    }
}

enum NunitoAppearance {
    /// Point UIKit's shared chrome (navigation-bar titles, bar-button items) at Nunito so native
    /// surfaces match the SwiftUI screens. Called once at launch alongside GlassAppearance.install().
    static func install() {
        let large = UINavigationBar.appearance().largeTitleTextAttributes ?? [:]
        var largeAttrs = large
        largeAttrs[.font] = UIFont.nunito(size: 34, weight: .bold)
        UINavigationBar.appearance().largeTitleTextAttributes = largeAttrs

        let title = UINavigationBar.appearance().titleTextAttributes ?? [:]
        var titleAttrs = title
        titleAttrs[.font] = UIFont.nunito(size: 17, weight: .semibold)
        UINavigationBar.appearance().titleTextAttributes = titleAttrs
    }
}

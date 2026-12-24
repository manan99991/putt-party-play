import Foundation
import SwiftUI

/// App-wide localization. Every user-facing string is written in English in the code and looked up here by
/// its English text, so a translation is pure data in `translations.json` (English → { lang: translation })
/// and adding a language or a string never touches a call site. The device language is read directly from
/// the user's preferred languages, unless they picked one in Settings or on the welcome screen. Anything missing
/// — a string with no entry, a language we don't ship, a malformed file — falls back to the English text,
/// so the UI is never blank or broken. Usage: `Text(L("Add to Reminders"))`, `Text(L(tool.name))`.
func L(_ english: String) -> String { Localizer.shared.translate(english) }
/// Words with names and numbers in them, in the language picked in Tenzy: "Time for %@".
func LF(_ english: String, _ values: CVarArg...) -> String { String(format: L(english), arguments: values) }

final class Localizer {
    static let shared = Localizer()
    /// The app books its alerts again in the new language (they keep the words they were booked with). Set at launch; the Share sheet has none.
    nonisolated(unsafe) static var changed: (@MainActor () -> Void)?

    /// Where the person's own choice is kept ("" or missing = follow the phone).
    static let key = "tenzy.language"
    /// The languages Tenzy speaks, each in its own name, after "Phone language".
    static let choices: [(code: String, name: String)] = [
        ("", "Phone language"), ("en", "English"), ("es", "Español"), ("fr", "Français"), ("de", "Deutsch"),
        ("it", "Italiano"), ("pt", "Português"), ("hi", "हिन्दी"), ("ja", "日本語"), ("zh", "中文"),
    ]

    /// The phone's own top language, two letters.
    /// 6 Dec: picking a language writes AppleLanguages for this app, and from then on iPhone reports that choice as
    /// "the phone's language" — so going back to Phone language stayed on the old pick (German stuck in a test). The
    /// phone's real language is kept from before the first override and used while the override is in place.
    static let phoneKey = "app.language.phone"
    private static var overridden: Bool {
        (UserDefaults.standard.persistentDomain(forName: Bundle.main.bundleIdentifier ?? "") ?? [:])["AppleLanguages"] != nil
    }
    static var phoneLanguage: String {
        if overridden, let saved = UserDefaults.standard.string(forKey: phoneKey), !saved.isEmpty { return saved }
        let pref = Locale.preferredLanguages.first ?? "en"
        return String(pref.split(whereSeparator: { $0 == "-" || $0 == "_" }).first ?? "en").lowercased()
    }

    /// The Share sheet runs outside the app: it reads the choice from the shared settings and the words from the app around it.
    private static let inShareSheet = Bundle.main.bundlePath.hasSuffix(".appex")
    private static var words: URL? {
        if !inShareSheet { return Bundle.main.url(forResource: "translations", withExtension: "json") }
        let app = Bundle.main.bundleURL.deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("translations.json")
        return FileManager.default.isReadableFile(atPath: app.path) ? app : nil
    }
    /// The person's choice in Settings ("" = the phone's language).
    static var chosen: String {
        let c = (inShareSheet ? UserDefaults(suiteName: "group.com.tenzy.toolkit") : .standard)?.string(forKey: key) ?? ""
        return choices.contains { $0.code == c } ? c : ""
    }

    /// The two-letter language the app is showing (es, fr, de, pt, it, hi, ja, zh…), or "en".
    var language: String { lock.lock(); defer { lock.unlock() }; return current }
    private var current: String
    private let lock = NSLock()
    /// Read only when the app isn't in English: 4 MB of text to go through on the way to the first screen (22 Dec).
    private var table: (lang: String, words: [String: String])?

    private init() {
        let c = Self.chosen
        current = c.isEmpty ? Self.phoneLanguage : c
    }
    /// One language's words. The file holds all eight (5 MB, a fifth of a second to go through on the way to the first screen), so the
    /// one in use is kept on its own after the first time, and that takes a few milliseconds.
    private static func read(_ lang: String) -> [String: String] {
        guard let url = words else { return [:] }
        let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        let build = "\(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") ?? "0")-\(size)"
        let kept = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first?.appendingPathComponent("words-\(lang).plist")
        if let kept, let d = try? Data(contentsOf: kept, options: .mappedIfSafe), let p = (try? PropertyListSerialization.propertyList(from: d, format: nil)) as? [String: Any],
           p["build"] as? String == build, let w = p["words"] as? [String: String], !w.isEmpty { return w }
        guard let data = try? Data(contentsOf: url), let all = (try? JSONSerialization.jsonObject(with: data)) as? [String: [String: String]] else { return [:] }
        let w = all.compactMapValues { $0[lang].flatMap { $0.isEmpty ? nil : $0 } }
        if let kept { DispatchQueue.global(qos: .utility).async { try? PropertyListSerialization.data(fromPropertyList: ["build": build, "words": w] as [String: Any], format: .binary, options: 0).write(to: kept, options: .atomic) } }
        return w
    }
    /// The words of the language in use; read once, and again after a change. Call with the lock held.
    private func words(_ lang: String) -> [String: String] {
        if let t = table, t.lang == lang { return t.words }
        let w = Self.read(lang); table = (lang, w); return w
    }

    /// Switch language now ("" = follow the phone). The app's root redraws itself from the saved choice.
    func use(_ code: String) {
        let c = Self.choices.contains { $0.code == code } ? code : ""
        if !Self.overridden { UserDefaults.standard.set(Self.phoneLanguage, forKey: Self.phoneKey) }
        lock.lock(); current = c.isEmpty ? Self.phoneLanguage : c; lock.unlock()
        UserDefaults.standard.set(c, forKey: Self.key)
        UserDefaults(suiteName: "group.com.tenzy.toolkit")?.set(c, forKey: Self.key)
        // iPhone's own buttons and prompts (Paste, permission dialogs) follow this from the next launch.
        if c.isEmpty { UserDefaults.standard.removeObject(forKey: "AppleLanguages") }
        else { UserDefaults.standard.set([c == "zh" ? "zh-Hans" : c], forKey: "AppleLanguages") }
    }

    /// Dates, times and numbers in the language the app is showing, with the phone's region (so "8:00 PM" becomes
    /// "20:00" in German and dates read in that language too).
    var locale: Locale {
        let lang = language
        let base = Locale.current
        if base.language.languageCode?.identifier == lang { return base }
        return Locale(identifier: base.region.map { "\(lang)_\($0.identifier)" } ?? lang)
    }

    /// The chosen language's own name, for Settings and the welcome screen.
    static var chosenName: String {
        let c = chosen
        return c.isEmpty ? L("Phone language") : (choices.first { $0.code == c }?.name ?? "English")
    }

    /// True when `shown`, already in the app's language, is one of the app's own sentences that `rule` picks out in English.
    func isTranslation(_ shown: String, where rule: (String) -> Bool) -> Bool {
        lock.lock(); defer { lock.unlock() }
        guard current != "en" else { return rule(shown) }
        let table = words(current)
        if picked?.language != current {
            var all = Set<String>()
            for (english, said) in table where english.contains("ettings") && rule(english) { all.insert(said) }
            picked = (current, all)
        }
        return picked?.sentences.contains(shown) == true
    }
    /// Only one rule uses it today (SayText.aboutPermission), so one kept set is enough.
    private var picked: (language: String, sentences: Set<String>)?

    func translate(_ english: String) -> String {
        lock.lock()
        let lang = current
        guard lang != "en" else { lock.unlock(); return english }
        let table = words(lang)
        lock.unlock()
        // An empty entry counts as missing, so a gap in the file shows English, never a blank label.
        guard let t = table[english] else { return Self.filled(english, lang, table) ?? english }
        return t
    }

    // MARK: sentences with a name or a number in them

    /// "Added 3 photos." is kept as "Added %@ photos.": the sentence is found by its shape, and what stood in it goes into the translation. 24 Dec:
    /// some two hundred lines put a value straight into the English and stayed English in every language.
    private struct Shape { let re: NSRegularExpression; let to: String; let holes: Int }
    private static let shapeLock = NSLock()
    nonisolated(unsafe) private static var shapes: (lang: String, all: [Shape])?
    nonisolated(unsafe) private static var known: [String: String?] = [:]
    static func filled(_ s: String, _ lang: String, _ table: [String: String]) -> String? {
        guard s.count > 4, s.count < 600, s.contains(" ") || s.contains("%") else { return nil }
        shapeLock.lock(); defer { shapeLock.unlock() }
        if shapes?.lang != lang {
            known = [:]
            // The longest first: "Delete %@ empty contacts?" before "Delete %@".
            let keys = table.keys.filter { $0.contains("%@") && $0.replacingOccurrences(of: "%@", with: "").filter(\.isLetter).count >= 4 }.sorted { $0.count > $1.count }
            shapes = (lang, keys.compactMap { k in
                let p = "^" + k.components(separatedBy: "%@").map(NSRegularExpression.escapedPattern(for:)).joined(separator: "(.+?)") + "$"
                return (try? NSRegularExpression(pattern: p, options: .dotMatchesLineSeparators)).map { Shape(re: $0, to: table[k]!, holes: k.components(separatedBy: "%@").count - 1) }
            })
        }
        if let k = known[s] { return k }
        var found: String?
        for x in shapes!.all {
            guard let m = x.re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)), x.to.components(separatedBy: "%@").count - 1 == x.holes else { continue }
            var out = "", parts = x.to.components(separatedBy: "%@"); out = parts.removeFirst()
            for (i, p) in parts.enumerated() { let v = Range(m.range(at: i + 1), in: s).map { String(s[$0]) } ?? ""; out += (table[v] ?? v) + p }
            found = out; break
        }
        if known.count > 600 { known = [:] }
        known[s] = .some(found); return found
    }
}

/// The language choice as a menu: in Settings and on the welcome screen. Picking one switches the whole app at once.
struct LanguageMenu<Label: View>: View {
    /// Runs after the switch (Settings reopens itself once the app has redrawn).
    var picked: () -> Void = {}
    @ViewBuilder var label: () -> Label
    var body: some View {
        Menu {
            ForEach(Localizer.choices, id: \.code) { c in
                Button {
                    Localizer.shared.use(c.code)
                    Localizer.changed?()
                    picked()
                } label: {
                    if Localizer.chosen == c.code { SwiftUI.Label(c.code.isEmpty ? L(c.name) : c.name, systemImage: "checkmark") }
                    else { Text(c.code.isEmpty ? L(c.name) : c.name) }
                }
            }
        } label: { label() }
        .accessibilityIdentifier("language-menu")
    }
}

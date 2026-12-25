import Foundation
import Speech

/// The languages THIS phone can write out by itself, asked of the phone rather than a fixed list: Apple's long-form
/// transcriber and the older on-device recogniser together. Tenzy never sends a recording away, so a language neither can
/// do is not offered, and asking for one says so instead of forcing the words through English.
enum SpokenLanguages {
    struct Choice: Identifiable, Equatable { let id: String, name: String }

    /// "en_US", "en-US" → one id.
    static func plain(_ id: String) -> String { id.replacingOccurrences(of: "_", with: "-").components(separatedBy: "@")[0] }

    /// One tidy list: each language once per region the phone knows, named in the person's own language, their own
    /// languages first, the rest A to Z. The region is only named where a language has more than one. Pure.
    static func choices(_ ids: [String], preferred: [String] = Locale.preferredLanguages, naming: Locale = .current) -> [Choice] {
        var seen = Set<String>(), kept: [Locale] = []
        for id in ids { let p = plain(id); if seen.insert(p.lowercased()).inserted { kept.append(Locale(identifier: p)) } }
        func code(_ l: Locale) -> String { l.language.languageCode?.identifier ?? l.identifier }
        let many = Dictionary(grouping: kept, by: code).filter { $0.value.count > 1 }
        let mine = preferred.map { code(Locale(identifier: $0)) }
        func rank(_ l: Locale) -> Int { mine.firstIndex(of: code(l)) ?? Int.max }
        let named = kept.map { l -> (Locale, Choice) in
            let id = plain(l.identifier)
            let whole = naming.localizedString(forIdentifier: id) ?? id
            return (l, Choice(id: id, name: many[code(l)] == nil ? naming.localizedString(forLanguageCode: code(l)) ?? whole : whole))
        }
        return named.sorted { a, b in
            let x = rank(a.0), y = rank(b.0)
            return x != y ? x < y : a.1.name.localizedCaseInsensitiveCompare(b.1.name) == .orderedAscending
        }.map(\.1)
    }

    private actor Store {
        var known: [Choice]?
        func all() async -> [Choice] {
            if let known { return known }
            var ids: [String] = []
            if SpeechTranscriber.isAvailable { ids += await SpeechTranscriber.supportedLocales.map(\.identifier) }
            // Making a recogniser per language is slow, so this runs once, here, away from the screen.
            ids += SFSpeechRecognizer.supportedLocales().map(\.identifier).filter { SpeechStream.canDictateOnDevice($0) }
            let made = SpokenLanguages.choices(ids)
            if !made.isEmpty { known = made }
            return made
        }
    }
    private static let store = Store()
    static func all() async -> [Choice] { await store.all() }

    /// Whether the phone can write out this language itself.
    static func canWrite(_ locale: Locale) async -> Bool {
        if SpeechTranscriber.isAvailable, await SpeechTranscriber.supportedLocale(equivalentTo: locale) != nil { return true }
        let id = locale.identifier
        return await Task.detached(priority: .userInitiated) { SpeechStream.canDictateOnDevice(id) }.value
    }

    static func name(_ locale: Locale) -> String {
        Locale.current.localizedString(forLanguageCode: locale.language.languageCode?.identifier ?? "") ?? locale.identifier
    }
}

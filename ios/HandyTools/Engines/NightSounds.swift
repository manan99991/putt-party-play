import AVFoundation
import Foundation
import SoundAnalysis

/// What a night clip is: read on the phone by Apple's own sound reader. A name for a noise, never a health finding.
enum NightSounds {
    enum Kind: String, Codable, CaseIterable { case snoring, talking, coughing, laughing, crying, dog, cat, traffic, weather, door, water, music
        var title: String { ["Snoring", "Talking", "Coughing", "Laughing", "Crying", "Dog", "Cat", "Traffic", "Weather", "Door or knock", "Water", "Music"][Self.allCases.firstIndex(of: self)!] }
        var icon: String { ["zzz", "bubble.left.fill", "lungs.fill", "face.smiling", "drop.fill", "dog.fill", "cat.fill", "car.fill", "cloud.rain.fill", "door.left.hand.closed", "drop.halffull", "music.note"][Self.allCases.firstIndex(of: self)!] }
        /// Words of the reader's own labels ("dog_bark", "car_passing_by") that mean this.
        fileprivate var words: Set<String> {
            switch self {
            case .snoring: return ["snoring", "snore"]
            case .talking: return ["speech", "whispering", "whisper", "babble", "chatter", "shout", "yell", "screaming"]
            case .coughing: return ["cough", "sneeze"]
            case .laughing: return ["laughter", "giggling", "chuckle", "belly"]
            case .crying: return ["crying", "sobbing", "baby"]
            case .dog: return ["dog"]
            case .cat: return ["cat"]
            case .traffic: return ["car", "truck", "motorcycle", "traffic", "siren", "bus", "train", "helicopter", "airplane", "aircraft", "engine"]
            case .weather: return ["rain", "raindrop", "thunder", "thunderstorm", "wind"]
            case .door: return ["door", "knock", "doorbell"]
            case .water: return ["toilet", "faucet", "water", "sink", "bathtub"]
            case .music: return ["music", "singing", "guitar", "piano"]
            }
        }
    }

    /// From how sure the reader was of each label, over the whole clip: the kind it heard best, or nil when nothing stood out.
    static func pick(_ heard: [String: Double]) -> Kind? {
        var best: [Kind: Double] = [:]
        for (label, sure) in heard {
            let parts = Set(label.lowercased().split(whereSeparator: { "_ ".contains($0) }).map(String.init))
            // Snoring first: a snore also sounds a little like an engine or wind.
            for k in Kind.allCases where !k.words.isDisjoint(with: parts) { best[k] = max(best[k] ?? 0, sure * (k == .snoring ? 1.25 : 1)); break }
        }
        return best.max { $0.value < $1.value }.flatMap { $0.value >= 0.35 ? $0.key : nil }
    }

    private final class Ears: NSObject, SNResultsObserving {
        var heard: [String: Double] = [:]
        func request(_ request: SNRequest, didProduce result: SNResult) {
            guard let r = result as? SNClassificationResult else { return }
            for c in r.classifications.prefix(12) { heard[c.identifier] = max(heard[c.identifier] ?? 0, c.confidence) }
        }
    }
    /// The strongest each label got anywhere in the clip. Off the main thread; a clip is under a second's work.
    static func listen(_ url: URL) -> [String: Double] {
        guard let a = try? SNAudioFileAnalyzer(url: url), let q = try? SNClassifySoundRequest(classifierIdentifier: .version1) else { return [:] }
        q.overlapFactor = 0.5
        let ears = Ears(); guard (try? a.add(q, withObserver: ears)) != nil else { return [:] }
        a.analyze(); return ears.heard
    }
}

/// The nights next to each other: how many clips, how long, and how much of it was snoring.
struct NightRow: Equatable, Identifiable {
    let night: Date; let count: Int; let seconds: Double; let snoring: Double
    var id: Date { night }
    /// A night runs from 6 in the evening to 2 in the afternoon and is called by its evening. Newest last.
    static func rows(_ clips: [(date: Date, seconds: Double, snoring: Bool)], last n: Int = 7, cal: Calendar = .current) -> [NightRow] {
        let by = Dictionary(grouping: clips) { c in cal.startOfDay(for: c.date.addingTimeInterval(-15 * 3600)) }
        return by.map { k, v in NightRow(night: k, count: v.count, seconds: v.reduce(0) { $0 + $1.seconds }, snoring: v.filter(\.snoring).reduce(0) { $0 + $1.seconds }) }.sorted { $0.night < $1.night }.suffix(n).map { $0 }
    }
}

/// Sleep mixes of one's own.
struct OwnMix: Codable, Equatable, Identifiable {
    var id = UUID(); var code: String
    static let most = 9
    private static let key = "rest.own.mixes"
    static func load(_ d: UserDefaults = .standard) -> [OwnMix] { d.data(forKey: key).flatMap { try? JSONDecoder().decode([OwnMix].self, from: $0) } ?? [] }
    static func save(_ m: [OwnMix], _ d: UserDefaults = .standard) { if let x = try? JSONEncoder().encode(m) { d.set(x, forKey: key) } }
    /// nil when it's there already, empty, or there are nine.
    static func adding(_ code: String, to m: [OwnMix]) -> [OwnMix]? { code.isEmpty || m.count >= most || m.contains { $0.code == code } ? nil : m + [OwnMix(code: code)] }
}

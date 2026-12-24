import Foundation
import FoundationModels

// Only looks: is Apple's own language model ready on this Mac, and if not, why. Changes nothing.
@main struct Look {
    static func main() async {
        let v = ProcessInfo.processInfo.operatingSystemVersion, m = SystemLanguageModel.default
        print("MODEL| macOS \(v.majorVersion).\(v.minorVersion).\(v.patchVersion), \(ProcessInfo.processInfo.physicalMemory >> 30) GB of memory")
        switch m.availability {
        case .available: print("MODEL| available")
        case .unavailable(let why):
            switch why {
            case .deviceNotEligible: print("MODEL| not available: this Mac isn't one that supports it")
            case .appleIntelligenceNotEnabled: print("MODEL| not available: Apple Intelligence is off")
            case .modelNotReady: print("MODEL| not available: the model isn't downloaded or ready yet")
            @unknown default: print("MODEL| not available: \(why)")
            }
        }
        print("MODEL| this Mac's language is one it knows: \(m.supportsLocale(Locale.current)); English: \(m.supportsLocale(Locale(identifier: "en_US"))); languages: \(m.supportedLanguages.count)")
        guard m.isAvailable else { return }
        for i in 1...3 {
            let t = Date(), s = LanguageModelSession(instructions: "Answer with one word.")
            do { let r = try await s.respond(to: "What is the capital of France?", options: GenerationOptions(sampling: .greedy)); print("MODEL| answer \(i): \(r.content.prefix(40)) in \(String(format: "%.2f", Date().timeIntervalSince(t))) s") }
            catch { print("MODEL| answer \(i) failed: \(error)") }
        }
    }
}

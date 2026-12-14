import Foundation
import Vision
import UIKit

#if canImport(FoundationModels)
import FoundationModels
#endif

extension UIImage {
    /// Redraws the image so its pixels are upright (orientation .up), fixing EXIF-rotated photos
    /// before they go to Vision — otherwise portrait shots come out sideways.
    func normalizedUp() -> UIImage {
        if imageOrientation == .up { return self }
        let fmt = UIGraphicsImageRendererFormat.default()
        fmt.scale = scale
        return UIGraphicsImageRenderer(size: size, format: fmt).image { _ in
            draw(in: CGRect(origin: .zero, size: size))
        }
    }
}

/// Wraps Apple's on-device Foundation Models (iOS 26+, Apple-silicon iPhones). Everything runs
/// locally — no network, no server, no API bill, and nothing leaves the phone. When the model
/// isn't present (older phone / OS), `isAvailable` is false and tools show a graceful fallback.
enum AIEngine {

    enum AIError: LocalizedError {
        case unavailable
        case empty
        case timeout
        var errorDescription: String? {
            switch self {
            case .unavailable: return "On-device AI isn't available on this iPhone."
            case .empty: return "There was nothing to work with."
            case .timeout: return "On-device AI took too long and was stopped."
            }
        }
    }

    /// True in builds made with TENZY_PCC (only after Apple grants the Private Cloud Compute entitlement). Screens that
    /// promise "AI on your phone, nothing uploaded" switch to the Private Cloud Compute wording when this is on.
    static let cloudOn: Bool = {
        #if TENZY_PCC
        return true
        #else
        return false
        #endif
    }()

    /// The person's own choice (Settings › "Use Apple's private cloud"), on unless they turn it off. The privacy policy
    /// promises this switch.
    static var userAllowsCloud: Bool {
        get { UserDefaults.standard.object(forKey: "ai.cloud") as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: "ai.cloud") }
    }

    static var isAvailable: Bool {
        #if canImport(FoundationModels)
        if #available(iOS 26, *) {
            if case .available = SystemLanguageModel.default.availability { return true }
        }
        #endif
        return false
    }

    /// Why the model can't run, in plain language — drives the fallback card's explanation.
    static var availabilityReason: String {
        if isAvailable { return "" }
        return cloudOn
            ? "Apple Intelligence needs an iPhone 15 Pro or newer with it turned on. It's free. Answers come from your phone or Apple's Private Cloud Compute, which keeps nothing."
            : "On-device AI needs an iPhone 15 Pro or newer with Apple Intelligence turned on. It's free, runs entirely on your phone, and nothing is uploaded."
    }

    /// One-shot generation. `instructions` sets the role; `prompt` is the user content. Bounded by a
    /// hard timeout so a wedged on-device model can never hang a tool's spinner — every AI tool falls
    /// back to its built-in engine (or shows a clean error) instead of freezing.
    /// `permissive`: for judging what someone received (a scam text that names an adult site, a threatening email) —
    /// Apple's permissive mode lets the model read sensitive input instead of stopping with "safety guardrails were
    /// triggered". Text answers only; the model still won't write harmful content.
    /// `cloud: false` keeps the job on the phone: anything read from a person's own papers, receipts, photos or IDs,
    /// and quick jobs that don't need the bigger model (they'd only use up the daily cloud allowance).
    static func run(instructions: String, prompt: String, timeout: TimeInterval = 60, permissive: Bool = false, cloud: Bool = true) async throws -> String {
        let trimmed = prompt.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { throw AIError.empty }
        #if canImport(FoundationModels)
        if #available(iOS 26, *), isAvailable {
            return try await withThrowingTaskGroup(of: String.self) { group in
                group.addTask {
                    if permissive {
                        let session = LanguageModelSession(model: SystemLanguageModel(guardrails: .permissiveContentTransformations), instructions: instructions)
                        return try await session.respond(to: trimmed).content
                    }
                    // Cloud first (when switched on), then the phone's own model if the cloud one fails.
                    var lastError: Error = AIError.unavailable
                    for session in bestSessions(instructions: instructions, cloud: cloud) {
                        do { return try await session.respond(to: trimmed).content } catch { lastError = error }
                    }
                    throw lastError
                }
                group.addTask {
                    try await Task.sleep(nanoseconds: UInt64(timeout * 1_000_000_000))
                    throw AIError.timeout
                }
                defer { group.cancelAll() }
                guard let result = try await group.next() else { throw AIError.timeout }
                return result
            }
        }
        #endif
        throw AIError.unavailable
    }

    #if canImport(FoundationModels)
    /// The sessions to try for a text answer, best first. With the TENZY_PCC build flag (set only once Apple has granted
    /// the Private Cloud Compute entitlement) and iOS 27, Apple's larger cloud model comes first when it is available
    /// and this person's daily allowance isn't used up; the phone's own model always follows as the fallback.
    /// Used by the Think box, Describe it and the general text tools. Receipts, scans and IDs stay on the phone.
    @available(iOS 26.0, *)
    static func bestSessions(instructions: String, cloud: Bool = true) -> [LanguageModelSession] {
        var out: [LanguageModelSession] = []
        #if TENZY_PCC
        if cloud, userAllowsCloud, #available(iOS 27.0, *) {
            let cloud = PrivateCloudComputeLanguageModel()
            if case .available = cloud.availability, !cloud.quotaUsage.isLimitReached {
                out.append(LanguageModelSession(model: cloud, instructions: instructions))
            }
        }
        #endif
        out.append(LanguageModelSession(instructions: instructions))
        return out
    }

    /// A structured answer from the best model: the cloud one first (when switched on), then the phone's own.
    /// nil when neither could answer; callers keep their built-in fallback.
    @available(iOS 26.0, *)
    static func generate<T: Generable>(_ type: T.Type, instructions: String, prompt: String,
                                       options: GenerationOptions = GenerationOptions(), cloud: Bool = true) async -> T? {
        for session in bestSessions(instructions: instructions, cloud: cloud) {
            if let r = try? await session.respond(to: prompt, generating: type, options: options) { return r.content }
        }
        return nil
    }
    #endif

    // MARK: - Vision helpers (work on every phone, no Apple Intelligence needed)

    /// Pull all readable text out of an image (printed or handwritten).
    static func recognizeText(_ image: UIImage, fast: Bool = false) async -> String {
        guard let cg = image.normalizedUp().cgImage else { return "" }
        nonisolated(unsafe) let cgSafe = cg
        return await withCheckedContinuation { cont in
            nonisolated(unsafe) let handler = VNImageRequestHandler(cgImage: cgSafe, orientation: .up)
            DispatchQueue.global(qos: .userInitiated).async {
                // Vision calls the completion handler synchronously inside perform(), on this thread.
                // If perform() throws, it is NOT called — so resume once from here as a fallback,
                // guarded so a successful run never double-resumes (which would crash).
                var resumed = false
                let req = VNRecognizeTextRequest { request, _ in
                    let lines = (request.results as? [VNRecognizedTextObservation])?
                        .compactMap { $0.topCandidates(1).first?.string } ?? []
                    resumed = true
                    cont.resume(returning: lines.joined(separator: "\n"))
                }
                req.recognitionLevel = fast ? .fast : .accurate
                req.usesLanguageCorrection = !fast
                // Any language the phone can read — a Chinese menu or a Japanese sign, not just English.
                req.automaticallyDetectsLanguage = true
                do { try handler.perform([req]) } catch { }
                if !resumed { cont.resume(returning: "") }
            }
        }
    }

    /// Best-guess labels for what's in a photo, most confident first.
    static func classify(_ image: UIImage, top: Int = 5) async -> [String] {
        guard let cg = image.normalizedUp().cgImage else { return [] }
        nonisolated(unsafe) let cgSafe = cg
        return await withCheckedContinuation { cont in
            nonisolated(unsafe) let handler = VNImageRequestHandler(cgImage: cgSafe, orientation: .up)
            DispatchQueue.global(qos: .userInitiated).async {
                var resumed = false
                let req = VNClassifyImageRequest { request, _ in
                    let labels = (request.results as? [VNClassificationObservation])?
                        .filter { $0.confidence > 0.1 }
                        .prefix(top)
                        .map { $0.identifier.replacingOccurrences(of: "_", with: " ") } ?? []
                    resumed = true
                    cont.resume(returning: Array(labels))
                }
                do { try handler.perform([req]) } catch { }
                if !resumed { cont.resume(returning: []) }
            }
        }
    }
}

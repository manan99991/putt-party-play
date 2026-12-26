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
        case tooLong
        var errorDescription: String? {
            switch self {
            case .unavailable: return "On-device AI isn't available on this iPhone."
            case .empty: return "There was nothing to work with."
            case .timeout: return "On-device AI took too long and was stopped."
            case .tooLong: return "That was too long for on-device AI in one go."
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
    /// The words stay on the phone unless the caller says `cloud: true` (24 Dec: it was the other way round, so words read off a menu photo, or
    /// off a scan inside a built tool, could go to Apple's servers). Only words someone typed or pasted and meeting notes ask for it: never
    /// anything read from papers, receipts, photos or IDs. CloudTests holds the list.
    static func run(instructions: String, prompt: String, timeout: TimeInterval = 60, permissive: Bool = false, cloud: Bool = false) async throws -> String {
        let trimmed = prompt.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { throw AIError.empty }
        #if canImport(FoundationModels)
        if #available(iOS 26, *), isAvailable {
            // 26 Dec: one question to the model at a time, app-wide (ModelLine); a timed-out one keeps the line until it really ends.
            guard Deadline.Pause.shared.open(.intelligence) else { throw AIError.timeout }
            guard ModelFit.fits(instructions: instructions, prompt: trimmed, window: cloud && cloudOn ? 32_000 : 4096) else { throw AIError.tooLong }
            let r = await ModelLine.shared.ask(seconds: timeout * Deadline.scale) { () -> Result<String, Error>? in
                if Deadline.hanging.contains(.intelligence) { try? await Task.sleep(for: .seconds(3600)); return nil }
                if permissive {
                    let session = LanguageModelSession(model: SystemLanguageModel(guardrails: .permissiveContentTransformations), instructions: instructions)
                    do { return .success(try await session.respond(to: trimmed).content) } catch { return .failure(error) }
                }
                // Cloud first (when switched on), then the phone's own model if the cloud one fails.
                var lastError: Error = AIError.unavailable
                let sessions = bestSessions(instructions: instructions, cloud: cloud)
                for (i, session) in sessions.enumerated() {
                    guard !Task.isCancelled else { break }
                    // The last one is the phone's own model, whose memory is the small one.
                    if i == sessions.count - 1, !ModelFit.fits(instructions: instructions, prompt: trimmed) { lastError = AIError.tooLong; break }
                    do { return .success(try await session.respond(to: trimmed).content) } catch { lastError = error; Diagnostics.shared.crumb("AI: \(Self.kind(of: error))") }
                }
                return .failure(lastError)
            }
            if !Task.isCancelled { Deadline.Pause.shared.note(.intelligence, answered: r != nil) }
            guard let r else { throw AIError.timeout }
            return try r.get()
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
    static func bestSessions(instructions: String, cloud: Bool = false) -> [LanguageModelSession] {
        (cloud ? [cloudSession(instructions: instructions)].compactMap { $0 } : []) + [LanguageModelSession(instructions: instructions)]
    }

    /// The only door to Apple's Private Cloud Compute. nil when this build hasn't got it, the phone is older than iOS 27, the person turned it off in
    /// Settings, Apple isn't ready, or today's allowance is used up: then the phone's own model answers. Never in the simulator or
    /// a test build: asked without Apple's permission in the signature, it stops the app.
    @available(iOS 26.0, *)
    static func cloudSession(instructions: String) -> LanguageModelSession? {
        // Apple's cloud model is only in Xcode 27's SDK (Swift 6.4): an older Xcode builds without it.
        #if TENZY_PCC && compiler(>=6.4)
        #if targetEnvironment(simulator) || DEBUG
        let here = false
        #else
        let here = true
        #endif
        guard here, userAllowsCloud, #available(iOS 27.0, *) else { return nil }
        let cloud = PrivateCloudComputeLanguageModel()
        guard case .available = cloud.availability, !cloud.quotaUsage.isLimitReached else { return nil }
        return LanguageModelSession(model: cloud, instructions: instructions)
        #else
        return nil
        #endif
    }

    /// A structured answer from the best model: the cloud one first (when switched on), then the phone's own.
    /// nil when neither could answer; callers keep their built-in fallback.
    @available(iOS 26.0, *)
    static func generate<T: Generable>(_ type: T.Type, instructions: String, prompt: String,
                                       options: GenerationOptions = GenerationOptions(), cloud: Bool = false, seconds: Double = 60) async -> T? {
        await ask(seconds) {
            for session in bestSessions(instructions: instructions, cloud: cloud) {
                if let r = try? await session.respond(to: prompt, generating: type, options: options) { return r.content }
            }
            return nil
        }
    }

    /// Any question to the model, with a limit that holds. After two that weren't answered it isn't asked for half a minute, so a job
    /// of twenty questions doesn't wait twenty times. The caller always has its built-in way.
    static func ask<T>(_ seconds: Double, _ work: @escaping () async -> T?) async -> T? {
        guard isAvailable, Deadline.Pause.shared.open(.intelligence) else { return nil }
        nonisolated(unsafe) let go = work
        // One at a time app-wide; never cancelled mid-answer (ModelLine says why).
        let r = await ModelLine.shared.ask(seconds: seconds * Deadline.scale) { () -> Carried<T?>? in
            // Tests' "the model never answers": nothing real is running, so it doesn't hold the line.
            if Deadline.hanging.contains(.intelligence) { return nil }
            return Carried(v: await go())
        }
        if !Task.isCancelled { Deadline.Pause.shared.note(.intelligence, answered: r != nil) }
        return r?.v ?? nil
    }

    /// Apple's GenerationError in a few plain words for the diagnostics log (never the words asked).
    @available(iOS 26.0, *)
    static func kind(of error: Error) -> String {
        if let g = error as? LanguageModelSession.GenerationError {
            switch g {
            case .exceededContextWindowSize: return "too long for the model"
            case .guardrailViolation: return "safety filter"
            case .rateLimited: return "rate limited"
            case .concurrentRequests: return "busy with another request"
            case .assetsUnavailable: return "model not ready"
            case .unsupportedLanguageOrLocale: return "language not supported"
            case .decodingFailure: return "answer didn't fit the form"
            case .unsupportedGuide: return "form not supported"
            case .refusal: return "refused"
            @unknown default: return "generation error"
            }
        }
        return "failed"
    }
    #endif

    // MARK: - Vision helpers (work on every phone, no Apple Intelligence needed)

    /// Pull all readable text out of an image (printed or handwritten).
    static func recognizeText(_ image: UIImage, fast: Bool = false) async -> String {
        guard let cg = image.normalizedUp().cgImage else { return "" }
        nonisolated(unsafe) let cgSafe = cg
        return await OffPool.run {
            let req = VNRecognizeTextRequest()
            req.recognitionLevel = fast ? .fast : .accurate
            req.usesLanguageCorrection = !fast
            // Any language the phone can read — a Chinese menu or a Japanese sign, not just English.
            req.automaticallyDetectsLanguage = true
            // A long wait for a full page is still an answer; none at all is not.
            try? VNImageRequestHandler(cgImage: cgSafe, orientation: .up).look([req], seconds: 20)
            return (req.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
        }
    }

    /// Best-guess labels for what's in a photo, most confident first.
    static func classify(_ image: UIImage, top: Int = 5) async -> [String] {
        guard let cg = image.normalizedUp().cgImage else { return [] }
        nonisolated(unsafe) let cgSafe = cg
        return await OffPool.run {
            let req = VNClassifyImageRequest()
            try? VNImageRequestHandler(cgImage: cgSafe, orientation: .up).look([req])
            return Array((req.results ?? []).filter { $0.confidence > 0.1 }.prefix(top).map { $0.identifier.replacingOccurrences(of: "_", with: " ") })
        }
    }
}

import UIKit
import AVFoundation

// The share sheet runs photo and text tools only. The engines it borrows from the app mention two video helpers
// and one image helper that live in app-only files, so they get small stand-ins here. Video tools are never offered
// in the share sheet, so the video stand-in is never reached.

/// Never reached here either: no videos.
enum HiddenPart { static let words = ""; static func mayStay(_ u: URL) -> Bool { false } }

enum VideoEngine {
    static func tempURL(_ ext: String) -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString).appendingPathExtension(ext)
    }
    static func transcodeH264(_ asset: AVAsset, maxDimension: CGFloat? = nil, videoBps: Int? = nil,
                              timeout: TimeInterval = 180, progress: ((Double) -> Void)? = nil) async -> URL? { nil }
    static func thumbnail(_ url: URL, at seconds: Double = 0.5, maxDim: CGFloat = 640) async -> UIImage? { nil }
    static func bestFrame(_ url: URL, maxDim: CGFloat = 1920) async -> UIImage? { nil }
    static func mute(_ src: URL) async -> URL? { nil }
    static func withoutHidden(_ src: URL, progress: ((Double) -> Void)? = nil) async -> URL? { src }
    static func extractAudio(_ src: URL) async -> URL? { nil }
    static func run(_ session: AVAssetExportSession, seconds: Double) async -> Bool { false }
}

extension UIImage {
    /// Redraws the image so its pixels are upright (same as the app's helper).
    func normalizedUp() -> UIImage {
        if imageOrientation == .up { return self }
        let fmt = UIGraphicsImageRendererFormat.default()
        fmt.scale = scale
        return UIGraphicsImageRenderer(size: size, format: fmt).image { _ in draw(in: CGRect(origin: .zero, size: size)) }
    }
}

// The scene describer can polish its sentence with the on-device model and can speak. Neither happens in the share
// sheet: it uses the plain sentence, so these two stand-ins only need to exist.
enum AIEngine {
    static var isAvailable: Bool { false }
    // Same parameters as the app's AIEngine.run, so shared engines that pass `cloud: false` compile here too.
    static func run(instructions: String, prompt: String, timeout: TimeInterval = 60, permissive: Bool = false, cloud: Bool = false) async throws -> String { "" }
}

enum Reader {
    static func bestVoice(forLanguage lang: String) -> AVSpeechSynthesisVoice? { AVSpeechSynthesisVoice(language: lang) }
    static func quickVoice(forLanguage lang: String) -> AVSpeechSynthesisVoice? { AVSpeechSynthesisVoice(language: lang) }
}

// The newer steps that need the speech engine, a voice, the translator, the writing model or the video encoder run in
// the app only. Here they report themselves as not available, so the share sheet never offers a tool that uses one.
enum ChainMedia {
    static func spokenTasks(_ t: String) async -> [String]? { nil }
    static func scamOpinion(_ text: String) async -> (verdict: ScamAnalyzer.Verdict, words: String)? { nil }
    static let appOnly: Set<Block> = [.speechText, .readAloud, .translate, .rewrite, .videoTrim, .videoGif, .videoRotate, .videoVertical, .videoCaptions, .videoSpeed, .videoLoop, .voiceChange, .videoCelebrate]
    static func unavailable(_ b: Block) -> String? { appOnly.contains(b) ? "Open Tenzy to run this tool." : nil }
    static func apply(_ step: ChainStep, to input: ChainPayload, dryRun: Bool) async -> ChainExtras.Outcome? { nil }
}


// "What is this?" names written things in the app (Engines/Paper.swift reads boards, menus, receipts with the app's
// readers). In the share sheet it answers as an object identifier, so this stand-in never names paper.
enum Paper {
    enum Kind: String { case schedule, calendar, receipt, menu, label, card, poster, bill, lists, page }
    struct Read: Equatable { var kind: Kind; var name: String; var gist: String; var text: String }
    static func classify(_ lines: [DocEngine.OCRLine], now: Date = Date()) -> Read? { nil }
    static func encode(_ r: Read) -> String { r.name }
}
/// The model's reading of paper lives in the app; the share sheet's stand-in Paper never names paper either.
enum PaperAI {
    static func classify(_ lines: [DocEngine.OCRLine], now: Date = Date(), timeout: TimeInterval = 15) async -> Paper.Read? { nil }
}

// Live progress for long engine work is shown on the app's run screen; in the share sheet it's a no-op.
@MainActor final class RunProgress {
    static let shared = RunProgress()
    func begin() {}
    func set(_ f: Double) {}
    func end() {}
}

import SwiftUI

/// The app's colour-from-hex (Theme.swift is app-only); the share sheet uses it for the same tool colours as the app.
extension Color {
    init(hex: UInt32) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255, opacity: 1)
    }
}

// The share sheet has no on-device model and no filler cleaner; Summarize there uses the built-in picker directly.
enum SummaryEngine {
    static func summarize(_ text: String, sentences count: Int) async -> [String] { TextTools.summarize(text, sentences: count) }
}

/// The share sheet reads receipts with the rules only (the on-device model's reading lives in the app).
enum ReceiptAI {
    static func read(_ text: String, timeout: TimeInterval = 20) async -> DataGrab.Receipt { DataGrab.receipt(text) }
}

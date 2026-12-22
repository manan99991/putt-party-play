import Foundation
@testable import HandyTools

/// Requests with a condition or "every page" in them, and exactly what should come out: each step, with its rule.
enum RuleRequests {
    static let all: [(ask: String, want: String)] = [
        ("shrink my photo if it's over 2 MB", "shrinkImage[overMB 2]"),
        ("Remove the location from my photo, and if it's bigger than 5 mb shrink it", "stripLocation shrinkImage[overMB 5]"),
        ("if the photo is over 1 MB, make it smaller", "shrinkImage[overMB 1]"),
        ("make my photo smaller unless it's under 500 kb", "shrinkImage[overMB 0.5]"),
        ("compress this pdf only if it is larger than 10 MB", "pdfShrink[overMB 10]"),
        ("shrink the video when it's more than 25 mb", "videoShrink[overMB 25]"),
        ("summarise this text if it's over 200 words", "summarize[overWords 200]"),
        ("tidy up my text and summarise it only if it's longer than 100 words", "cleanText summarize[overWords 100]"),
        ("trim the video if it's longer than 1 minute", "videoTrim[overSeconds 60]"),
        ("blur the faces on every page of this pdf", "hideSensitive*"),
        ("watermark each page of my pdf", "watermark*"),
        ("black out names and numbers on all the pages of a pdf", "hideSensitive*"),
        ("translate this text to spanish line by line", "translate*"),
        ("translate my text to french unless it says bonjour", "translate[not says bonjour]"),
        ("rewrite this message politely if it mentions the word invoice", "rewrite[says invoice]"),
        ("shrink my photo if it's over 2 MB and email it", "shrinkImage[overMB 2] mail"),
        ("translate this pdf to spanish if it has more than 3 pages", "pdfText translate"),   // the words can't be left out of the middle: see `cannotDo`
        ("make my photos smaller if they are bigger than 3 MB then remove the location", "stripLocation shrinkImage[overMB 3]"),
        ("add a watermark to my photo if it's tall", "watermark[tall]"),
        // These hold "if" or "when" and no condition: nothing may change.
        ("check if this message is a scam", "scamCheck"),
        ("tell me if this text is a scam", "scamCheck"),
        ("shrink my photo to under 2 MB", "shrinkImage"),
    ]
    static func told(_ c: Chain) -> String {
        var parts: [String] = c.steps.map(step)
        if c.finish?.kind == .mail { parts.append("mail") }
        if c.finish?.kind == .message { parts.append("message") }
        return parts.joined(separator: " ")
    }
    private static func step(_ s: ChainStep) -> String {
        var t = s.block.rawValue
        if s.each == true { t += "*" }
        guard let r = s.only else { return t }
        var said: [String] = r.not == true ? ["not"] : []
        said.append(r.test.rawValue)
        if !r.value.isEmpty { said.append(r.value) }
        return t + "[" + said.joined(separator: " ") + "]"
    }
}

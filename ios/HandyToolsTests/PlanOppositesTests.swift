import XCTest
@testable import HandyTools

/// "Describe it" with a job and its opposite, both ways round. 23 Dec: "take the password off a pdf and shrink it" built Shrink and LOCK.
final class PlanOppositesTests: XCTestCase {
    private struct Pair { let ask: String; var has: [Block] = []; var never: [Block] = []; var says: String? = nil; var opens: String? = nil }
    private let pairs: [Pair] = [
        Pair(ask: "take the password off a pdf and shrink it", has: [.pdfShrink], never: [.pdfLock]), Pair(ask: "put a password on a pdf and shrink it", has: [.pdfShrink, .pdfLock]),
        Pair(ask: "remove the password from this pdf", opens: "pdfprotect"), Pair(ask: "unlock my pdf", opens: "pdfprotect"), Pair(ask: "lock my pdf with a password", has: [.pdfLock]),
        Pair(ask: "lock my pdf so nobody can open it without a password", has: [.pdfLock]),
        Pair(ask: "mute my video", has: [.videoMute]), Pair(ask: "add sound to my video and shrink it under 10 mb", has: [.videoShrink], never: [.videoMute, .videoAudio], says: "sound"), Pair(ask: "unmute this video", never: [.videoMute, .videoAudio]),
        Pair(ask: "trim my video to 10 seconds but keep the sound", has: [.videoTrim], never: [.videoMute, .videoAudio]),
        Pair(ask: "remove the background", has: [.cutout]), Pair(ask: "put a beach background behind me and make it smaller", has: [.shrinkImage], never: [.cutout], says: "background"),
        Pair(ask: "blur the faces in my photo", has: [.hideSensitive]), Pair(ask: "unblur the faces in this photo", never: [.hideSensitive]), Pair(ask: "make my photo smaller but don't blur the faces", has: [.shrinkImage], never: [.hideSensitive]),
        Pair(ask: "remove the location from my photo", has: [.stripLocation]), Pair(ask: "make my photo smaller and keep the location", has: [.shrinkImage], never: [.stripLocation]),
        Pair(ask: "add a watermark to my photo", has: [.watermark]), Pair(ask: "remove the watermark from my photo and convert it to png", has: [.convertImage], never: [.watermark], says: "watermark"),
        Pair(ask: "add captions to my video", has: [.videoCaptions]), Pair(ask: "remove the subtitles from my video and make it vertical", has: [.videoVertical], never: [.videoCaptions], says: "captions"),
        Pair(ask: "shrink my photo", has: [.shrinkImage]), Pair(ask: "make my photo bigger", never: [.shrinkImage]), Pair(ask: "enlarge my photo and remove the background", has: [.cutout], never: [.shrinkImage], says: "bigger"),
        Pair(ask: "join two pdfs into one", has: [.pdfPages]), Pair(ask: "zip these photos", opens: "zipmaker"), Pair(ask: "unzip this file", opens: "fileviewer"),
        Pair(ask: "make my video vertical", has: [.videoVertical]), Pair(ask: "turn my vertical video into landscape and shrink it", has: [.videoShrink], never: [.videoVertical], says: "wide"),
        Pair(ask: "keep the first 5 seconds of my video", has: [.videoTrim]), Pair(ask: "cut the first 5 seconds off my video and add captions", has: [.videoCaptions], never: [.videoTrim], says: "taking the start"),
        Pair(ask: "keep only the first page of my pdf", has: [.pdfPages]), Pair(ask: "remove the first page of my pdf", opens: "pdfpages"),
        Pair(ask: "make my photo black and white", has: [.artFilter]), Pair(ask: "colorize a black and white photo and make it smaller", has: [.shrinkImage], never: [.artFilter], says: "colouring"),
        Pair(ask: "slow down my video", has: [.videoSpeed]), Pair(ask: "quita la contraseña de un pdf y hazlo más pequeño", has: [.pdfShrink], never: [.pdfLock]),
        // What no step makes is said in the person's own words.
        Pair(ask: "make a sticker of my dog on a beach", has: [.sticker], says: "on a beach"), Pair(ask: "remove the background and put me on the moon", has: [.cutout], says: "on the moon"), Pair(ask: "add a rainbow to my photo and make it smaller", has: [.shrinkImage], says: "a rainbow"),
        Pair(ask: "turn my photo into a cartoon in space", has: [.artFilter], says: "in space"),
    ]
    func testOppositesAreNeverMixedUp() async {
        var bad: [String] = []
        for p in pairs {
            let b = PlanCheck.builtIn(p.ask), plan = await ChainPlanner.plan(p.ask), got = plan?.chain.steps.map(\.block) ?? [], said = plan?.cannotDo.joined(separator: "; ") ?? ""
            print("AUDIT| opposite: \(p.ask) → \(b.map { "opens \($0.id)" } ?? got.map(\.rawValue).joined(separator: ", ")) | says \(said) | named \(plan?.chain.name ?? "-")")
            if let o = p.opens { if b?.id != o { bad.append("\(p.ask): opens \(b?.id ?? "nothing"), not \(o)") }; continue }
            if let b { bad.append("\(p.ask): opened \(b.id)"); continue }
            if !p.has.allSatisfy(got.contains) || !Set(got).isDisjoint(with: p.never) { bad.append("\(p.ask): \(got.map(\.rawValue))") }
            if let s = p.says, !said.contains(s) { bad.append("\(p.ask): never said “\(s)” (\(said))") }
            if p.says == nil, !p.has.isEmpty, !said.isEmpty { bad.append("\(p.ask): says it can't: \(said)") }
        }
        XCTAssertEqual(bad, [])
        let fast = await ChainPlanner.plan("speed up my slow motion video"); XCTAssertEqual(fast?.chain.steps.first { $0.block == .videoSpeed }?.settings["speed"], "fast")
        let slow = await ChainPlanner.plan("slow down my fast video"); XCTAssertEqual(slow?.chain.steps.first { $0.block == .videoSpeed }?.settings["speed"], "slow")
    }
    /// The everyday requests aren't touched by any of it, and nothing they ask for is called left over.
    func testEverydayRequestsHaveNoOpposites() {
        let all = (PlannerRequests.working + PlannerRequests.heldOut).map(\.ask)
        XCTAssertEqual(all.filter { !PlanOpposites.meant(PlanOpposites.words($0)).isEmpty }, [])
        XCTAssertEqual(all.filter { a in !(ChainPlanner.guess(a).map { PlanComplete.finish($0.chain, ask: a).cannot } ?? []).filter { $0.hasPrefix("“") }.isEmpty }, [])
    }
}

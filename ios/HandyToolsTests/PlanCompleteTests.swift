import XCTest
@testable import HandyTools

/// "Describe it" builds every job that was said, in a sensible order, with the words' own settings, and says what it can't.
/// These go through `plan`, the same door the box on Home uses.
final class PlanCompleteTests: XCTestCase {
    private func built(_ ask: String) -> PlanComplete.Done? { ChainPlanner.guess(ask).map { PlanComplete.finish($0.chain, ask: ask) } }
    private func blocks(_ ask: String) -> [Block] { built(ask)?.chain.steps.map(\.block) ?? [] }
    private func set(_ ask: String, _ b: Block, _ k: String) -> String? { built(ask)?.chain.steps.first { $0.block == b }?.settings[k] }

    func testNoJobIsDroppedFromASentenceWithSeveral() {
        let asks: [(String, [Block])] = [
            ("add captions to my video, cut it to 20 seconds and keep it under 16 mb", [.videoTrim, .videoCaptions, .videoShrink]),
            ("make a gif from the first 5 seconds of my video", [.videoTrim, .videoGif]),
            ("slow motion video with no sound", [.videoSpeed, .videoMute]),
            ("transcribe this voice memo and translate it into spanish", [.speechText, .translate]),
            ("save this web page as a pdf", [.pageText, .textPdf]),
            ("summarize this web page and translate it to french", [.pageText, .summarize, .translate]),
            ("remove the background of my photo, make it 1080 by 1080 and convert to png", [.cutout, .resizePhoto, .convertImage]),
            ("read the text in this photo, translate it into german and save as a pdf", [.readText, .translate, .textPdf]),
            ("keep the first page of this pdf and lock it with a password", [.pdfPages, .pdfLock]),
        ]
        for (ask, want) in asks {
            let got = blocks(ask)
            XCTAssertEqual(got.filter(want.contains), want, "\(ask) → \(got.map(\.rawValue))")
            if let c = built(ask)?.chain { XCTAssertNil(c.problem(starting: c.steps[0].block.takes), ask) }
        }
    }

    func testTheWordsOwnSettingsAreUsed() {
        XCTAssertEqual(set("put a watermark on my id saying for bank use only", .watermark, "text"), "For bank use only")
        XCTAssertEqual(set("take a photo of my id and add a watermark that says for rental only and make it under 1 mb", .watermark, "text"), "For rental only")
        XCTAssertEqual(set("resize this photo to 800 by 600 pixels", .resizePhoto, "size"), "800x600")
        XCTAssertEqual(set("keep the last 2 minutes of my video", .videoTrim, "secs"), "120"); XCTAssertEqual(set("keep the last 2 minutes of my video", .videoTrim, "side"), "last")
        XCTAssertEqual(set("make a uk passport photo", .passportPhoto, "country"), "uk")
        XCTAssertEqual(set("transcribe this voice memo and translate it into spanish", .translate, "to"), "es")
    }

    func testWhatCantBeDoneIsSaid() async throws {
        XCTAssertEqual(built("add captions to my video and add music")?.cannot, ["adding music"])
        let p = await ChainPlanner.plan("shrink my video under 10 mb and join my clips")
        XCTAssertTrue(try XCTUnwrap(p).cannotDo.contains { $0.contains("joining videos") })
        XCTAssertTrue(try XCTUnwrap(PlanCheck.cantBuild("face swap my photo with my brother")).contains("face"))
    }

    /// One job stays one job: nothing is added that wasn't asked for.
    func testNothingIsInvented() {
        for ask in ["add captions to my video", "turn this photo into a sticker", "transcribe this voice memo", "make a passport photo", "shrink this pdf under 5 mb",
                    "is this text message a scam", "turn a business card into a contact", "copy the text from this photo", "what plant is this"] {
            XCTAssertEqual(built(ask)?.added, [], "\(ask) → \(blocks(ask).map(\.rawValue))")
        }
    }
}

import XCTest
import AVFoundation
@testable import HandyTools

final class SocialPostTests: XCTestCase {
    private func p(_ id: String) -> SocialPost.Platform { SocialPost.platform(id)! }

    func testThePlanFitsThePlatform() {
        // A sideways 4-minute clip for TikTok: made tall, length fine.
        var pl = SocialPost.plan(p("tiktok"), seconds: 240, bytes: 80_000_000, size: CGSize(width: 1920, height: 1080))
        XCTAssertTrue(pl.makeTall); XCTAssertNil(pl.keepSeconds); XCTAssertNil(pl.underBytes)
        // The same clip for Reels (3 min max): also the liveliest 2:58.
        pl = SocialPost.plan(p("reels"), seconds: 240, bytes: 80_000_000, size: CGSize(width: 1920, height: 1080))
        XCTAssertEqual(pl.keepSeconds, 178)
        // WhatsApp Status: a minute at most, and small.
        pl = SocialPost.plan(p("whatsapp"), seconds: 30, bytes: 40_000_000, size: CGSize(width: 1080, height: 1920))
        XCTAssertFalse(pl.makeTall); XCTAssertNil(pl.keepSeconds); XCTAssertNil(pl.parts); XCTAssertNotNil(pl.underBytes)
        // A longer Status or Story becomes pieces in order (nothing lost), each small enough.
        pl = SocialPost.plan(p("whatsapp"), seconds: 120, bytes: 24_000_000, size: CGSize(width: 1080, height: 1920))
        XCTAssertEqual(pl.parts?.count, 3); XCTAssertNil(pl.keepSeconds); XCTAssertNil(pl.underBytes, "8 MB pieces already fit")
        XCTAssertEqual(pl.parts?.last?.upperBound ?? 0, 120, accuracy: 0.01)
        XCTAssertTrue(pl.parts?.allSatisfy { $0.upperBound - $0.lowerBound <= 59 } ?? false)
        XCTAssertEqual(SocialPost.plan(p("stories"), seconds: 100, bytes: 50_000_000, size: CGSize(width: 1080, height: 1920)).parts?.count, 2)
        // A tall short clip for Shorts: nothing to change, and it says so.
        pl = SocialPost.plan(p("shorts"), seconds: 20, bytes: 9_000_000, size: CGSize(width: 1080, height: 1920))
        XCTAssertTrue(pl.nothingToChange); XCTAssertEqual(pl.steps.count, 1)
        // YouTube takes sideways as it is.
        XCTAssertFalse(SocialPost.plan(p("youtube"), seconds: 900, bytes: 900_000_000, size: CGSize(width: 1920, height: 1080)).makeTall)
        // Every platform has a link and a store page; ids are unique.
        XCTAssertEqual(Set(SocialPost.platforms.map(\.id)).count, SocialPost.platforms.count)
        for x in SocialPost.platforms { XCTAssertNotNil(URL(string: x.app), x.id); XCTAssertNotNil(URL(string: x.store), x.id) }
    }

    /// 30 Nov (Manan: posting "is a very important tool"): every destination, checked the same way — its app link and
    /// store page are real, its limits are respected by what gets made, its shape is right, its caption never doubles tags.
    func testEveryDestinationIsSetUpRight() {
        let wanted: Set = ["tiktok", "reels", "stories", "igpost", "shorts", "youtube", "facebook", "fbpost", "snapchat", "x", "whatsapp", "threads", "linkedin", "pinterest"]
        XCTAssertEqual(Set(SocialPost.platforms.map(\.id)), wanted, "every promised destination is offered, none twice")
        let sideways = CGSize(width: 1920, height: 1080), tall = CGSize(width: 1080, height: 1920)
        for x in SocialPost.platforms {
            // The app link: a custom scheme with nothing after it (or Instagram's own library link), never a web page.
            let app = try! XCTUnwrap(URL(string: x.app), x.id)
            XCTAssertNotNil(app.scheme, x.id); XCTAssertFalse(["http", "https"].contains(app.scheme ?? ""), "\(x.id): the app link must open the app")
            // The store page: the App Store, with the app's number.
            let store = try! XCTUnwrap(URL(string: x.store), x.id)
            XCTAssertEqual(store.host, "apps.apple.com", x.id)
            XCTAssertTrue(store.lastPathComponent.hasPrefix("id"), x.id); XCTAssertNotNil(Int(store.lastPathComponent.dropFirst(2)), x.id)
            // Shape: tall ones come out 9:16, feed ones 4:5, wide 16:9.
            let r = x.ratio
            XCTAssertEqual(r, x.shape == .wide ? "16:9" : (x.canvas != nil ? "4:5" : "9:16"), x.id)
            // A long sideways clip: what's made never goes over the platform's length or size.
            let long = SocialPost.plan(x, seconds: 1200, bytes: 900_000_000, size: sideways)
            if let m = x.maxSeconds {
                let longest = long.parts.map { $0.map { $0.upperBound - $0.lowerBound }.max() ?? 0 } ?? long.keepSeconds ?? 1200
                XCTAssertLessThanOrEqual(longest, m + 0.5, "\(x.id): too long for the platform")
                XCTAssertEqual(long.parts != nil, x.splits, "\(x.id): pieces only where the platform is made of them")
            }
            if let b = x.maxBytes {
                // Shrunk only when what is kept would still be over; when it is, it lands under the limit.
                let kept = long.parts.map { $0.map { $0.upperBound - $0.lowerBound }.max() ?? 0 } ?? long.keepSeconds ?? 1200
                if 900_000_000 * kept / 1200 > Double(b) * 0.97 { XCTAssertNotNil(long.underBytes, "\(x.id): over the size limit and not shrunk") }
                XCTAssertLessThan(long.underBytes ?? 0, b, x.id)
            }
            XCTAssertEqual(long.makeTall, x.shape == .tall, "\(x.id): sideways clip made tall only for tall places")
            // A clip that already fits changes nothing, and says so.
            if x.maxBytes == nil {
                let fit = SocialPost.plan(x, seconds: min(20, x.maxSeconds ?? 20), bytes: 5_000_000, size: tall)
                XCTAssertFalse(fit.makeTall, x.id); XCTAssertNil(fit.parts, x.id); XCTAssertNil(fit.keepSeconds, x.id)
            }
            // Caption: its tags start with #, and putting them through twice adds nothing.
            XCTAssertTrue(x.tags.allSatisfy { $0.hasPrefix("#") }, x.id)
            let once = SocialPost.caption("Hello", for: x)
            XCTAssertEqual(SocialPost.caption(once, for: x), once, "\(x.id): tags doubled")
            // Where it opens: Instagram on the saved video, the rest on the app.
            let go = SocialPost.openURL(x, assetID: "AB/L0/001")
            XCTAssertNotNil(go, x.id)
            XCTAssertEqual(go?.absoluteString.hasPrefix("instagram://library") ?? false, x.id == "reels" || x.id == "igpost", x.id)
        }
    }

    func testCaptionAndLinks() {
        XCTAssertEqual(SocialPost.caption("Beach day", for: p("tiktok")), "Beach day\n\n#fyp #foryou")
        XCTAssertEqual(SocialPost.caption("Beach day #FYP", for: p("tiktok")), "Beach day #FYP\n\n#foryou", "a tag already there isn't added twice")
        XCTAssertEqual(SocialPost.caption("", for: p("shorts")), "#shorts")
        XCTAssertEqual(SocialPost.caption("Hi", for: p("youtube")), "Hi")
        XCTAssertEqual(SocialPost.openURL(p("reels"), assetID: "ABC/L0/001")?.absoluteString, "instagram://library?LocalIdentifier=ABC/L0/001")
        XCTAssertEqual(SocialPost.openURL(p("tiktok"), assetID: "x")?.absoluteString, "tiktok://")
        // Only Instagram has a link that lands on a new post with the video picked; every other platform takes the video
        // through the Share sheet (1 Dec: "Open TikTok" only showed the feed).
        XCTAssertEqual(SocialPost.platforms.filter(SocialPost.landsOnComposer).map(\.id), ["reels", "igpost"])
        XCTAssertFalse(SocialPost.landsOnComposer(p("tiktok")))
    }

    func testTallLayoutKeepsTheWholePicture() {
        let l = SocialPost.tallLayout(CGSize(width: 1920, height: 1080))
        XCTAssertEqual(l.out, CGSize(width: 1080, height: 1920))
        XCTAssertEqual(l.fit.width, 1080, accuracy: 0.5); XCTAssertEqual(l.fit.midY, 960, accuracy: 0.5)
        XCTAssertGreaterThanOrEqual(l.fill.width, 1080); XCTAssertGreaterThanOrEqual(l.fill.height, 1920)
        let small = SocialPost.tallLayout(CGSize(width: 640, height: 360))
        XCTAssertEqual(small.out.width / small.out.height, 9.0 / 16.0, accuracy: 0.01)
    }

    /// A real sideways clip made ready for Reels: tall, same length.
    func testARealClipBecomesTall() async throws {
        let made = await SampleAssets.movie(seconds: 2, size: CGSize(width: 640, height: 360))
        let src = try XCTUnwrap(made)
        let out = await SocialPost.prepare(src, for: p("reels"))
        XCTAssertEqual(out.count, 1)
        let u = try XCTUnwrap(out.first)
        let f = await VideoFacts.read(u)
        let facts = try XCTUnwrap(f)
        XCTAssertTrue(facts.isTall, "\(facts.size)")
        XCTAssertEqual(facts.seconds, 2, accuracy: 0.3)
    }

    /// 6 Dec (Social Video, several apps at once): apps that need the same work share one file, in the order picked.
    func testAppsWithTheSameNeedsShareOneVersion() {
        // A 20 s sideways clip: TikTok, Reels and Shorts all need it tall and nothing cut — one version.
        let g = SocialPost.groups([p("tiktok"), p("reels"), p("shorts")], seconds: 20, bytes: 5_000_000, size: CGSize(width: 1920, height: 1080))
        XCTAssertEqual(g.map { $0.map(\.id) }, [["tiktok", "reels", "shorts"]])
        // A 5-minute tall clip: TikTok and YouTube take it as it is (one shared file), Reels keeps its liveliest part,
        // Stories splits it into pieces.
        let long = SocialPost.groups([p("tiktok"), p("reels"), p("stories"), p("youtube")], seconds: 300, bytes: 50_000_000, size: CGSize(width: 1080, height: 1920))
        XCTAssertEqual(long.map { $0.map(\.id) }, [["tiktok", "youtube"], ["reels"], ["stories"]])
    }

    /// The remembered choice: known apps only, no repeats, never none.
    func testTheChosenAppsAreCleanAndNeverEmpty() {
        XCTAssertEqual(SocialPost.chosen("tiktok,reels,tiktok,nope").map(\.id), ["tiktok", "reels"])
        XCTAssertEqual(SocialPost.chosen("").map(\.id), ["tiktok"])
        XCTAssertEqual(SocialPost.chosen("nope").map(\.id), ["tiktok"])
    }

    /// A real clip with a cover: half a second longer, starts on the still, same shape.
    func testACoverIsShownFirst() async throws {
        let made = await SampleAssets.movie(seconds: 2, size: CGSize(width: 640, height: 360))
        let src = try XCTUnwrap(made)
        let img = await VideoEngine.thumbnail(src, at: 1, maxDim: 360)
        let cover = try XCTUnwrap(img)
        let out = await SocialPost.withCover(src, cover: cover)
        let u = try XCTUnwrap(out, "no video came out with a cover")
        let read = await VideoFacts.read(u)
        let f = try XCTUnwrap(read)
        XCTAssertEqual(f.seconds, 2.5, accuracy: 0.2)
        XCTAssertEqual(f.size.width / f.size.height, 640.0 / 360.0, accuracy: 0.02)
    }
}

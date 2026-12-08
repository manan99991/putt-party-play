import XCTest
import AVFoundation
import CoreImage
import UIKit
@testable import HandyTools

/// Time Machine (Video Studio): each era's colour, and what really comes out — frames drawn through the whole Video
/// Studio pipeline and a saved video, checked pixel by pixel.
final class TimeMachineTests: XCTestCase {
    // MARK: the pure pieces

    func testEachEraHasItsColour() {
        let red: VideoFX.RGB = (0.9, 0.2, 0.15), muted: VideoFX.RGB = (0.55, 0.42, 0.38)
        let silent = TimeMachine.grade("silent", red)
        XCTAssertEqual(silent.r, silent.g, accuracy: 0.03, "silent film is black and white")
        XCTAssertEqual(silent.g, silent.b, accuracy: 0.06)
        let west = TimeMachine.grade("western", (0.5, 0.5, 0.5))
        XCTAssertGreaterThan(west.r, west.g + 0.04); XCTAssertGreaterThan(west.g, west.b + 0.1, "the Wild West is sepia")
        func chroma(_ c: VideoFX.RGB) -> Double { max(c.r, c.g, c.b) - min(c.r, c.g, c.b) }
        XCTAssertGreaterThan(chroma(TimeMachine.grade("technicolor", muted)), chroma(muted) * 1.5, "Technicolor is rich colour")
        XCTAssertGreaterThan(TimeMachine.grade("homemovie", (0, 0, 0)).r, 0.08, "a faded home movie has no true black")
        XCTAssertLessThan(chroma(TimeMachine.grade("homemovie", muted)), chroma(muted) + 0.08)
        let shadow = TimeMachine.grade("doc", (0.2, 0.2, 0.2)), light = TimeMachine.grade("doc", (0.8, 0.8, 0.8))
        XCTAssertGreaterThan(shadow.b, shadow.r, "documentary shadows lean teal"); XCTAssertGreaterThan(light.r, light.b, "and highlights warm")
        XCTAssertGreaterThan(TimeMachine.grade("vhs", (0.1, 0.1, 0.1)).b, 0.12, "tape shadows go blue")
        for e in TimeMachine.eras {
            for c in [red, muted, (0, 0, 0), (1, 1, 1)] as [VideoFX.RGB] {
                let o = TimeMachine.grade(e.id, c)
                XCTAssertTrue([o.r, o.g, o.b].allSatisfy { $0 >= 0 && $0 <= 1 }, "\(e.id) left the colour range")
            }
        }
        XCTAssertEqual(TimeMachine.cube("silent", amount: 1, size: 8).count, 8 * 8 * 8 * 4 * 4)
    }

    func testSpeedWordsAndTiming() {
        XCTAssertEqual(TimeMachine.speed("silent"), 1.35)
        for e in TimeMachine.eras where e.id != "silent" { XCTAssertEqual(TimeMachine.speed(e.id), 1, e.id) }
        XCTAssertEqual(TimeMachine.speed(nil), 1)
        XCTAssertEqual(TimeMachine.text("news", "  Dad wins the bake-off "), "Dad wins the bake-off")
        XCTAssertFalse(TimeMachine.text("news", "").isEmpty, "with no words the ticker still says something")
        XCTAssertEqual(TimeMachine.text("vhs", "anything"), "", "a tape takes no words")
        XCTAssertNil(TimeMachine.era("none")); XCTAssertNil(TimeMachine.era(nil)); XCTAssertNotNil(TimeMachine.era("doc"))
        // The title card holds, then fades; short clips get none.
        XCTAssertEqual(TimeMachine.titleCard(0.5, duration: 6), 1); XCTAssertEqual(TimeMachine.titleCard(1.4, duration: 6), 0.5, accuracy: 0.01)
        XCTAssertEqual(TimeMachine.titleCard(2, duration: 6), 0); XCTAssertEqual(TimeMachine.titleCard(0.5, duration: 2), 0)
        XCTAssertEqual(TimeMachine.freezeAt(8) ?? 0, 5.8, accuracy: 0.001); XCTAssertNil(TimeMachine.freezeAt(3))
        // The ticker wraps round one copy of its words.
        XCTAssertEqual(TimeMachine.tickerShift(0, width: 300, speed: 100), 0)
        XCTAssertEqual(TimeMachine.tickerShift(2, width: 300, speed: 100), 200, accuracy: 0.001)
        XCTAssertEqual(TimeMachine.tickerShift(4, width: 300, speed: 100), 100, accuracy: 0.001)
        // The name shows inside the video, however short.
        for d in [2.0, 4.0, 30.0] {
            let w = TimeMachine.lowerThird(d)
            XCTAssertGreaterThanOrEqual(w.start, 0); XCTAssertGreaterThan(w.end, w.start); XCTAssertLessThanOrEqual(w.start, d)
        }
        var cal = Calendar(identifier: .gregorian); cal.timeZone = TimeZone(identifier: "America/Chicago")!
        let dec8 = cal.date(from: DateComponents(year: 2026, month: 12, day: 8, hour: 9))!
        XCTAssertEqual(TimeMachine.vhsStamp(dec8, calendar: cal), "DEC 8 1987")
        XCTAssertEqual(TimeMachine.noise(42), TimeMachine.noise(42))
        XCTAssertTrue((0..<500).map(TimeMachine.noise).allSatisfy { $0 >= -1 && $0 <= 1 })
    }

    func testOldDraftsWithoutAnEraStillOpen() throws {
        let old = #"{"look":"cinema","light":"none","motion":"zoom","texture":"bars","sparkle":"none","words":"pop","amount":0.6,"background":"none","funny":"none","music":"original","keep":0.25}"#
        let r = try JSONDecoder().decode(VideoFX.Recipe.self, from: Data(old.utf8))
        XCTAssertNil(r.era); XCTAssertEqual(r.look, "cinema")
        var e = VideoFX.Recipe(); e.era = "vhs"
        XCTAssertFalse(e.isPlain, "an era alone is a change")
        XCTAssertEqual(try JSONDecoder().decode(VideoFX.Recipe.self, from: JSONEncoder().encode(e)).era, "vhs")
    }

    // MARK: frames through the whole pipeline

    /// A tall test picture: blue sky on top, a muted red block left, a green block right, grass at the bottom.
    private func poster() -> CGImage {
        let size = CGSize(width: 360, height: 640)
        let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
        return UIGraphicsImageRenderer(size: size, format: fmt).image { c in
            UIColor(red: 0.35, green: 0.6, blue: 0.9, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 360, height: 640))
            UIColor(red: 0.7, green: 0.3, blue: 0.25, alpha: 1).setFill(); c.fill(CGRect(x: 20, y: 220, width: 150, height: 200))
            UIColor(red: 0.3, green: 0.65, blue: 0.3, alpha: 1).setFill(); c.fill(CGRect(x: 190, y: 220, width: 150, height: 200))
            UIColor(red: 0.25, green: 0.5, blue: 0.2, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 440, width: 360, height: 200))
        }.cgImage!
    }

    /// RGBA bytes of a picture, top row first.
    private struct Pixels {
        let w: Int, h: Int, data: [UInt8]
        init(_ img: UIImage) {
            let cg = img.cgImage!
            w = cg.width; h = cg.height
            var d = [UInt8](repeating: 0, count: w * h * 4)
            let ctx = CGContext(data: &d, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(),
                                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
            data = d
        }
        /// The average colour (0…1) of a box given as shares of the width and height, from the top left.
        func mean(_ x0: Double, _ y0: Double, _ x1: Double, _ y1: Double) -> (r: Double, g: Double, b: Double) {
            var r = 0.0, g = 0.0, b = 0.0, n = 0.0
            for y in Int(y0 * Double(h))..<max(Int(y0 * Double(h)) + 1, Int(y1 * Double(h))) {
                for x in Int(x0 * Double(w))..<max(Int(x0 * Double(w)) + 1, Int(x1 * Double(w))) {
                    let i = (y * w + x) * 4
                    r += Double(data[i]); g += Double(data[i + 1]); b += Double(data[i + 2]); n += 1
                }
            }
            return (r / n / 255, g / n / 255, b / n / 255)
        }
        /// How many pixels in a box are near white.
        func white(_ x0: Double, _ y0: Double, _ x1: Double, _ y1: Double) -> Int {
            var n = 0
            for y in Int(y0 * Double(h))..<Int(y1 * Double(h)) {
                for x in Int(x0 * Double(w))..<Int(x1 * Double(w)) {
                    let i = (y * w + x) * 4
                    if data[i] > 215, data[i + 1] > 215, data[i + 2] > 215 { n += 1 }
                }
            }
            return n
        }
        /// How many pixels in a box are dark ink (red under 90 of 255).
        func dark(_ x0: Double, _ y0: Double, _ x1: Double, _ y1: Double) -> Int {
            var n = 0
            for y in Int(y0 * Double(h))..<Int(y1 * Double(h)) {
                for x in Int(x0 * Double(w))..<Int(x1 * Double(w)) where data[(y * w + x) * 4] < 90 { n += 1 }
            }
            return n
        }
        /// How different two pictures are inside a box (0…1).
        func diff(_ o: Pixels, _ x0: Double, _ y0: Double, _ x1: Double, _ y1: Double) -> Double {
            var d = 0.0, n = 0.0
            for y in Int(y0 * Double(h))..<Int(y1 * Double(h)) {
                for x in Int(x0 * Double(w))..<Int(x1 * Double(w)) {
                    let i = (y * w + x) * 4
                    for k in 0..<3 { d += abs(Double(data[i + k]) - Double(o.data[i + k])) }; n += 3
                }
            }
            return d / n / 255
        }
        func diff(_ o: Pixels) -> Double {
            zip(data, o.data).reduce(0) { $0 + abs(Double($1.0) - Double($1.1)) } / Double(data.count) / 255
        }
    }

    private func frame(_ era: String, t: Double, duration: Double = 8, text: String? = nil, amount: Double = 0.6) throws -> Pixels {
        var r = VideoFX.Recipe(); r.era = era; r.eraText = text; r.amount = amount
        let img = try XCTUnwrap(VideoFX.still(poster(), recipe: r, t: t, duration: duration), "\(era) drew nothing at \(t)s")
        XCTAssertEqual(img.size, CGSize(width: 360, height: 640), "\(era) changed the frame's size")
        return Pixels(img)
    }

    func testEveryEraChangesThePictureAndIsTheSameEachTime() throws {
        let plain = Pixels(try XCTUnwrap(VideoFX.still(poster(), recipe: VideoFX.Recipe(), t: 2.4, duration: 8)))
        for e in TimeMachine.eras where e.id != "none" {
            let a = try frame(e.id, t: 2.4), b = try frame(e.id, t: 2.4)
            XCTAssertGreaterThan(a.diff(plain), 0.03, "\(e.id) barely changes the picture")
            XCTAssertEqual(a.diff(b), 0, accuracy: 0.002, "\(e.id) isn't the same frame twice at the same moment (preview and saved video would differ)")
        }
    }

    func testSilentFilm() throws {
        let f = try frame("silent", t: 2.4)
        let red = f.mean(0.1, 0.4, 0.4, 0.6), green = f.mean(0.6, 0.4, 0.9, 0.6)
        XCTAssertEqual(red.r, red.b, accuracy: 0.09, "the red block isn't black and white: \(red)")
        XCTAssertEqual(green.r, green.g, accuracy: 0.06, "the green block isn't black and white: \(green)")
        // The title card: dark all round, white words in the middle.
        let card = try frame("silent", t: 0.5, text: "The Great Escape")
        let corner = card.mean(0, 0, 0.05, 0.05)
        XCTAssertLessThan(corner.r + corner.g + corner.b, 0.4, "no black title card at the start: \(corner)")
        XCTAssertGreaterThan(card.white(0.1, 0.35, 0.9, 0.65), 200, "no words on the title card")
        // Different film frames flicker differently.
        let f2 = try frame("silent", t: 2.47)
        XCTAssertGreaterThan(f.diff(f2), 0.003, "the film never flickers or jumps")
    }

    func testWildWestFreezesIntoAWantedPoster() throws {
        let f = try frame("western", t: 2)
        let mid = f.mean(0.3, 0.1, 0.7, 0.3)
        XCTAssertGreaterThan(mid.r, mid.b + 0.12, "the sky isn't sepia: \(mid)")
        let edge = f.mean(0, 0, 0.02, 1), centre = f.mean(0.4, 0.4, 0.6, 0.6)
        XCTAssertLessThan(edge.r + edge.g + edge.b, centre.r + centre.g + centre.b, "the edges aren't worn darker")
        // In the last 2.2 s: the paper poster, WANTED across the top in dark ink.
        let p = try frame("western", t: 7.6, text: "Manan")
        let paper = p.mean(0.02, 0.02, 0.15, 0.06)
        XCTAssertGreaterThan(paper.r, 0.35, "no paper at the top: \(paper)"); XCTAssertGreaterThan(paper.r, paper.b + 0.15, "the paper isn't aged: \(paper)")
        XCTAssertGreaterThan(p.dark(0.1, 0.08, 0.9, 0.2), 400, "no WANTED in dark ink across the top")
    }

    func testTechnicolorHomeMovieAndTape() throws {
        func chroma(_ c: (r: Double, g: Double, b: Double)) -> Double { max(c.r, c.g, c.b) - min(c.r, c.g, c.b) }
        let plain = Pixels(try XCTUnwrap(VideoFX.still(poster(), recipe: VideoFX.Recipe(), t: 2.4, duration: 8)))
        let tech = try frame("technicolor", t: 2.4)
        XCTAssertGreaterThan(chroma(tech.mean(0.1, 0.4, 0.4, 0.6)), chroma(plain.mean(0.1, 0.4, 0.4, 0.6)) * 1.25, "Technicolor isn't richer")
        let home = try frame("homemovie", t: 2.4)
        let corner = home.mean(0, 0, 0.02, 0.012)
        XCTAssertLessThan(corner.r + corner.g + corner.b, 0.15, "no rounded gate in the corner: \(corner)")
        let middle = home.mean(0.4, 0.45, 0.6, 0.55)
        XCTAssertGreaterThan(middle.r + middle.g + middle.b, 0.5, "the home movie's middle went dark")
        // The tape: PLAY ▶ at the start, the date stamp always.
        let start = try frame("vhs", t: 1)
        XCTAssertGreaterThan(start.white(0.04, 0.05, 0.6, 0.15), 40, "no PLAY ▶ at the start")
        let later = try frame("vhs", t: 6)
        XCTAssertLessThan(later.white(0.04, 0.05, 0.6, 0.15), 15, "PLAY ▶ never went away")
        XCTAssertGreaterThan(later.white(0.3, 0.88, 0.97, 0.97), 40, "no date stamp bottom right")
    }

    func testBreakingNewsAndDocumentary() throws {
        let news = try frame("news", t: 2, text: "Dad wins the bake-off")
        let strip = TimeMachine.tickerRect(CGSize(width: 360, height: 640))
        // The red banner sits just above the ticker (UIKit rows run down).
        let bannerY = (640 - strip.maxY - 18) / 640
        let banner = news.mean(0.75, bannerY - 0.005, 0.9, bannerY + 0.005)
        XCTAssertGreaterThan(banner.r, 0.6, "no red banner: \(banner)"); XCTAssertLessThan(banner.g, 0.25, "no red banner: \(banner)")
        let live = news.mean(0.055, 0.04, 0.065, 0.05)
        XCTAssertGreaterThan(live.r, 0.6, "no LIVE sign: \(live)")
        let tickerY = (640 - strip.midY) / 640
        XCTAssertGreaterThan(news.white(0, tickerY - 0.015, 1, tickerY + 0.015), 30, "no words on the ticker")
        // The ticker moves.
        let later = try frame("news", t: 3, text: "Dad wins the bake-off")
        XCTAssertGreaterThan(news.diff(later, 0, tickerY - 0.015, 1, tickerY + 0.015), 0.02, "the ticker doesn't move")
        // Before the banner slides in, the picture is still the picture there.
        let first = try frame("news", t: 0.1)
        XCTAssertLessThan(first.mean(0.75, bannerY - 0.005, 0.9, bannerY + 0.005).r, 0.5, "the banner was there before it slid in")

        let doc = try frame("doc", t: 3, text: "Manan, age 7")
        let top = doc.mean(0, 0, 1, 0.05), bottom = doc.mean(0, 0.95, 1, 1)
        XCTAssertLessThan(top.r + top.g + top.b, 0.05, "no wide-screen bar on top"); XCTAssertLessThan(bottom.r + bottom.g + bottom.b, 0.05, "no bar below")
        XCTAssertGreaterThan(doc.white(0.08, 0.55, 0.95, 0.88), 60, "no name on screen")
        let after = try frame("doc", t: 7.9, text: "Manan, age 7")
        XCTAssertLessThan(after.white(0.08, 0.55, 0.95, 0.88), doc.white(0.08, 0.55, 0.95, 0.88) / 3, "the name never leaves")
    }

    // MARK: a saved video

    /// A plain clip of `seconds` with something moving.
    private func clip(_ seconds: Double) async throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("tm-\(UUID().uuidString).mp4")
        let w = 360, h = 640, frames = Int(seconds * 30)
        let writer = try AVAssetWriter(outputURL: url, fileType: .mp4)
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: [AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: w, AVVideoHeightKey: h])
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey as String: w, kCVPixelBufferHeightKey as String: h])
        writer.add(input)
        XCTAssertTrue(writer.startWriting()); writer.startSession(atSourceTime: .zero)
        for i in 0..<frames {
            while !input.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 2_000_000) }
            var pb: CVPixelBuffer?
            CVPixelBufferPoolCreatePixelBuffer(nil, adaptor.pixelBufferPool!, &pb)
            let buf = try XCTUnwrap(pb)
            CVPixelBufferLockBaseAddress(buf, [])
            let ctx = CGContext(data: CVPixelBufferGetBaseAddress(buf), width: w, height: h, bitsPerComponent: 8, bytesPerRow: CVPixelBufferGetBytesPerRow(buf),
                                space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)!
            ctx.setFillColor(UIColor(red: 0.35, green: 0.6, blue: 0.9, alpha: 1).cgColor); ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
            ctx.setFillColor(UIColor(red: 0.7, green: 0.3, blue: 0.25, alpha: 1).cgColor); ctx.fill(CGRect(x: 40 + i, y: 220, width: 120, height: 200))
            CVPixelBufferUnlockBaseAddress(buf, [])
            adaptor.append(buf, withPresentationTime: CMTime(value: CMTimeValue(i), timescale: 30))
        }
        input.markAsFinished()
        await writer.finishWriting()
        return url
    }

    func testASavedSilentFilmIsFasterAndASavedWesternEndsOnThePoster() async throws {
        let src = try await clip(5)
        var silent = VideoFX.Recipe(); silent.era = "silent"
        let madeFast = await VideoFX.export(src, recipe: silent, caption: nil)
        let fast = try XCTUnwrap(madeFast, "the silent film wasn't saved")
        let fastLength = try await AVURLAsset(url: fast).load(.duration).seconds
        XCTAssertEqual(fastLength, 5 / 1.35, accuracy: 0.25, "the silent film didn't play faster")

        var west = VideoFX.Recipe(); west.era = "western"; west.eraText = "Billy"
        let madeWest = await VideoFX.export(src, recipe: west, caption: nil)
        let saved = try XCTUnwrap(madeWest, "the western wasn't saved")
        let asset = AVURLAsset(url: saved)
        let length = try await asset.load(.duration).seconds
        XCTAssertEqual(length, 5, accuracy: 0.25)
        let gen = AVAssetImageGenerator(asset: asset)
        gen.appliesPreferredTrackTransform = true
        gen.requestedTimeToleranceBefore = .zero; gen.requestedTimeToleranceAfter = .zero
        let end = try await gen.image(at: CMTime(seconds: length - 0.3, preferredTimescale: 600)).image
        let px = Pixels(UIImage(cgImage: end))
        let paper = px.mean(0.02, 0.02, 0.15, 0.06)
        XCTAssertGreaterThan(paper.r, 0.35, "the saved western doesn't end on the poster: \(paper)")
        XCTAssertGreaterThan(paper.r, paper.b + 0.15, "the saved western doesn't end on the poster: \(paper)")
        for u in [src, fast, saved] { try? FileManager.default.removeItem(at: u) }
    }

}

import XCTest
import AVFoundation
import CoreLocation
@testable import HandyTools

/// Wow pass, group A, batch 3: Flashlight+, Sleep Sounds, GPS Dashboard, File Opener, Color Vision, Face Emoji.
final class WowDailyTests: XCTestCase {
    private func image(_ w: CGFloat, _ h: CGFloat, _ f: (CGContext) -> Void) -> UIImage { let r = UIGraphicsImageRendererFormat(); r.scale = 1; r.opaque = true; return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: r).image { f($0.cgContext) } }
    private func folder() -> URL { let u = FileManager.default.temporaryDirectory.appendingPathComponent("wowd-\(UUID().uuidString)", isDirectory: true); try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true); return u }

    // MARK: Flashlight+

    func testTheHelpMessageHasNumbersAndALink() {
        let m = TorchExtras.helpMessage(CLLocationCoordinate2D(latitude: 47.26543, longitude: 11.39321)); XCTAssertTrue(m.contains("47.26543, 11.39321")); XCTAssertTrue(m.contains("https://maps.apple.com/?ll=47.26543,11.39321")); XCTAssertEqual(m.components(separatedBy: "\n").count, 3)
    }

    // MARK: Sleep Sounds

    func testASoundIsNamedOnlyWhenItStandsOut() {
        XCTAssertEqual(NightSounds.pick(["snoring": 0.6, "engine_idling": 0.7]), .snoring); XCTAssertEqual(NightSounds.pick(["dog_bark": 0.9, "speech": 0.4]), .dog)
        XCTAssertEqual(NightSounds.pick(["car_passing_by": 0.5]), .traffic); XCTAssertNil(NightSounds.pick(["speech": 0.2])); XCTAssertNil(NightSounds.pick([:])); XCTAssertNil(NightSounds.pick(["cartoon_boing": 0.9]), "a word inside another word")
    }
    /// Every word this looks for is one the phone's reader really uses.
    func testTheReadersOwnLabelsAreKnown() throws {
        let known = try SNLabels.all(); try XCTSkipIf(known.isEmpty, "the sound reader isn't here")
        for k in NightSounds.Kind.allCases { XCTAssertTrue(known.contains { NightSounds.pick([$0: 0.9]) == k }, "\(k): no label means this") }
    }
    func testASpokenClipIsCalledTalking() async throws {
        let u = folder().appendingPathComponent("said.caf"), s = AVSpeechSynthesizer(), say = AVSpeechUtterance(string: "I told you the blue one is in the kitchen, next to the window, and we will leave at seven tomorrow morning.")
        nonisolated(unsafe) var out: AVAudioFile?; let done = expectation(description: "spoken")
        s.write(say) { b in guard let p = b as? AVAudioPCMBuffer, p.frameLength > 0 else { if out != nil { done.fulfill() }; return }; if out == nil { out = try? AVAudioFile(forWriting: u, settings: p.format.settings, commonFormat: p.format.commonFormat, interleaved: p.format.isInterleaved) }; try? out?.write(from: p) }
        done.assertForOverFulfill = false; if await XCTWaiter().fulfillment(of: [done], timeout: 60) != .completed { throw XCTSkip("this Mac didn't speak") }
        out = nil; let heard = NightSounds.listen(u); print("DIAG|night \(heard.sorted { $0.value > $1.value }.prefix(5))"); try XCTSkipIf(heard.isEmpty, "the sound reader isn't here"); XCTAssertEqual(NightSounds.pick(heard), .talking)
    }
    func testNightsStandBesideEachOther() {
        var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!
        func d(_ day: Int, _ h: Int) -> Date { c.date(from: DateComponents(year: 2026, month: 12, day: day, hour: h))! }
        let r = NightRow.rows([(d(20, 23), 60, true), (d(21, 3), 30, false), (d(21, 22), 10, false), (d(22, 13), 5, true)], cal: c)
        XCTAssertEqual(r.map(\.count), [2, 2]); XCTAssertEqual(r.map(\.seconds), [90, 15]); XCTAssertEqual(r.map(\.snoring), [60, 5]); XCTAssertEqual(r.map(\.night), [d(20, 0), d(21, 0)])
    }
    @MainActor func testOwnMixesAreKeptOnceAndOldClipsStillOpen() throws {
        let d = try XCTUnwrap(UserDefaults(suiteName: "mix-\(UUID().uuidString)")), code = "4:0.80,11:0.55", m = try XCTUnwrap(OwnMix.adding(code, to: [])); OwnMix.save(m, d); XCTAssertEqual(OwnMix.load(d), m)
        XCTAssertNil(OwnMix.adding(code, to: m)); XCTAssertNil(OwnMix.adding("", to: [])); XCTAssertEqual(NoisePlayer.decode(m[0].code).count, 2)
        let old = #"{"id":"6F9619FF-8B86-D011-B42D-00CF4FC964FF","date":1000,"seconds":4,"peakDB":60,"file":"a.m4a"}"#
        let e = try JSONDecoder().decode(NightRecorder.Event.self, from: Data(old.utf8)); XCTAssertNil(e.what); XCTAssertNil(e.kind)
    }

    // MARK: GPS Dashboard

    /// Ten minutes north at 20 m/s over a 60 m hill.
    private func drive() -> TripTracker {
        var t = TripTracker(); let start = Date(timeIntervalSince1970: 1_700_000_000)
        for s in 0...600 { t.add(coordinate: CLLocationCoordinate2D(latitude: 48 + Double(s) * 20 / 111_195, longitude: 11), speed: 20, horizontalAccuracy: 5, timestamp: start.addingTimeInterval(Double(s)), altitude: 500 + 60 * sin(Double(s) / 600 * .pi) + (s % 2 == 0 ? 1.5 : -1.5)) }
        return t
    }
    func testAFinishedTripIsKeptWithItsRoad() throws {
        let d = try XCTUnwrap(drive().saved()); XCTAssertEqual(d.metres, 12_000, accuracy: 60); XCTAssertEqual(d.moving, 600, accuracy: 2); XCTAssertEqual(d.climb, 60, accuracy: 8, "the GPS's wobble was counted as climbing"); XCTAssertEqual(d.average, 20, accuracy: 0.3); XCTAssertGreaterThan(d.road.count, 500)
        let was = TripLog.folder; TripLog.folder = folder(); defer { TripLog.folder = was }
        XCTAssertTrue(TripLog.save(d)); try Data("broken".utf8).write(to: TripLog.folder.appendingPathComponent("x.json")); XCTAssertEqual(TripLog.all(), [d], "one unreadable trip hides the rest")
        var short = TripTracker(); short.add(coordinate: .init(latitude: 1, longitude: 1), speed: 1, horizontalAccuracy: 5, timestamp: Date()); XCTAssertNil(short.saved())
    }
    func testTheGPXIsReadByAnXMLReader() throws {
        final class R: NSObject, XMLParserDelegate { var pts = 0, first: [String: String]?, times = 0; func parser(_ p: XMLParser, didStartElement n: String, namespaceURI: String?, qualifiedName: String?, attributes a: [String: String]) { if n == "trkpt" { pts += 1; if first == nil { first = a } }; if n == "time" { times += 1 } } }
        let d = try XCTUnwrap(drive().saved()), u = try XCTUnwrap(d.file()), r = R(), p = try XCTUnwrap(XMLParser(contentsOf: u)); p.delegate = r; XCTAssertTrue(p.parse()); XCTAssertEqual(u.pathExtension, "gpx")
        XCTAssertEqual(r.pts, d.road.count); XCTAssertEqual(r.times, d.road.count); XCTAssertEqual(Double(r.first?["lat"] ?? ""), 48); XCTAssertEqual(r.first?["lon"], "11.000000")
        let long = SavedDrive.thinned((0..<50_000).map { .init(la: Double($0), lo: 0, al: nil, t: Date()) }); XCTAssertEqual(long.count, 4000); XCTAssertEqual(long.first?.la, 0); XCTAssertEqual(long.last?.la, 49_999)
    }

    // MARK: File Opener

    func testTheLastFilesComeBackAndTheOldestGo() throws {
        let was = RecentFiles.folder; RecentFiles.folder = folder(); defer { RecentFiles.folder = was }
        let from = folder(); func file(_ n: String, _ size: Int) throws -> URL { let u = from.appendingPathComponent(n); try Data(repeating: 7, count: size).write(to: u); return u }
        for i in 1...10 { RecentFiles.add(try file("doc \(i).txt", 100 + i), now: Date(timeIntervalSince1970: Double(i))) }
        var l = RecentFiles.load(); XCTAssertEqual(l.map(\.name), (3...10).reversed().map { "doc \($0).txt" }); XCTAssertEqual(try Data(contentsOf: l[0].url).count, 110)
        try FileManager.default.removeItem(at: from.appendingPathComponent("doc 10.txt")); XCTAssertEqual(try Data(contentsOf: l[0].url).count, 110, "it went with the person's own file")
        RecentFiles.add(l[3].url); l = RecentFiles.load(); XCTAssertEqual(l[0].name, "doc 7.txt"); XCTAssertEqual(l.count, 8, "opening from the list made a copy")
        RecentFiles.add(try file("doc 9.txt", 109)); XCTAssertEqual(RecentFiles.load().filter { $0.name == "doc 9.txt" }.count, 1)
        let gone = l[1].url; XCTAssertFalse(RecentFiles.forget(l[1]).contains { $0.id == l[1].id }); XCTAssertFalse(FileManager.default.fileExists(atPath: gone.path))
    }

    // MARK: Color Vision

    func testAPhotosColoursAndHowMuchOfEach() throws {
        let i = image(1000, 500) { c in UIColor(red: 0.15, green: 0.35, blue: 0.9, alpha: 1).setFill(); c.fill(CGRect(x: 0, y: 0, width: 600, height: 500)); UIColor(red: 0.9, green: 0.1, blue: 0.1, alpha: 1).setFill(); c.fill(CGRect(x: 600, y: 0, width: 300, height: 500)); UIColor.white.setFill(); c.fill(CGRect(x: 900, y: 0, width: 100, height: 500)) }
        let s = PhotoColors.main(try XCTUnwrap(i.cgImage)); XCTAssertEqual(s.prefix(3).map(\.name), ["Blue", "Red", "White"]); XCTAssertEqual(s[0].share, 0.6, accuracy: 0.03); XCTAssertEqual(s[1].share, 0.3, accuracy: 0.03)
        for (x, n) in [(0.1, "Blue"), (0.7, "Red"), (0.97, "White")] { let c = try XCTUnwrap(PhotoColors.at(x, 0.5, in: i.cgImage!)); XCTAssertEqual(ColorVision.name(r: c.x, g: c.y, b: c.z).name, n) }
        XCTAssertNotNil(PhotoColors.at(0, 0, in: i.cgImage!)); XCTAssertNotNil(PhotoColors.at(1, 1, in: i.cgImage!))
    }

    // MARK: Face Emoji

    func testTheEmojiIsAtFullSizeLeansAndGrows() throws {
        let photo = image(4000, 3000) { c in UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 4000, height: 3000)) }, box = CGRect(x: 0.4, y: 0.4, width: 0.1, height: 0.1333)
        func covered(_ c: FaceCover) throws -> CGRect {
            let o = FaceEmoji.render(photo, covers: [c], scale: 1), cg = try XCTUnwrap(o.cgImage); XCTAssertEqual(cg.width, 4000); XCTAssertEqual(cg.height, 3000)
            var p = [UInt8](repeating: 0, count: 400 * 300 * 4); CGContext(data: &p, width: 400, height: 300, bitsPerComponent: 8, bytesPerRow: 1600, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!.draw(cg, in: CGRect(x: 0, y: 0, width: 400, height: 300))
            var r = CGRect.null; for y in 0..<300 { for x in 0..<400 where p[(y * 400 + x) * 4 + 2] < 200 { r = r.union(CGRect(x: x, y: y, width: 1, height: 1)) } }; return r
        }
        let plain = try covered(FaceCover(rect: box, emoji: "😎")), big = try covered(FaceCover(rect: box, emoji: "😎", size: 2)), lean = try covered(FaceCover(rect: box, emoji: "😎", angle: 30))
        XCTAssertTrue(plain.insetBy(dx: -2, dy: -2).contains(CGRect(x: 163, y: 123, width: 34, height: 34)), "the face shows: \(plain)"); XCTAssertEqual(big.width / plain.width, 2, accuracy: 0.15); XCTAssertEqual(lean.midX, plain.midX, accuracy: 3); XCTAssertEqual(lean.midY, plain.midY, accuracy: 3)
    }
    func testAnyEmojiCanBeTyped() { XCTAssertEqual(FaceEmoji.first(in: "abc🦊d"), "🦊"); XCTAssertEqual(FaceEmoji.first(in: "👨‍👩‍👧"), "👨‍👩‍👧"); XCTAssertEqual(FaceEmoji.first(in: "❤️"), "❤️"); XCTAssertNil(FaceEmoji.first(in: "hello 7#")) }
}

import SoundAnalysis
private enum SNLabels { static func all() throws -> [String] { try SNClassifySoundRequest(classifierIdentifier: .version1).knownClassifications } }

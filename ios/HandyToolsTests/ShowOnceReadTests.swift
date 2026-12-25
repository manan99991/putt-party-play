import XCTest
@testable import HandyTools

/// "Show it once": the steps read from what was measured on the two sides of an example.
final class ShowOnceReadTests: XCTestCase {
    private typealias F = ShowOnce.Facts
    private func told(_ r: ShowOnce.Reading) -> String {
        r.steps.map { s in s.block.rawValue + (s.settings.isEmpty ? "" : "(" + s.settings.sorted { $0.key < $1.key }.map { $0.key + " " + $0.value }.joined(separator: ", ") + ")") }.joined(separator: " > ")
    }
    private func check(_ a: F, _ b: F, _ want: String, unsure: Bool = false, line: UInt = #line) {
        let r = ShowOnce.read(a, b)
        XCTAssertEqual(told(r), want, line: line); XCTAssertEqual(r.unsure != nil, unsure, r.unsure ?? "nothing said", line: line)
        if !r.steps.isEmpty { XCTAssertNil(Chain(id: "t", name: "T", steps: r.steps).problem(starting: a.kind), line: line) }
    }
    private let photo = F(kind: .photoFile, ext: "heic", bytes: 3_400_000, width: 4032, height: 3024, hasPlace: true, faces: 2)
    private let letter = "The meeting moved to Thursday at ten. Please bring the signed form and two copies of your passport. Parking is free behind the building, but the gate closes at six. If you can't come, tell us by Tuesday so someone else can have your place. We look forward to seeing you there and hope the journey is easy. Best wishes from the whole team at the office."

    func testPhotos() {
        var b = photo; b.ext = "jpg"; b.bytes = 890_000; b.hasPlace = false; b.width = 2016; b.height = 1512
        check(photo, b, "stripLocation > shrinkImage(mb 1)")
        b = photo; b.ext = "png"; b.bytes = 9_000_000
        check(photo, b, "convertImage(format PNG)")
        b = photo; b.ext = "png"; b.seeThrough = true; b.hasPlace = false; b.faces = 1
        check(photo, b, "cutout")
        b = photo; b.ext = "jpg"; b.bytes = 3_000_000; b.faces = 0; b.hasPlace = false
        check(photo, b, "hideSensitive > convertImage(format JPG)")
        b = photo; b.ext = "jpg"; b.width = 600; b.height = 600; b.bytes = 90_000; b.hasPlace = false
        check(photo, b, "resizePhoto(size 600x600) > convertImage(format JPG)")
        b = photo; b.ext = "jpeg"; var a = photo; a.ext = "jpg"
        check(a, b, "", unsure: true)       // jpeg and jpg are one format; the same photo has nothing to do
        check(photo, F(kind: .pdf, ext: "pdf", bytes: 400_000, pages: [""]), "photoPdf")
        check(photo, photo, "", unsure: true)
    }
    func testWords() {
        let a = F(kind: .text, text: letter, lang: "en")
        check(a, F(kind: .text, text: "La reunión pasó al jueves a las diez. Traiga el formulario firmado y dos copias de su pasaporte. El aparcamiento es gratis detrás del edificio, pero la puerta cierra a las seis. Si no puede venir, avísenos antes del martes para que otra persona ocupe su lugar.", lang: "es"), "translate(to es)")
        check(a, F(kind: .text, text: "The meeting moved to Thursday at ten. Tell us by Tuesday if you can't come.", lang: "en"), "summarize(sentences 2)")
        check(a, F(kind: .text, text: "• Meeting is Thursday at ten\n• Bring the form\n• Tell us by Tuesday", lang: "en"), "summarize(format bullets, sentences 3)")
        check(a, F(kind: .text, text: "La reunión es el jueves a las diez. Avise antes del martes.", lang: "es"), "summarize(sentences 2) > translate(to es)")
        check(F(kind: .text, text: "hello   there\n\n\n\nsee  you"), F(kind: .text, text: "hello there\n\nsee you"), "cleanText")
        check(F(kind: .text, text: "look https://shop.com/a?utm_source=x&fbclid=9 nice"), F(kind: .text, text: "look https://shop.com/a nice"), "cleanLinks")
        check(F(kind: .text, text: "Call Ana on +1 415 555 0101 or write to ana@example.com before Friday"), F(kind: .text, text: "+1 415 555 0101\nana@example.com"), "pullDetails")
        check(a, F(kind: .text, text: "Good day. We have rescheduled for Thursday, 10 o'clock. Kindly carry your completed paperwork plus duplicate travel documents. You may leave your car free of charge at the rear, though entry shuts at 18:00. Should this be impossible, inform us no later than Tuesday, allowing another guest to attend. Our staff cannot wait to welcome you and wish you safe travels.", lang: "en"), "rewrite(style clear)", unsure: true)
        check(a, F(kind: .audio, ext: "m4a", seconds: 30, sound: true), "readAloud")
        check(a, F(kind: .file, ext: "csv", text: "a,b"), "makeTable")
        var page = photo; page.text = letter; page.lang = "en"
        check(page, a, "readText")
        check(page, F(kind: .text, text: "La reunión pasó al jueves a las diez. Traiga el formulario firmado y dos copias de su pasaporte. El aparcamiento es gratis detrás del edificio, pero la puerta cierra a las seis. Si no puede venir, avísenos.", lang: "es"), "readText > translate(to es)")
    }
    func testPDFs() {
        let a = F(kind: .pdf, ext: "pdf", bytes: 12_000_000, pages: ["one", "two", "three", "four", "five"], text: letter, lang: "en")
        var b = a; b.pages = ["one", "two", "five"]; b.bytes = 7_100_000
        check(a, b, "pdfPages(pages 1-2, 5)")
        b = a; b.bytes = 1_800_000; check(a, b, "pdfShrink(mb 2)")
        b = F(kind: .pdf, ext: "pdf", bytes: 12_000_100, locked: true); check(a, b, "pdfLock(password )", unsure: true)
        check(a, F(kind: .text, text: "The meeting moved to Thursday at ten.", lang: "en"), "pdfText > summarize(sentences 1)")
        check(a, a, "", unsure: true)
    }
    func testVideosAndSound() {
        let a = F(kind: .video, ext: "mov", bytes: 90_000_000, width: 1920, height: 1080, seconds: 60, sound: true)
        var b = a; b.sound = false; check(a, b, "videoMute")
        b = a; b.bytes = 15_000_000; b.sound = false; check(a, b, "videoMute > videoShrink(mb 16)")
        b = a; b.seconds = 15; b.bytes = 22_000_000; check(a, b, "videoTrim(secs 15, side first)", unsure: true)
        b = a; b.width = 608; b.height = 1080; check(a, b, "videoVertical")
        b = a; b.width = 1080; b.height = 1920; check(a, b, "videoRotate(turn right)", unsure: true)
        check(a, F(kind: .file, ext: "gif", bytes: 4_000_000), "videoGif")
        check(a, F(kind: .audio, ext: "m4a", bytes: 900_000, seconds: 60, sound: true), "videoAudio")
        check(a, F(kind: .text, text: letter, lang: "en"), "videoAudio > speechText")
        check(F(kind: .audio, ext: "m4a", bytes: 900_000, seconds: 600, sound: true), F(kind: .text, text: "They agreed on Thursday. Ana sends the form.", lang: "en"), "speechText > summarize(sentences 2)")
    }
    /// What can't be done is said, and nothing is made up.
    func testNothingFits() {
        check(F(kind: .audio, ext: "m4a", seconds: 10, sound: true), F(kind: .video, ext: "mov", seconds: 10), "", unsure: true)
        check(F(kind: .text, text: "hi there"), F(kind: .video), "", unsure: true)
    }
    func testAgrees() {
        var want = photo; want.ext = "jpg"; want.bytes = 890_000; want.hasPlace = false
        var made = want; made.bytes = 960_000
        XCTAssertTrue(ShowOnce.agrees(made, want, from: photo))
        made.hasPlace = true; XCTAssertFalse(ShowOnce.agrees(made, want, from: photo), "the place is still in it")
        XCTAssertFalse(ShowOnce.agrees(F(kind: .text), want, from: photo))
    }
}

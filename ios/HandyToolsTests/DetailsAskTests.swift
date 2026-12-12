import XCTest
@testable import HandyTools

/// Ask for details: the request and reply links, read back exactly, with nothing harmful getting through.
final class DetailsAskTests: XCTestCase {
    func testTheAskLinkCarriesTheRequestAfterTheHash() throws {
        let a = DetailsAsk.Ask(id: "abc123", from: "Manan", to: "Priya", k: "personal", f: ["birthday", "phone"])
        let link = try XCTUnwrap(DetailsAsk.askLink(a))
        XCTAssertTrue(link.absoluteString.hasPrefix("https://manan99991.github.io/tenzy/d.html#a="), "the request rides after # so the site never sees it")
        let msg = DetailsAsk.message(a, link: link)
        XCTAssertTrue(msg.hasPrefix("Hi Priya!"))
        XCTAssertTrue(msg.contains("birthday and phone"))
    }

    /// The exact reply the web page (d.html) builds: base64url JSON after #r=, also as tenzy://details?d=.
    func testAReplyFromThePageOrTheAppLinkIsRead() throws {
        let json = #"{"v":1,"id":"abc123","k":"personal","name":"Priya Patel","birthday":"-03-14","phone":"+1 630 555 0199","email":"priya@example.com"}"#
        let packed = DetailsAsk.b64url(Data(json.utf8))
        for text in ["Here are my details, Priya. Tap to save them: https://manan99991.github.io/tenzy/d.html#r=\(packed)", "tenzy://details?d=\(packed)"] {
            let r = try XCTUnwrap(DetailsAsk.reply(from: text))
            XCTAssertEqual(r.name, "Priya Patel"); XCTAssertEqual(r.id, "abc123")
            XCTAssertEqual(r.birthdayComponents?.month, 3); XCTAssertEqual(r.birthdayComponents?.day, 14); XCTAssertNil(r.birthdayComponents?.year)
        }
        let withYear = DetailsAsk.reply(from: "tenzy://details?d=" + DetailsAsk.b64url(Data(#"{"name":"A","birthday":"1990-12-01"}"#.utf8)))
        XCTAssertEqual(withYear?.birthdayComponents?.year, 1990)
    }

    func testJunkAndEmptyRepliesAreRefusedAndTextIsCleaned() {
        XCTAssertNil(DetailsAsk.reply(from: "tenzy://details?d=notbase64!!"))
        XCTAssertNil(DetailsAsk.reply(from: "tenzy://details?d=" + DetailsAsk.b64url(Data("{}".utf8))), "nothing shared = nothing to save")
        let bad = DetailsAsk.reply(from: "tenzy://details?d=" + DetailsAsk.b64url(Data(#"{"name":"Bo\u0000b","birthday":"2020-13-40","phone":"\#(String(repeating: "9", count: 200))"}"#.utf8)))
        XCTAssertEqual(bad?.name, "Bo b"); XCTAssertNil(bad?.birthday, "an impossible date is dropped"); XCTAssertEqual(bad?.phone?.count, 40)
    }

    func testAReplyFindsTheSamePersonByPhoneOrEmail() {
        var p = ContactBook.Person(id: "1"); p.given = "Priya"; p.phones = [.init(label: "mobile", value: "(630) 555-0199")]
        var q = ContactBook.Person(id: "2"); q.given = "Sam"; q.emails = [.init(label: "home", value: "Sam@Example.com")]
        XCTAssertEqual(DetailsAsk.match(.init(name: "P", phone: "+1 630 555 0199"), in: [p, q])?.id, "1")
        XCTAssertEqual(DetailsAsk.match(.init(name: "S", email: "sam@example.com"), in: [p, q])?.id, "2")
        XCTAssertNil(DetailsAsk.match(.init(name: "Nobody"), in: [p, q]))
    }
}

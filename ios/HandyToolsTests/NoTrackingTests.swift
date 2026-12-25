import XCTest
@testable import HandyTools

/// The App Privacy label says no tracking and nothing collected (Apple, 23 Dec, 5.1.2(i)): the app that was built is looked through.
final class NoTrackingTests: XCTestCase {
    private let words = ["AppTrackingTransparency", "ATTrackingManager", "NSUserTrackingUsageDescription", "ASIdentifierManager", "AdSupport.framework", "advertisingIdentifier", "GADMobileAds", "GADApplicationIdentifier", "GoogleMobileAds", "SKAdNetworkItems"]

    func testNothingInTheAppTracksOrAdvertises() throws {
        let app = Bundle.main.bundleURL, fm = FileManager.default; var read = 0
        for case let f as URL in try XCTUnwrap(fm.enumerator(at: app, includingPropertiesForKeys: [.isRegularFileKey])) where !f.path.contains(".xctest") && !f.path.contains("XCTest") && !f.path.contains("Testing.framework") {
            if f.lastPathComponent == "Info.plist" {
                let d = try XCTUnwrap(PropertyListSerialization.propertyList(from: Data(contentsOf: f), format: nil) as? [String: Any])
                for w in words { XCTAssertNil(d[w], "\(w) in \(f.path)") }
            }
            guard let h = try? FileHandle(forReadingFrom: f), let head = try? h.read(upToCount: 4), head == Data([0xCF, 0xFA, 0xED, 0xFE]) || head == Data([0xCA, 0xFE, 0xBA, 0xBE]) else { continue }
            let bytes = try Data(contentsOf: f, options: .mappedIfSafe); read += 1
            for w in words { XCTAssertNil(bytes.range(of: Data(w.utf8)), "\(w) is in \(f.lastPathComponent)") }
        }
        XCTAssertGreaterThan(read, 0, "no program was read")
    }
    func testThePrivacyFilesSayNothingIsCollected() throws {
        let app = Bundle.main.bundleURL
        var files: [URL] = [app.appendingPathComponent("PrivacyInfo.xcprivacy")]
        for x in try FileManager.default.contentsOfDirectory(at: app.appendingPathComponent("PlugIns"), includingPropertiesForKeys: nil) where x.pathExtension == "appex" { files.append(x.appendingPathComponent("PrivacyInfo.xcprivacy")) }
        XCTAssertGreaterThanOrEqual(files.count, 3)
        for f in files {
            let d = try XCTUnwrap(PropertyListSerialization.propertyList(from: Data(contentsOf: f), format: nil) as? [String: Any], f.path)
            XCTAssertEqual(d["NSPrivacyTracking"] as? Bool, false, f.path); XCTAssertEqual((d["NSPrivacyTrackingDomains"] as? [Any])?.count ?? 0, 0, f.path)
            XCTAssertEqual((d["NSPrivacyCollectedDataTypes"] as? [Any])?.count, 0, f.path)
        }
    }
    func testCartoonsNeverGoOnline() { XCTAssertFalse(CartoonMaker.onlineArtOn) }
}

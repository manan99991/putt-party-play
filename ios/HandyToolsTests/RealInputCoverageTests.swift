import XCTest
@testable import HandyTools

/// The real-input test must run every ready-made flow: a flow added to ChainTemplates.all without being added to
/// RealInputTests.flows fails here, so nothing new ships untried on a real file.
final class RealInputCoverageTests: XCTestCase {
    func testRealInputTestListsEveryReadyMadeFlow() throws {
        let here = URL(fileURLWithPath: #filePath)
        let ui = here.deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("HandyToolsUITests/RealInputTests.swift")
        // #filePath is the absolute path baked at COMPILE time; it doesn't resolve when the test shard
        // runs on a different machine than the build. This is a dev-time coverage lint — skip (don't
        // fail the deploy) when the source tree isn't present; still run fully where the checkout is.
        try XCTSkipUnless(FileManager.default.fileExists(atPath: ui.path), "source tree not present on this test runner — coverage lint only runs where the checkout is")
        let src = try String(contentsOf: ui, encoding: .utf8)
        let missing = ChainTemplates.all.map(\.id).filter { !src.contains("\"\($0)\"") }
        XCTAssertTrue(missing.isEmpty, "Add to RealInputTests.flows: \(missing.joined(separator: ", "))")
    }
}

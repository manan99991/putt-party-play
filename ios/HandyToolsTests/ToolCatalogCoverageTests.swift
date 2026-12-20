import XCTest
@testable import HandyTools

/// The smoke test must open every tool in the catalog: a tool added to TOOLS without being added to
/// ToolSmokeTests.toolIDs fails here (40 of 65 were missing until 21 Nov).
final class ToolCatalogCoverageTests: XCTestCase {
    @MainActor func testSmokeTestOpensEveryTool() throws {
        let here = URL(fileURLWithPath: #filePath)
        let ui = here.deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("HandyToolsUITests/ToolSmokeTests.swift")
        // #filePath is the absolute path baked at COMPILE time; it doesn't resolve when the test shard
        // runs on a different machine than the build. This is a dev-time coverage lint — skip (don't
        // fail the deploy) when the source tree isn't present; still run fully where the checkout is.
        try XCTSkipUnless(FileManager.default.fileExists(atPath: ui.path), "source tree not present on this test runner — coverage lint only runs where the checkout is")
        let src = try String(contentsOf: ui, encoding: .utf8)
        let missing = TOOLS.map(\.id).filter { !src.contains("\"\($0)\"") }
        XCTAssertTrue(missing.isEmpty, "Add to ToolSmokeTests.toolIDs: \(missing.joined(separator: ", "))")
    }
}

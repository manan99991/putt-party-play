import XCTest
import Security
@testable import HandyTools

/// 26 Dec owner rule: no saved thing is ever lost on an app update. A new version copies every store before anything
/// reads it, runs each store's chain one step at a time (a failed step leaves the store as it was), keeps 2 versions
/// of copies, and the vault key survives the passcode being turned off.
final class DataUpgradeTests: XCTestCase {
    private func dir() throws -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("dg-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: u) }
        return u
    }

    func testANewVersionCopiesEveryStoreFirst() throws {
        let root = try dir(), backups = try dir()
        let d = UserDefaults(suiteName: "dg-\(UUID().uuidString)")!
        try FileManager.default.createDirectory(at: root.appendingPathComponent("DayDiary"), withIntermediateDirectories: true)
        try Data("sealed".utf8).write(to: root.appendingPathComponent("DayDiary/2026-12-20.day"))
        try Data(#"[{"name":"Vitamin D"}]"#.utf8).write(to: root.appendingPathComponent("meds.json"))
        DataGuard.onLaunch(defaults: d, version: "1.2.69-1", roots: [root], backups: backups)
        DataGuard.onLaunch(defaults: d, version: "1.2.72-1", roots: [root], backups: backups)
        let kept = backups.appendingPathComponent("1.2.69-1/0")
        XCTAssertEqual(try Data(contentsOf: kept.appendingPathComponent("DayDiary/2026-12-20.day")), Data("sealed".utf8))
        XCTAssertEqual(try Data(contentsOf: kept.appendingPathComponent("meds.json")), Data(#"[{"name":"Vitamin D"}]"#.utf8))
        XCTAssertEqual(try Data(contentsOf: root.appendingPathComponent("meds.json")), Data(#"[{"name":"Vitamin D"}]"#.utf8), "the store itself untouched")
    }

    func testOnlyTheLastTwoVersionsOfCopiesAreKept() throws {
        let root = try dir(), backups = try dir()
        let d = UserDefaults(suiteName: "dg-\(UUID().uuidString)")!
        try Data("x".utf8).write(to: root.appendingPathComponent("a.json"))
        for v in ["1", "2", "3", "4"] { DataGuard.onLaunch(defaults: d, version: v, roots: [root], backups: backups); Thread.sleep(forTimeInterval: 1.1) }
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: backups.path).sorted(), ["2", "3"])
    }

    func testAChainRunsStepByStepAndAFailedStepLeavesTheStore() throws {
        let root = try dir(), d = UserDefaults(suiteName: "dg-\(UUID().uuidString)")!
        try Data("v1".utf8).write(to: root.appendingPathComponent("s.json"))
        try Data("v1".utf8).write(to: root.appendingPathComponent("t.json"))
        let saved = DataGuard.steps; defer { DataGuard.steps = saved }
        DataGuard.steps = ["s.json": [1: { _ in Data("v2".utf8) }], "t.json": [1: { _ in nil }]]
        // Pretend today's version of both stores is 2.
        d.set(1, forKey: "dataguard.v.s.json"); d.set(1, forKey: "dataguard.v.t.json")
        DataGuard.migrate(roots: [root], defaults: d, current: ["*": 2])
        XCTAssertEqual(try Data(contentsOf: root.appendingPathComponent("s.json")), Data("v2".utf8))
        XCTAssertEqual(try Data(contentsOf: root.appendingPathComponent("t.json")), Data("v1".utf8))
    }

    func testTheVaultKeySurvivesThePasscodeBeingTurnedOff() {
        XCTAssertEqual(VaultCrypto.keyAccessible as String, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly as String)
    }
}

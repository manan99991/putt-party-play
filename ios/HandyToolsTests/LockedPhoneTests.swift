import XCTest
@testable import HandyTools

/// The app opened while the phone is locked (an alert's button, an overnight run): the saved lists can't be read then, and must
/// be whole afterwards. A file nobody may read stands in for one the phone has locked.
@MainActor final class LockedPhoneTests: XCTestCase {
    private var dir: URL!
    override func setUp() async throws {
        dir = FileManager.default.temporaryDirectory.appendingPathComponent("locked-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    }
    override func tearDown() async throws { UserDefaults.standard.removeObject(forKey: "meds.takenWhileLocked"); try? FileManager.default.removeItem(at: dir) }
    private func lock(_ u: URL, _ on: Bool) throws {
        try FileManager.default.setAttributes([.posixPermissions: on ? 0 : 0o600], ofItemAtPath: u.path)
        if on { try XCTSkipIf((try? Data(contentsOf: u)) != nil, "this machine reads files it has no right to") }
    }
    private func doc(_ to: String) -> Invoice.Doc {
        Invoice.Doc(kind: .invoice, number: "1", date: Date(), due: nil, from: "Me", to: to, lines: [], taxPercent: 0, notes: "", currency: "USD")
    }
    private func unlockNews() async throws {
        NotificationCenter.default.post(name: UIApplication.protectedDataDidBecomeAvailableNotification, object: nil)
        try await Task.sleep(for: .milliseconds(300))
    }

    func testInvoicesSurviveAnOvernightRun() async throws {
        let first = InvoiceStore(folder: dir)
        for n in ["Ana", "Ben"] { first.add(doc(n)) }
        let u = dir.appendingPathComponent("invoices.json"), whole = try Data(contentsOf: u)
        try lock(u, true)
        let night = InvoiceStore(folder: dir)                    // opened in the background
        XCTAssertTrue(night.docs.isEmpty)
        night.add(doc("Cy"))
        try lock(u, false)
        XCTAssertEqual(try Data(contentsOf: u), whole, "nothing was written over it")
        try await unlockNews()
        XCTAssertEqual(Set(night.docs.map(\.to)), ["Ana", "Ben", "Cy"])
        XCTAssertEqual(Set(InvoiceStore(folder: dir).docs.map(\.to)), ["Ana", "Ben", "Cy"], "and on file")
    }

    func testTakenOnTheLockScreenIsNotLostAndNoMedicineIs() async throws {
        let u = dir.appendingPathComponent("meds.json"), first = MedStore(file: u)
        let iron = Med(name: "Iron", supply: 10, perDose: 1), zinc = Med(name: "Zinc")
        first.save(iron); first.save(zinc)
        try lock(u, true)
        let woken = MedStore(file: u)
        XCTAssertTrue(woken.meds.isEmpty)
        woken.takenFromAlert(medID: iron.id)
        woken.reschedule()                                        // must not take the reminders of a list it can't see
        try lock(u, false)
        try await unlockNews()
        XCTAssertEqual(Set(woken.meds.map(\.name)), ["Iron", "Zinc"])
        XCTAssertEqual(woken.meds.first { $0.name == "Iron" }?.supply, 9, "the dose ticked off on the Lock Screen counts")
        XCTAssertEqual(MedStore(file: u).log.filter { $0.medID == iron.id && $0.taken != nil }.count, 1)
        first.delete(iron); first.delete(zinc)                    // tidies their reminders
    }

    func testAPlannerItemIsRecoverable() throws {
        let saved = AppBin.root; AppBin.root = dir.appendingPathComponent("bin"); defer { AppBin.root = saved }
        let e = PlannerStore.Entry(text: "Buy paint \(UUID().uuidString.prefix(5))", list: "Home")
        let s = PlannerStore.shared
        s.add([e]); s.remove(e)
        XCTAssertFalse(s.entries.contains { $0.id == e.id })
        let kept = try XCTUnwrap(AppBin.all().first { $0.kind == .plan && $0.title == e.text })
        XCTAssertTrue(AppBin.restore(kept)); XCTAssertTrue(s.entries.contains { $0.id == e.id })
        s.remove(e)
    }
}

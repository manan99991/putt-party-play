import XCTest
import Photos
import UIKit
@testable import HandyTools

/// 14 Dec: twice in CI the app died at Cleaner (or on the page opened right after it) without a normal crash report —
/// run 49211959338 (every launch after Cleaner crashed, then SpringBoard) and run 49226461866 (no process ID on the
/// next page). A memory kill leaves no crash report, and the simulator has no memory limit, so a Cleaner that grows
/// without bound takes the whole simulator down instead of being stopped.
///
/// The duplicate check reads every photo one after another in a single loop. On the simulator (and on a phone for a
/// photo just saved) the small preview is missing and the picture is decoded from the photo itself; every decoded
/// picture that Photos hands back is only released when the loop's autorelease pool drains — at the end of the whole
/// library. These measure the app's real memory (phys_footprint) while the check runs over big, made-up photos.
final class CleanerMemoryTests: XCTestCase {

    /// Memory the system charges this app for, in bytes (what jetsam judges on a phone).
    static func footprint() -> UInt64 {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<integer_t>.size)
        let kr = withUnsafeMutablePointer(to: &info) { p in
            p.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count) }
        }
        return kr == KERN_SUCCESS ? info.phys_footprint : 0
    }

    /// The highest footprint seen while `work` runs, read every 20 ms on another thread.
    final class PeakWatch: @unchecked Sendable {
        private let lock = NSLock()
        private var peak: UInt64 = 0
        private var running = true
        func start() {
            let t = Thread { [self] in
                while true {
                    let f = CleanerMemoryTests.footprint()
                    lock.lock(); peak = max(peak, f); let go = running; lock.unlock()
                    if !go { return }
                    Thread.sleep(forTimeInterval: 0.02)
                }
            }
            t.start()
        }
        func stop() -> UInt64 { lock.lock(); running = false; let p = peak; lock.unlock(); return p }
    }

    private static let count = 30
    private static let day = Date(timeIntervalSince1970: 1_672_531_200)   // 1 Jan 2023: these photos only

    /// A big made-up photo (12 MP, the size a phone camera saves): coloured 8×8 blocks picked by the seed, as JPEG.
    private static func bigPhoto(_ seed: Int) -> Data? {
        autoreleasepool {
            var s = UInt64(seed) &* 104_729 &+ 7
            func next() -> UInt64 { s = s &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407; return s >> 33 }
            let w = 4032.0, h = 3024.0
            let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
            let img = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f).image { c in
                for y in 0..<8 { for x in 0..<8 {
                    UIColor(hue: CGFloat(next() % 360) / 360, saturation: 0.6, brightness: CGFloat(next() % 70 + 30) / 100, alpha: 1).setFill()
                    c.fill(CGRect(x: Double(x) * w / 8, y: Double(y) * h / 8, width: w / 8, height: h / 8))
                } }
            }
            return img.jpegData(compressionQuality: 0.8)
        }
    }

    private static func seededIDs() -> [String] {
        let o = PHFetchOptions()
        o.predicate = NSPredicate(format: "creationDate >= %@ AND creationDate < %@", day as NSDate, day.addingTimeInterval(86_400) as NSDate)
        var ids: [String] = []
        PHAsset.fetchAssets(with: .image, options: o).enumerateObjects { a, _, _ in ids.append(a.localIdentifier) }
        return ids
    }

    private func seed() async throws {
        let have = Self.seededIDs().count
        guard have < Self.count else { return }
        for i in have..<Self.count {
            guard let data = Self.bigPhoto(i) else { continue }
            try await PHPhotoLibrary.shared().performChanges {
                let r = PHAssetCreationRequest.forAsset()
                r.addResource(with: .photo, data: data, options: nil)
                r.creationDate = Self.day.addingTimeInterval(Double(i) * 60)
            }
        }
    }

    /// The whole duplicate check over 30 big photos the app has never seen must not grow the app by hundreds of MB:
    /// each photo is read, hashed and let go before the next one.
    func testDuplicateCheckOverBigPhotosStaysSmall() async throws {
        executionTimeAllowance = 600   // saving 30 big photos on a loaded simulator takes a while
        // Never ask: the workflows grant photo access with `simctl privacy` before testing; without it, fail in a second.
        let status = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        XCTAssertEqual(status, .authorized, "grant photo access first: xcrun simctl privacy <sim> grant photos com.tenzy.toolkit")
        guard status == .authorized else { return }
        try await seed()
        XCTAssertGreaterThanOrEqual(Self.seededIDs().count, Self.count, "the big photos were saved")
        try? FileManager.default.removeItem(at: PhotoCleaner.DupHashIndex.file)   // read every photo, as the first check does

        let before = Self.footprint()
        let watch = PeakWatch(); watch.start()
        let began = Date()
        let found = await PhotoCleaner.duplicates { _ in }
        let peak = watch.stop()
        let grew = Int64(peak) - Int64(before)
        print("DIAG| CLEANERMEM duplicates: before=\(before >> 20)MB peak=\(peak >> 20)MB grew=\(grew >> 20)MB photos=\(found.photos) videos=\(found.videos) skipped=\(found.skipped) groups=\(found.groups.count) \(Int(Date().timeIntervalSince(began)))s")
        XCTAssertGreaterThanOrEqual(found.photos, Self.count)
        XCTAssertLessThan(grew, 250 << 20, "the duplicate check grew the app by \(grew >> 20) MB over \(found.photos) photos — pictures are held until the whole library is read")
    }

    /// Written straight to stderr (unbuffered), so a line survives even if the test is killed at its time limit.
    static func diag(_ line: String) {
        FileHandle.standardError.write(Data(("DIAG| CLEANERMEM " + line + "\n").utf8))
    }

    /// Runs `work` on a plain thread and waits at most `seconds`. Returns false if it was still running (it is left
    /// behind, stuck, so the rest of the test can still report).
    static func timed(_ seconds: Double, _ work: @escaping @Sendable () -> Void) -> Bool {
        let done = DispatchSemaphore(value: 0)
        Thread { work(); done.signal() }.start()
        return done.wait(timeout: .now() + seconds) == .success
    }

    /// Cleaner's "No people" check reads every screenshot at 512 px, four at a time, and looks for a face in each. It must
    /// finish, and stay small.
    ///
    /// Runs 49319481299 and 49331867519: this test hit its 10-minute limit both times, the second time AFTER PeopleScan
    /// stopped blocking on Photos (async request, 15 s give-up) and with a 4-minute watchdog that never printed. So the
    /// first theory (a synchronous Photos request) was wrong or incomplete. Same failure twice: no more code changes until
    /// these steps say where it stops. Each runs on a plain thread with its own limit and prints as it goes:
    ///   1. the new async 512 px request for one photo, 2. face detection (Vision) on that picture,
    ///   3. the old synchronous request, 4. the whole scan, raced against 4 minutes without waiting for it to end.
    ///
    /// Run 49344156066 answered it: steps 1–3 took 8 ms, 0.8 s and 81 ms, yet the scan answered 0 of 30 in 4 minutes.
    /// Every answer is handed to the main actor (`answer` is @MainActor, as Cleaner's screen needs), and while this test
    /// ran off the main actor, XCTest's async bridge never let the main actor run: nothing could be delivered. On the
    /// phone Cleaner calls it from the screen, where the main actor is free (Manan: Cleaner then Scan is fine). The test
    /// now runs on the main actor, like the screen, and awaits without blocking it.
    ///
    /// Run 49351306648: on the main actor too, 0 of 30 again — that theory was wrong as well. What the scan does that
    /// steps 1–3 don't: four face detections at once, each blocking one of Swift's shared worker threads (Vision may need
    /// those same threads to finish). PeopleScan now runs Vision on its own queue. Step 4 checks that scan; step 5, last
    /// (it may leave threads stuck), runs the old way — four detections at once inside Swift tasks — with a 60 s limit
    /// and prints the machine's core count, to show whether that was the mechanism.
    @MainActor
    func testPeopleCheckOverBigPhotosStaysSmall() async throws {
        executionTimeAllowance = 600
        let status = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        XCTAssertEqual(status, .authorized, "grant photo access first: xcrun simctl privacy <sim> grant photos com.tenzy.toolkit")
        guard status == .authorized else { return }
        Self.diag("people: start")
        try await seed()
        let assets = PHAsset.fetchAssets(withLocalIdentifiers: Self.seededIDs(), options: nil)
        var list: [PHAsset] = []; assets.enumerateObjects { a, _, _ in list.append(a) }
        Self.diag("people: \(list.count) photos fetched")
        XCTAssertGreaterThanOrEqual(list.count, Self.count)
        guard let first = list.first else { return }

        // 1. The new request (async, gives up after 15 s).
        final class Pic: @unchecked Sendable { var cg: CGImage? }
        let pic = Pic()
        let t0 = Date()
        pic.cg = await PeopleScan.smallPicture(first, timeout: 15)
        Self.diag("step1 async request: picture=\(pic.cg != nil) \(Int(Date().timeIntervalSince(t0) * 1000))ms")

        // 2. Face detection on that picture (Vision), with a 30 s limit.
        if let cg = pic.cg {
            let t1 = Date()
            let ok = Self.timed(30) { let f = PeopleScan.faces(in: cg); Self.diag("step2 vision returned faces=\(f)") }
            Self.diag("step2 vision: \(ok ? "finished" : "STUCK over 30 s") \(Int(Date().timeIntervalSince(t1) * 1000))ms")
            XCTAssertTrue(ok, "face detection never returned on this simulator")
        }

        // 3. The old synchronous request, alone, with a 30 s limit.
        let t2 = Date()
        let okSync = Self.timed(30) {
            let o = PHImageRequestOptions()
            o.isSynchronous = true; o.deliveryMode = .highQualityFormat; o.resizeMode = .fast; o.isNetworkAccessAllowed = false
            var got = false
            PHImageManager.default().requestImage(for: list[1 % list.count], targetSize: CGSize(width: 512, height: 512), contentMode: .aspectFit, options: o) { img, _ in got = img != nil }
            Self.diag("step3 sync request returned picture=\(got)")
        }
        Self.diag("step3 sync request: \(okSync ? "finished" : "STUCK over 30 s") \(Int(Date().timeIntervalSince(t2) * 1000))ms")

        // 4. The whole scan, raced against 4 minutes; a stuck scan is left behind rather than waited for.
        let before = Self.footprint()
        let watch = PeakWatch(); watch.start()
        final class Count: @unchecked Sendable { let lock = NSLock(); var n = 0; var done = false }
        let answers = Count()
        let began = Date()
        let scanner = PeopleScan()
        Task.detached {
            await scanner.scan(list) { _, _ in answers.lock.lock(); answers.n += 1; answers.lock.unlock() }
            answers.lock.lock(); answers.done = true; answers.lock.unlock()
        }
        var finished = false
        var lastSaid = -1
        while Date().timeIntervalSince(began) < 240 {
            try? await Task.sleep(for: .seconds(1))
            answers.lock.lock(); let n = answers.n; finished = answers.done; answers.lock.unlock()
            if n / 4 != lastSaid { lastSaid = n / 4; Self.diag("step4 scan: \(n)/\(list.count) answered at \(Int(Date().timeIntervalSince(began)))s") }
            if finished { break }
        }
        let peak = watch.stop()
        let grew = Int64(peak) - Int64(before)
        answers.lock.lock(); let n = answers.n; answers.lock.unlock()
        Self.diag("people: finished=\(finished) before=\(before >> 20)MB peak=\(peak >> 20)MB grew=\(grew >> 20)MB answers=\(n)/\(list.count) \(Int(Date().timeIntervalSince(began)))s")
        // 5. The old way: four face detections at once inside Swift tasks (shared worker threads), 60 s limit.
        if let cg = pic.cg {
            Self.diag("step5 cores=\(ProcessInfo.processInfo.activeProcessorCount)")
            final class Done: @unchecked Sendable { let lock = NSLock(); var n = 0 }
            let done5 = Done()
            let t5 = Date()
            final class Pic5: @unchecked Sendable { let cg: CGImage; init(_ cg: CGImage) { self.cg = cg } }
            let p5 = Pic5(cg)
            for _ in 0..<4 {
                Task.detached { _ = PeopleScan.faces(in: p5.cg); done5.lock.lock(); done5.n += 1; done5.lock.unlock() }
            }
            var n5 = 0
            while Date().timeIntervalSince(t5) < 60 {
                try? await Task.sleep(for: .milliseconds(500))
                done5.lock.lock(); n5 = done5.n; done5.lock.unlock()
                if n5 == 4 { break }
            }
            Self.diag("step5 four detections in Swift tasks: \(n5)/4 done in \(Int(Date().timeIntervalSince(t5) * 1000))ms")
        }
        XCTAssertTrue(finished, "the people check didn't finish in 4 minutes (\(n) of \(list.count) answered)")
        XCTAssertEqual(n, list.count)
        XCTAssertLessThan(grew, 250 << 20, "the people check grew the app by \(grew >> 20) MB")
    }
}

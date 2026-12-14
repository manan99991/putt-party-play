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

    /// Cleaner's "No people" check reads every screenshot at 512 px, four at a time. Over the same big photos it must
    /// stay small too (a big picture decoded at full size, four at once, is ~200 MB), and it must finish.
    ///
    /// Run 49319481299: this test never finished (10-minute time-out, main thread idle, memory falling). The check then
    /// used synchronous Photos requests, four at once on Swift's shared worker threads. PeopleScan now asks without
    /// blocking and gives up on one picture after 15 s. After the scan, `probeOldWay` runs the old synchronous request
    /// alone and four at once on plain threads, with time limits, and prints what happened: that is the mechanism check.
    func testPeopleCheckOverBigPhotosStaysSmall() async throws {
        executionTimeAllowance = 600
        let status = PHPhotoLibrary.authorizationStatus(for: .readWrite)
        XCTAssertEqual(status, .authorized, "grant photo access first: xcrun simctl privacy <sim> grant photos com.tenzy.toolkit")
        guard status == .authorized else { return }
        try await seed()
        let assets = PHAsset.fetchAssets(withLocalIdentifiers: Self.seededIDs(), options: nil)
        var list: [PHAsset] = []; assets.enumerateObjects { a, _, _ in list.append(a) }
        XCTAssertGreaterThanOrEqual(list.count, Self.count)

        let before = Self.footprint()
        let watch = PeakWatch(); watch.start()
        let scanner = PeopleScan()
        final class Count: @unchecked Sendable { var n = 0 }
        let answers = Count()
        let began = Date()
        // Never hang the run: if the scan hasn't finished in 4 minutes, say how far it got and fail.
        let finished = await withTaskGroup(of: Bool.self) { group -> Bool in
            group.addTask { await scanner.scan(list) { _, _ in answers.n += 1 }; return true }
            group.addTask { try? await Task.sleep(for: .seconds(240)); return false }
            let first = await group.next() ?? false
            group.cancelAll()
            return first
        }
        let peak = watch.stop()
        let grew = Int64(peak) - Int64(before)
        print("DIAG| CLEANERMEM people: finished=\(finished) before=\(before >> 20)MB peak=\(peak >> 20)MB grew=\(grew >> 20)MB answers=\(answers.n)/\(list.count) \(Int(Date().timeIntervalSince(began)))s")
        XCTAssertTrue(finished, "the people check didn't finish in 4 minutes (\(answers.n) of \(list.count) answered)")
        XCTAssertEqual(answers.n, list.count)
        XCTAssertLessThan(grew, 250 << 20, "the people check grew the app by \(grew >> 20) MB")
        Self.probeOldWay(Array(list.prefix(8)))
    }

    /// The old way (synchronous Photos request at 512 px, then face detection), timed: one picture at a time, then four
    /// at once, each on a plain thread with a time limit so a stuck request can't stop the run. Prints only.
    static func probeOldWay(_ list: [PHAsset]) {
        func request(_ a: PHAsset) -> CGImage? {
            let o = PHImageRequestOptions()
            o.isSynchronous = true; o.deliveryMode = .highQualityFormat; o.resizeMode = .fast; o.isNetworkAccessAllowed = false
            var cg: CGImage?
            PHImageManager.default().requestImage(for: a, targetSize: CGSize(width: 512, height: 512), contentMode: .aspectFit, options: o) { img, _ in cg = img?.cgImage }
            return cg
        }
        final class Log: @unchecked Sendable { let lock = NSLock(); var lines: [String] = []; func add(_ s: String) { lock.lock(); lines.append(s); lock.unlock() } }
        let log = Log()
        // One at a time.
        for (i, a) in list.prefix(4).enumerated() {
            let done = DispatchSemaphore(value: 0)
            Thread {
                let t0 = Date(); let cg = request(a); let t1 = Date()
                let faces = cg.map { PeopleScan.faces(in: $0) } ?? false
                log.add("one \(i): picture=\(cg != nil) request=\(Int(t1.timeIntervalSince(t0) * 1000))ms vision=\(Int(Date().timeIntervalSince(t1) * 1000))ms faces=\(faces)")
                done.signal()
            }.start()
            if done.wait(timeout: .now() + 30) == .timedOut { log.add("one \(i): STUCK over 30 s") }
        }
        // Four at once, like the old scan.
        let group = DispatchGroup()
        for (i, a) in list.suffix(4).enumerated() {
            group.enter()
            Thread {
                let t0 = Date(); let cg = request(a); let t1 = Date()
                let faces = cg.map { PeopleScan.faces(in: $0) } ?? false
                log.add("four \(i): picture=\(cg != nil) request=\(Int(t1.timeIntervalSince(t0) * 1000))ms vision=\(Int(Date().timeIntervalSince(t1) * 1000))ms faces=\(faces)")
                group.leave()
            }.start()
        }
        if group.wait(timeout: .now() + 60) == .timedOut { log.add("four at once: STUCK over 60 s") }
        log.lock.lock(); let lines = log.lines; log.lock.unlock()
        for l in lines { print("DIAG| CLEANERMEM oldway \(l)") }
    }
}

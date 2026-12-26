import XCTest
import SwiftUI
import AVFoundation
@testable import HandyTools

/// The map from kind to jobs, held both ways round, and pictures of the page for different things.
@MainActor final class WhatIsItPageTests: XCTestCase {
    private var photo: ChainPayload { .image(UIGraphicsImageRenderer(size: CGSize(width: 20, height: 20)).image { _ in }) }
    private func payloads() -> [(RealType, ChainPayload)] {
        [(.photo, photo), (.gif, photo), (.pdf, .file(SampleAssets.pdf(), ext: "pdf")), (.video, .video(URL(fileURLWithPath: "/a.mov"))), (.audio, .file(Data([1]), ext: "m4a")), (.text, .text("Dinner with Sam on Friday at 7:30 pm. Call +1 212 555 0123 or see https://example.com/a?utm_source=x"))]
    }

    func testEveryJobOnTheMapIsRealAndCanBeOpened() {
        for (type, p) in payloads() {
            for s in [nil] + WhatIsIt.Subject.allCases.map(Optional.init) {
                for sure in [true, false] {
                    var a = WhatIsIt.Answer(type: type); a.subject = s; a.sure = sure && s != nil; a.maybe = sure ? [] : [s].compactMap { $0 }
                    for id in WhatIsItJobs.jobs(a) {
                        XCTAssertFalse(WhatIsItJobs.title(id, a).isEmpty, "\(id) has no short name")
                        if id.hasPrefix("tool-") { let t = String(id.dropFirst(5)); XCTAssertTrue(TOOLS.contains { $0.id == t }, "\(t) isn't a tool"); XCTAssertTrue(ToolHandoff.takes(t, p), "\(t) doesn't take \(type.rawValue) (\(s?.rawValue ?? "-"))") }
                        else if id.hasPrefix("chain-") { let c = String(id.dropFirst(6)); XCTAssertFalse(ChainTemplates.retired.contains(c), "\(c) is retired"); XCTAssertNotNil((OwnFlows.all + ChainTemplates.all).first { $0.id == c }, "\(c) isn't a flow") }
                    }
                    let jobs = PageJobs.list(a, p)
                    XCTAssertTrue((4...6).contains(jobs.count), "\(type.rawValue) \(s?.rawValue ?? "-"): \(jobs.count) jobs")
                    XCTAssertEqual(Set(jobs.map(\.title)).count, jobs.count, "a name twice for \(type.rawValue) \(s?.rawValue ?? "-")")
                    if let s, sure { XCTAssertFalse(WhatIsItJobs.called(s).isEmpty); XCTAssertFalse(WhatIsItJobs.short(s).isEmpty) }
                }
            }
        }
    }

    /// "All tools for photos": every tool that takes the type is there once, whatever the kind.
    func testEveryToolThatTakesATypeIsReachableOnce() {
        for (type, p) in payloads() {
            let k: ChainKind = p.kind == .photoFile ? .image : p.kind, tools = ToolHandoff.tools(for: k).filter { $0 != "fileviewer" }
            XCTAssertEqual(Set(tools).count, tools.count)
            let all = Guide.sort(kind: k, count: 1, tools: tools, chains: ChainStore.offers(for: k, mine: [], last: nil), voices: k == .audio).flatMap(\.options).map(\.id)
            XCTAssertEqual(Set(all).count, all.count, "twice in all tools for \(type.rawValue)")
            for t in tools { XCTAssertTrue(all.contains("tool-" + t), "\(t) missing for \(type.rawValue)") }
        }
    }

    func testAPhotoBecomesAPageForPDFToolsAndAPDFBecomesWords() async {
        let page = await ToolHandoff.suited("pdfsign", photo); XCTAssertEqual(page.first?.kind, .pdf)
        let words = await ToolHandoff.suited("terms", .file(SampleAssets.pdf(), ext: "pdf")); XCTAssertEqual(words.first?.kind, .text)
        let picture = await ToolHandoff.suited("datagrab", .file(SampleAssets.pdf(), ext: "pdf")); XCTAssertNotNil(picture.first.flatMap(ToolHandoff.image))
    }

    /// The page opens for every file there is a type for, for empty and unreadable ones, for words, several at once and a missing file, and the app stays up.
    func testThePageOpensForEveryKindOfFile() async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene), dir = FileManager.default.temporaryDirectory.appendingPathComponent("page-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true); defer { try? FileManager.default.removeItem(at: dir) }
        func make(_ name: String, _ d: Data) -> URL { let u = dir.appendingPathComponent(name); try? d.write(to: u); return u }
        let junk = Data((0..<3000).map { UInt8(truncatingIfNeeded: $0 &* 37) }), photo = SampleAssets.photo(), film = await SampleAssets.movie(seconds: 2, withSound: true)
        var all: [(String, Given?)] = []
        func add(_ urls: [URL], _ name: String) async { all.append((name, await Task.detached { FileLanding.given(for: urls) }.value)) }
        // One good file of each common kind, then the same endings empty and unreadable, so nothing here needs the test set.
        let good = [make("a.jpg", photo.jpegData(compressionQuality: 0.8)!), make("a.png", photo.pngData()!), make("a.pdf", SampleAssets.pdf()), make("a.wav", SampleAssets.tone(seconds: 1)), make("a.txt", Data("Dinner on Friday at 7:30 pm".utf8)), make("a.csv", Data("name,price\npens,4\n".utf8))] + [film].compactMap { $0 }
        for u in good { await add([u], u.lastPathComponent) }
        for e in ["jpg", "heic", "png", "gif", "pdf", "mp4", "mov", "avi", "mp3", "m4a", "docx", "xlsx", "pptx", "zip", "epub", "txt", "csv", "vcf", "ics", "eml", "xyz", ""] {
            await add([make("empty.\(e)", Data())], "empty \(e)"); await add([make("junk.\(e)", junk)], "junk \(e)")
        }
        await add([dir.appendingPathComponent("gone.pdf")], "missing"); await add([good[0], good[1]], "two photos"); await add([good[0], good[2]], "a photo and a PDF")
        for t in ["Hi Sam, are you coming on Saturday?", "https://example.com", "+1 212 555 0123", "1Z999AA10123456784", " "] { all.append(("words \(t.prefix(8))", Given.from(text: t))) }
        if let set = WhatIsItScoreTests.folder?.appendingPathComponent("files") { for u in (try? FileManager.default.contentsOfDirectory(at: set, includingPropertiesForKeys: nil)) ?? [] where u.lastPathComponent != "files.json" { await add([u], u.lastPathComponent) } }
        var opened = 0
        for (name, g) in all {
            guard let g else { continue }
            print("OPEN|\(name)")          // the last one printed is the one that closed the app
            let w = UIWindow(windowScene: scene); w.frame = CGRect(x: 0, y: 0, width: 393, height: 852)
            w.rootViewController = UIHostingController(rootView: GuideView(given: g, mine: []).environmentObject(StoreManager.shared).environmentObject(ThemeManager.shared)); w.isHidden = false
            w.layoutIfNeeded(); try await Task.sleep(for: .milliseconds(700)); opened += 1
            w.isHidden = true; w.rootViewController = nil
        }
        XCTAssertGreaterThan(opened, 50); print("SHOW|opened|\(opened) of \(all.count), most memory \(memory().most) MB")
    }

    /// Most memory the app has held so far, in MB, as iPhone counts it.
    private func memory() -> (now: Int, most: Int) {
        var i = task_vm_info_data_t(), n = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<integer_t>.size)
        _ = withUnsafeMutablePointer(to: &i) { p in p.withMemoryRebound(to: integer_t.self, capacity: Int(n)) { task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &n) } }
        return (Int(i.phys_footprint / 1_048_576), Int(i.ledger_phys_footprint_peak / 1_048_576))
    }

    /// A half-hour film and fifty photos at once: how much memory the looking takes, on top of what the app holds. The Share sheet has about 120 MB in all,
    /// and looks at one photo with the same code, so that is measured too.
    func testHowMuchMemoryLookingTakes() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("many-\(UUID().uuidString)"); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true); defer { try? FileManager.default.removeItem(at: dir) }
        // Twelve million dots, as a phone takes them.
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        let big = autoreleasepool { UIGraphicsImageRenderer(size: CGSize(width: 3024, height: 4032), format: f).jpegData(withCompressionQuality: 0.8) { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 3024, height: 4032))
            for i in 0..<60 { ("Item \(i)     \(i * 3).50" as NSString).draw(at: CGPoint(x: 200, y: 100 + i * 62), withAttributes: [.font: UIFont.systemFont(ofSize: 44)]) }
        } }
        let photos = (0..<50).map { dir.appendingPathComponent("photo\($0).jpg") }; for u in photos { try big.write(to: u) }
        func lookOnce(_ name: String, _ work: () async -> Void) async {
            let a = memory(); var most = a.now, done = false
            let watch = Task { @MainActor in while !done { most = max(most, memory().now); try? await Task.sleep(for: .milliseconds(20)) } }
            await work(); done = true; await watch.value; print("SHOW|memory \(name)|before \(a.now) MB, most \(most) MB, so \(most - a.now) MB")
        }
        @discardableResult func look(_ name: String, _ urls: [URL]) async -> WhatIsItEyes.Seen {
            let a = memory(); var most = a.now, done = false
            let watch = Task { @MainActor in while !done { most = max(most, memory().now); try? await Task.sleep(for: .milliseconds(20)) } }
            let t = Date(), g = await Task.detached { FileLanding.given(for: urls) }.value, s = await WhatIsItEyes.see(g); done = true; await watch.value
            print("SHOW|memory \(name)|before \(a.now) MB, most \(most) MB, so \(most - a.now) MB for the look|\(Int(Date().timeIntervalSince(t) * 1000)) ms|\(s.answer.subject?.rawValue ?? "-")")
            return s
        }
        await look("one photo", [photos[0]]); await look("one photo again", [photos[1]])
        await lookOnce("the Share sheet's look") { _ = await WhatIsItEyes.photo(Carried(v: { UIImage.downsampled(big, maxDimension: 2000) }), png: nil) }
        await lookOnce("opening fifty photos") { let g = await Task.detached { FileLanding.given(for: photos) }.value; print("SHOW|fifty|\(g.count) photos") }
        await look("fifty photos", photos)
        if let short = await SampleAssets.movie(seconds: 60, size: CGSize(width: 1280, height: 720), withSound: true) {
            // Thirty minutes: the same minute thirty times, copied without drawing it again.
            let mix = AVMutableComposition(), a = AVURLAsset(url: short), d = try await a.load(.duration)
            for _ in 0..<30 { try await mix.insertTimeRange(CMTimeRange(start: .zero, duration: d), of: a, at: mix.duration) }
            let out = dir.appendingPathComponent("long.mov"), s = try XCTUnwrap(AVAssetExportSession(asset: mix, presetName: AVAssetExportPresetPassthrough)); s.outputURL = out; s.outputFileType = .mov
            // 26 Dec: the film must really be made and really looked at, or the step proves nothing.
            let made = await ExportGuard.run(s); XCTAssertTrue(made, "the 30-minute film was made")
            if made {
                let mins = try await AVURLAsset(url: out).load(.duration).seconds / 60; print("SHOW|film|\(Int(mins)) minutes, \(((try? out.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0) / 1_000_000) MB")
                XCTAssertGreaterThan(mins, 29, "thirty minutes long")
                let seen = await look("30-minute film", [out])
                XCTAssertEqual(seen.answer.type, .video, "seen as a video"); XCTAssertGreaterThan(seen.seconds, 29 * 60, "its length was read")
            }
        }
        print("SHOW|memory|most ever \(memory().most) MB")
    }

    func testWhatAMessageHasInIt() {
        var cal = Calendar(identifier: .gregorian); cal.timeZone = .current
        let now = cal.date(from: DateComponents(year: 2026, month: 12, day: 24, hour: 12))!
        func f(_ t: String) -> FoundInWords { .of(t, now: now, calendar: cal) }
        let a = f("Hi Sam, are you coming on 16 January? Call me on +1 212 555 0123. It's at 350 Fifth Avenue, New York, NY 10118")
        XCTAssertNotNil(a.day); XCTAssertEqual(a.clock, .none, "no time is made up"); XCTAssertNotNil(a.phone); XCTAssertNotNil(a.address)
        XCTAssertEqual(f("Are you coming on Saturday? We're meeting at Luigi's at 7:30.").clock, .either(hour: 7, minute: 30), "morning or evening is asked")
        XCTAssertEqual(f("Dinner on Saturday at 7:30?").clock, .sure(hour: 19, minute: 30)); XCTAssertEqual(f("Breakfast on Saturday at 7:30?").clock, .sure(hour: 7, minute: 30))
        XCTAssertEqual(f("Saturday 7:30 pm at ours").clock, .sure(hour: 19, minute: 30)); XCTAssertEqual(f("Am Samstag um 19:30 Uhr").clock, .sure(hour: 19, minute: 30))
        XCTAssertEqual(FoundInWords.clock("Table 12, bill $7.30, 4 guests"), .none, "a price and a table are no time")
        XCTAssertEqual(FoundInWords.clock("am 3.10 um 9 Uhr"), .either(hour: 9, minute: 0)); XCTAssertEqual(FoundInWords.clock("10.50 € bis 3.10"), .none)
        XCTAssertNil(f("See you at 7:30").day, "a time alone names no day"); XCTAssertNil(f("That was on 3 March 2020").day, "a day gone by")
        XCTAssertEqual(f("Nothing to do here"), FoundInWords())
    }

    /// "Yes" to the restaurant bill: it's sure from then on, and splitting it is the job that lights up.
    func testYesMakesItSureAtOnce() {
        let eyes = GivenEyes(), g = Given(payload: photo, label: "A photo"); XCTAssertFalse(eyes.answer(g).sure)
        eyes.told = .restaurantBill; let a = eyes.answer(g)
        XCTAssertTrue(a.sure); XCTAssertEqual(PageJobs.list(a, photo).first?.id, "tool-billsplit")
    }
    func testAPileIsNamedOnlyByWhatWasCounted() {
        func t(_ n: Int, _ k: Int, _ reading: Bool, _ looked: Int, _ a: WhatIsIt.Answer? = nil, _ settled: Bool = true) -> String { PageJobs.together(n, receipts: k, reading: reading, looked: looked, answer: a, settled: settled) }
        XCTAssertEqual(t(5, 5, false, 5), "5 receipts"); XCTAssertEqual(t(5, 4, false, 5), "4 receipts, 1 other photo"); XCTAssertEqual(t(5, 1, false, 5), "1 receipt, 4 other photos")
        XCTAssertEqual(t(5, 3, true, 3), "5 photos", "not named before all are counted"); XCTAssertEqual(t(120, 28, false, 30), "28 receipts, 30 of 120 looked at")
        var menu = WhatIsIt.Answer(type: .photo); menu.subject = .menu; menu.sure = true
        XCTAssertEqual(t(5, 0, false, 5, menu), "These look like pages of a menu"); XCTAssertEqual(t(5, 0, false, 5, menu, false), "5 photos"); menu.marks = [.mixed]; XCTAssertEqual(t(5, 0, false, 5, menu), "5 photos")
    }
    func testLongNamesGetTheirOwnRow() {
        XCTAssertEqual(PageFont.rows([false, true, true, true, true, true]), [[0], [1, 2], [3, 4], [5]])
        XCTAssertEqual(PageFont.rows([true, false, true, true]), [[0, 2], [1], [3]]); XCTAssertEqual(PageFont.rows([false, false]), [[0], [1]])
    }
    /// Today's way of holding fifty photos (before 24 Dec), counted as it goes: every picture at 2048 pixels. Last on purpose: it may close the app.
    func testZFiftyPhotosAsBefore() async {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        let big = autoreleasepool { UIGraphicsImageRenderer(size: CGSize(width: 3024, height: 4032), format: f).jpegData(withCompressionQuality: 0.8) { c in UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 3024, height: 4032)); UIColor.red.setFill(); c.fill(CGRect(x: 300, y: 300, width: 900, height: 900)) } }
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("one-of-fifty.jpg"); try? big.write(to: u)
        for side in [900.0, 2048.0] {
            var held: [(UIImage?, Data?)] = []; let a = memory().now
            for n in 1...50 { held.append(await Task.detached { autoreleasepool { let d = side == 2048 ? try? Data(contentsOf: u) : try? Data(contentsOf: u, options: .mappedIfSafe); return (d.flatMap { UIImage.downsampled($0, maxDimension: side) }, d) } }.value); if n % 10 == 0 { print("SHOW|fifty at \(Int(side))|\(n) held|\(memory().now - a) MB more") } }
            held.removeAll()
        }
    }

    func testPagePictures() async throws {
        guard let dir = WhatIsItScoreTests.folder else { throw XCTSkip("no test set here") }
        let out = dir.appendingPathComponent("shots"); try FileManager.default.createDirectory(at: out, withIntermediateDirectories: true)
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene)
        func shoot(_ name: String, _ g: Given?, big: Bool = false, language: String? = nil) async throws {
            guard let g else { print("SHOW|\(name)|missing"); return }
            print("SHOW|\(name)|start"); let was = Localizer.chosen; if let language { Localizer.shared.use(language) }
            // A normal phone's width. The largest text is taken on a taller window, so the whole page can be judged in one picture.
            let w = UIWindow(windowScene: scene); w.frame = CGRect(x: 0, y: 0, width: 393, height: big ? 2400 : 852)
            if big { w.traitOverrides.preferredContentSizeCategory = .accessibilityExtraExtraExtraLarge }
            let page = GuideView(given: g, mine: []).environmentObject(StoreManager.shared).environmentObject(ThemeManager.shared).environment(\.dynamicTypeSize, big ? .accessibility5 : .large)
            let host = UIHostingController(rootView: page); w.rootViewController = host; w.isHidden = false; w.layoutIfNeeded()
            // The simulator's phone may be wider than this window; its own margins must not squeeze the page.
            let m = w.safeAreaInsets; host.additionalSafeAreaInsets = UIEdgeInsets(top: 0, left: -m.left, bottom: 0, right: -m.right)
            print("SHOW|\(name)|phone \(Int(scene.screen.bounds.width)) x \(Int(scene.screen.bounds.height)), margins \(m)")
            try await Task.sleep(for: .milliseconds(350)); if name == "bill", !big { try save(w, out.appendingPathComponent(name + "-first.jpg")) }
            try await Task.sleep(for: .seconds(name.contains("receipts") || name == "mixed" ? 75 : 14)); try save(w, out.appendingPathComponent(name + (big ? "-large" : "") + ".jpg"))
            print("SHOW|\(name)|done"); w.isHidden = true; w.rootViewController = nil; Localizer.shared.use(was)
        }
        func files(_ names: String...) async -> Given? { let u = names.map { dir.appendingPathComponent($0) }; return u.allSatisfy { FileManager.default.fileExists(atPath: $0.path) } ? await Task.detached { FileLanding.given(for: u) }.value : nil }
        // Does the careful reader work on this machine at all? If not, the pictures show the page before it knows.
        if let img = UIImage(contentsOfFile: dir.appendingPathComponent("bill1.jpg").path) { print("SHOW|reader|\(DocEngine.recognize(img).count) lines") }
        let contract = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842)).pdfData { c in
            for part in ["RESIDENTIAL LEASE AGREEMENT\n\nThis Lease Agreement is made on 1 March 2026 between Harbour Homes Ltd (\"Landlord\") and the tenant named below (\"Tenant\").\n\n1. Term. The lease runs for twelve months and renews automatically for a further year unless either party gives sixty days' written notice.\n\n2. Rent. The Tenant shall pay $1,450 on the first day of each month. A late fee of $75 applies after five days.\n\n3. Deposit. A deposit of $1,450 shall be held by the Landlord.", "4. Repairs. The Tenant shall keep the premises in good condition.\n\n5. Termination. Either party may terminate this agreement on a material breach.\n\n6. Governing law. This agreement is governed by the laws of the State of Ohio.\n\nIN WITNESS WHEREOF the parties have signed below.\n\nLandlord: ____________________\n\nTenant: ____________________"] {
                c.beginPage(); (part as NSString).draw(in: CGRect(x: 56, y: 64, width: 483, height: 720), withAttributes: [.font: UIFont.systemFont(ofSize: 13)])
            }
        }
        let lease = dir.appendingPathComponent("Lease.pdf"); try contract.write(to: lease)
        let message = "Hi Sam, are you coming on Saturday? We're meeting at Luigi's at 7:30. Let me know so I can book the table. Maria"
        let real = ((try? FileManager.default.contentsOfDirectory(at: dir.appendingPathComponent("receipts"), includingPropertiesForKeys: nil)) ?? []).filter { $0.pathExtension == "jpg" }.sorted { $0.path < $1.path }
        let film = await SampleAssets.movie(seconds: 185, size: CGSize(width: 320, height: 180), withSound: true); print("SHOW|film|\(film != nil)")
        PagePose.told = .restaurantBill; try await shoot("bill-yes", await files("bill1.jpg")); PagePose.told = nil
        PagePose.asksTime = true; try await shoot("message-time", Given.from(text: message)); PagePose.asksTime = false
        try await shoot("mixed", await files("rec1.jpg", "rec2.jpg", "menu1.jpg", "bill1.jpg", "rec3.jpg"))
        for big in [false, true] {
            try await shoot("bill", await files("bill1.jpg"), big: big); try await shoot("contract", await Task.detached { FileLanding.given(for: [lease]) }.value, big: big)
            try await shoot("receipts", await files("rec1.jpg", "rec2.jpg", "rec3.jpg", "bill1.jpg", "bill2.jpg"), big: big); try await shoot("message", Given.from(text: message), big: big)
            try await shoot("video", await Task.detached { film.map { FileLanding.given(for: [$0]) } }.value, big: big)
        }
        if real.count >= 5 { try await shoot("real-receipts", await Task.detached { FileLanding.given(for: Array(real.prefix(5))) }.value) }
        try await shoot("menu-de", await files("menu1.jpg"), language: "de"); try await shoot("form-ja", await files("form1.jpg"), language: "ja"); try await shoot("scam", await files("scam1.png"))
    }
    private func save(_ w: UIWindow, _ u: URL) throws {
        let f = UIGraphicsImageRendererFormat(); f.scale = 2; f.opaque = true
        let img = UIGraphicsImageRenderer(size: w.bounds.size, format: f).image { _ in w.drawHierarchy(in: w.bounds, afterScreenUpdates: true) }
        try XCTUnwrap(img.jpegData(compressionQuality: 0.8)).write(to: u)
    }
}

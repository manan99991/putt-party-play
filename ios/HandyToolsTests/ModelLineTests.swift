import XCTest
@testable import HandyTools

/// 26 Dec: Meeting Notes crashed on 1.2.71 and 1.2.72 (SIGNAL 5 from inside FoundationModels): the model was asked while
/// it was still answering. A fake model here counts how many questions are inside it at once; the answer must always be 1.
final class ModelLineTests: XCTestCase {

    /// Stands in for a LanguageModelSession: traps (fails the test) if asked while already answering, like Apple's does.
    final class FakeModel: @unchecked Sendable {
        private let lock = NSLock(); private var inside = 0
        private(set) var overlapped = false, answered = 0
        let seconds: Double, throwsError: Bool
        init(seconds: Double, throwsError: Bool = false) { self.seconds = seconds; self.throwsError = throwsError }
        struct Problem: Error {}
        func respond(_ s: String) async throws -> String {
            lock.lock(); inside += 1; if inside > 1 { overlapped = true }; lock.unlock()
            defer { lock.lock(); inside -= 1; answered += 1; lock.unlock() }
            // Not cancellable on purpose: the real model keeps going after its caller gives up.
            let end = Date().addingTimeInterval(seconds)
            while Date() < end { usleep(5_000) }
            if throwsError { throw Problem() }
            return "POINT: \(s.prefix(20))"
        }
    }

    func testManyAtOnceAreAskedOneAtATime() async {
        let line = ModelLine(), model = FakeModel(seconds: 0.05)
        await withTaskGroup(of: String?.self) { g in
            for i in 0..<12 { g.addTask { await line.ask(wait: 10, seconds: 5) { try? await model.respond("part \(i)") } } }
            var got = 0; for await r in g where r != nil { got += 1 }
            XCTAssertEqual(got, 12)
        }
        XCTAssertFalse(model.overlapped, "two questions were inside the model at once")
        XCTAssertEqual(line.peak, 1)
    }

    /// The case that crashed: part 1 runs out of time, part 2 starts while the model is still busy with part 1.
    func testATimedOutQuestionKeepsTheLine() async {
        let line = ModelLine(), model = FakeModel(seconds: 1.0)
        let t = Date()
        let first = await line.ask(seconds: 0.2) { try? await model.respond("part 1") }
        XCTAssertNil(first, "past its time the caller gets nil")
        XCTAssertLessThan(Date().timeIntervalSince(t), 0.6, "the caller waited for the model anyway")
        // Next question: the one in front is past its time, so this one isn't started on top — it gets nil at once.
        let second = await line.ask(seconds: 2) { try? await model.respond("part 2") }
        XCTAssertNil(second)
        XCTAssertFalse(model.overlapped)
        // Once the model has really finished, the line is free again.
        try? await Task.sleep(nanoseconds: 1_100_000_000)
        let third = await line.ask(seconds: 2) { try? await model.respond("part 3") }
        XCTAssertNotNil(third)
        XCTAssertFalse(model.overlapped)
    }

    /// Stop pressed mid-answer: the caller is free at once, the model is never cut off, and nothing starts on top of it.
    func testStopNeverCancelsTheModelMidAnswer() async {
        let line = ModelLine(), model = FakeModel(seconds: 0.8)
        let job = Task { await line.ask(seconds: 5) { try? await model.respond("long") } }
        try? await Task.sleep(nanoseconds: 100_000_000)
        job.cancel()
        let r = await job.value
        XCTAssertNil(r)
        XCTAssertTrue(line.isBusy, "the model is still answering; the line must stay taken")
        let next = await line.ask(seconds: 2) { try? await model.respond("next") }
        XCTAssertNil(next); XCTAssertFalse(model.overlapped)
        try? await Task.sleep(nanoseconds: 900_000_000)
        XCTAssertFalse(line.isBusy)
    }

    /// A model that throws (context window, guardrail, rate limit): the caller gets nil, the line is freed, nothing crashes.
    func testAThrowingModelFreesTheLine() async {
        let line = ModelLine(), bad = FakeModel(seconds: 0.02, throwsError: true)
        let r = await line.ask(seconds: 2) { try? await bad.respond("x") }
        XCTAssertNil(r); XCTAssertFalse(line.isBusy)
    }

    /// A model that never answers frees the line after `stuckAfter`, so the app's AI isn't off for good.
    func testAStuckModelIsLetGoInTheEnd() async {
        let line = ModelLine(stuckAfter: 0.5)
        _ = await line.ask(seconds: 0.1) { try? await Task.sleep(nanoseconds: 60_000_000_000); return 1 }
        try? await Task.sleep(nanoseconds: 600_000_000)
        let r = await line.ask(seconds: 1) { 2 }
        XCTAssertEqual(r, 2)
    }

    // MARK: long transcripts fit the model's memory

    func testAnHourLongTranscriptIsCutIntoPartsThatFit() {
        // About an hour of talk (~9,000 words) with no full stops at all, the way speech-to-text often gives it.
        let words = (0..<9_000).map { ["budget", "launch", "we", "should", "move", "the", "date", "Sarah", "will", "check"][$0 % 10] }
        let parts = MeetingDigest.chunks(words.joined(separator: " "))
        XCTAssertGreaterThan(parts.count, 9)
        for p in parts {
            XCTAssertTrue(ModelFit.fits(instructions: MeetingDigest.mapInstructions, prompt: p), "a part is over the model's memory: \(ModelFit.tokens(p)) tokens")
        }
        XCTAssertEqual(parts.joined(separator: " ").split(separator: " ").count, 9_000, "words were lost in the cutting")
    }

    func testChineseAndJapaneseWithoutSpacesAreCutToo() {
        let zh = String(repeating: "我们讨论了预算和发布日期", count: 900)    // ~10,800 characters, no spaces, no stops
        let ja = String(repeating: "来週までに資料を確認します", count: 700)
        for text in [zh, ja] {
            let parts = MeetingDigest.chunks(text)
            XCTAssertGreaterThan(parts.count, 3)
            XCTAssertTrue(parts.allSatisfy { ModelFit.fits(instructions: MeetingDigest.mapInstructions, prompt: $0) })
            XCTAssertEqual(parts.joined().count, text.count, "characters were lost")
        }
    }

    func testShortMeetingsStayOnePart() {
        XCTAssertEqual(MeetingDigest.chunks("We agreed on the budget. Sam will send the deck by Friday.").count, 1)
        XCTAssertEqual(MeetingDigest.chunks("").count, 0)
    }

    /// Without the model (the simulator), notes still come out: the built-in summary, never a crash.
    func testNotesAlwaysComeOutWithoutTheModel() async {
        let text = (0..<400).map { "Sam will send the budget deck by Friday number \($0)." }.joined(separator: " ")
        let ai = await MeetingDigest.onDevice(text) { _, _ in }
        let d = ai ?? MeetingDigest.builtIn(text)
        XCTAssertFalse(d.points.isEmpty && d.actions.isEmpty)
    }
}

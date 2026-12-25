import Foundation
import XCTest
@testable import Logic

/// The same pure checks the Mac runs for Beat Reel, Movie Trailer and Funny Moments.
final class ShowLogicTests: XCTestCase {
    func testTheShapeIsWholeBarsWithItsCardsAndHits() {
        let ps = Trailer.parts()
        XCTAssertEqual(ps.first?.start, 0)
        for (a, b) in zip(ps, ps.dropFirst()) { XCTAssertEqual(a.end, b.start, accuracy: 0.0001, "parts must follow on with no gap") }
        for p in ps { XCTAssertEqual((p.start / Trailer.bar).rounded(), p.start / Trailer.bar, accuracy: 0.0001, "\(p.kind) starts off a bar") }
        XCTAssertEqual(ps.last?.end ?? 0, 12 * Trailer.bar + Trailer.ringOut, accuracy: 0.001, "about half a minute")
        XCTAssertEqual(ps.filter { $0.kind == .card }.compactMap(\.line), [0, 1, 2], "three narrator cards, in order")
        XCTAssertEqual(ps.filter(\.isCard).map(\.kind), [.card, .card, .card, .title, .end])
        // Every card hits; every montage cut hits; the title is a hit.
        let hits = Trailer.hits(ps)
        for p in ps where p.isCard { XCTAssertTrue(hits.contains(p.start), "\(p.kind) at \(p.start) doesn't hit") }
        let montage = ps.first { $0.kind == .montage }!
        XCTAssertEqual(hits.filter { $0 >= montage.start && $0 < montage.end }.count, 8, "a hit on every montage beat")
        // Each spoken line starts inside its own card.
        let cues = Trailer.cues(ps)
        XCTAssertEqual(cues.map(\.line), [0, 1, 2, 3, 4])
        for c in cues { XCTAssertTrue(ps.contains { $0.isCard && c.at > $0.start && c.at < $0.end }, "line \(c.line) at \(c.at) isn't on a card") }
    }
    func testTheCutsFillEveryMomentAndTheSlowShotsAreSlow() {
        let ps = Trailer.parts()
        let lengths = [6.0, 2.0, 11.0]
        let cuts = Trailer.cuts(ps, lengths: lengths)
        XCTAssertEqual(cuts.reduce(0) { $0 + $1.lasts }, ps.last!.end, accuracy: 0.01, "the cuts fill the trailer exactly")
        XCTAssertEqual(Set(cuts.filter { $0.length > 0.05 }.map(\.clip)), Set(0..<lengths.count), "every clip is used")
        for c in cuts { XCTAssertLessThanOrEqual(c.from + c.length, lengths[c.clip] + 0.001, "a cut runs past its clip's end") }
        // Walk the parts: cards are placeholders, slow shots use half as much clip (slow motion), the rest play as filmed.
        var i = 0
        for p in ps {
            if p.isCard { XCTAssertEqual(cuts[i].lasts, p.length, accuracy: 0.001); XCTAssertLessThan(cuts[i].length, 0.05); i += 1; continue }
            let n = Int((p.length / p.cut).rounded())
            for c in cuts[i..<i + n] {
                if p.kind == .slow, lengths[c.clip] >= c.lasts { XCTAssertEqual(c.length, c.lasts / 2, accuracy: 0.001, "slow motion runs at half speed") }
                if p.kind != .slow, lengths[c.clip] >= c.lasts { XCTAssertEqual(c.length, c.lasts, accuracy: 0.001) }
            }
            i += n
        }
        XCTAssertEqual(i, cuts.count)
        XCTAssertTrue(Trailer.cuts(ps, lengths: []).isEmpty)
    }
    func testCutsFollowAnyBeat() {
        for bpm in [60.0, 92, 128, 174] {
            let beat = 60 / bpm, p = BeatReel.plan(lengths: [5, 8, 2], beat: beat, beatsPerCut: BeatReel.perCut(beat: beat), seconds: 15); var at = 0.0
            XCTAssertGreaterThanOrEqual(p.cuts[0].lasts, 0.74)
            for c in p.cuts { XCTAssertEqual((at / beat).rounded(), at / beat, accuracy: 0.001); at += c.lasts }; XCTAssertEqual(at, p.total, accuracy: 0.01)
        }
        XCTAssertEqual(ReelShape.fitting([CGSize(width: 16, height: 9), CGSize(width: 16, height: 9), CGSize(width: 9, height: 16)]), .wide); XCTAssertEqual(ReelShape.fitting([]), .tall)
    }
    func testAnotherJokeGoesWhereItsLoudAndFree() {
        var loud = [Double](repeating: 0.02, count: 400); loud[100] = 0.9; loud[101] = 0.9; loud[300] = 0.6; loud[301] = 0.6
        XCTAssertEqual(try XCTUnwrap(FunnyMoment.another(loudness: loud, hop: 0.05, duration: 20, taken: [5])), 15, accuracy: 0.2)
        XCTAssertEqual(try XCTUnwrap(FunnyMoment.another(loudness: [], hop: 0.05, duration: 20, taken: [2])), 10.5, accuracy: 0.1)
        XCTAssertNil(FunnyMoment.another(loudness: loud, hop: 0.05, duration: 4, taken: [1, 2, 3]))
    }
    func testCardsFadeInGrowAndTheTitleFlashesHardest() {
        let a = Trailer.cardLook(dt: 0, length: 2.5, style: .line), b = Trailer.cardLook(dt: 1.2, length: 2.5, style: .line), c = Trailer.cardLook(dt: 2.49, length: 2.5, style: .line)
        XCTAssertEqual(a.alpha, 0, accuracy: 0.001); XCTAssertEqual(b.alpha, 1, accuracy: 0.001); XCTAssertLessThan(c.alpha, 0.1)
        XCTAssertGreaterThan(b.scale, a.scale)
        let hits = [0.0, 5.0], title = 5.0
        XCTAssertGreaterThan(Trailer.flash(5.01, hits: hits, title: title), Trailer.flash(0.01, hits: hits, title: title))
        XCTAssertEqual(Trailer.flash(0.5, hits: hits, title: title), 0)
    }
    func testThePlanCutsOnTheBeat() {
        for st in [(id: "upbeat", bpm: 118.0, n: 2), (id: "party", bpm: 126, n: 2), (id: "chill", bpm: 88, n: 4), (id: "epic", bpm: 96, n: 4)] {
            let lengths = [8.0, 3.5, 20.0, 6.0]
            let (cuts, total) = BeatReel.plan(lengths: lengths, beat: 60 / st.bpm, beatsPerCut: st.n)
            let beat = 60 / st.bpm, bar = beat * 4
            XCTAssertFalse(cuts.isEmpty, st.id)
            XCTAssertEqual((total / bar).rounded(), total / bar, accuracy: 0.001, "\(st.id): whole bars")
            XCTAssertEqual(cuts.reduce(0) { $0 + $1.lasts }, total, accuracy: 0.01, "\(st.id): the cuts fill the reel exactly")
            var at = 0.0
            for c in cuts {
                XCTAssertEqual((at / beat).rounded(), at / beat, accuracy: 0.001, "\(st.id): a cut at \(at) s is off the beat")
                XCTAssertGreaterThanOrEqual(c.from, 0); XCTAssertLessThanOrEqual(c.from + c.length, lengths[c.clip] + 0.001, "\(st.id): a cut runs past its clip's end")
                at += c.lasts
            }
            XCTAssertEqual(Set(cuts.map(\.clip)), Set(0..<lengths.count), "\(st.id): every clip is used")
            XCTAssertEqual(cuts.filter(\.slow).count, 1, "\(st.id): one slow-motion moment")
            // The long clip's turns come from different parts of it, in order.
            let longTurns = cuts.filter { $0.clip == 2 }.map(\.from)
            XCTAssertEqual(longTurns, longTurns.sorted()); XCTAssertEqual(Set(longTurns).count, longTurns.count)
        }
        XCTAssertEqual(BeatReel.plan(lengths: [10], beat: 60 / 118, beatsPerCut: 2, seconds: 30).total, 30, accuracy: 60 / 118 * 4)
        XCTAssertTrue(BeatReel.plan(lengths: [], beat: 0.5, beatsPerCut: 2).cuts.isEmpty)
    }
    func testTheMomentIsTheLaughAndTheLooksArriveOnTime() {
        // A clip that's quiet except for a burst at 6 s: that's the moment.
        var loud = [Double](repeating: 0.02, count: 200)
        for i in 118...124 { loud[i] = 0.4 }
        XCTAssertEqual(FunnyMoment.moment(loudness: loud, hop: 0.05, duration: 10, kind: "scratch"), 6.0, accuracy: 0.2)
        XCTAssertEqual(FunnyMoment.moment(loudness: [], hop: 0.05, duration: 10, kind: "boing"), 6.0, accuracy: 0.01, "no sound: 60% in")
        XCTAssertEqual(FunnyMoment.moment(loudness: loud, hop: 0.05, duration: 10, kind: "rimshot"), 9.95, accuracy: 0.01, "ba-dum-tss is at the end")
        // Before the moment nothing happens.
        XCTAssertEqual(FunnyMoment.look("scratch", dt: -0.5, freeze: 2.6), FunnyMoment.Look())
        // The record scratch: a flash, then grey and the words, pushing in.
        let s = FunnyMoment.look("scratch", dt: 0.05, freeze: 2.6), s2 = FunnyMoment.look("scratch", dt: 1.5, freeze: 2.6)
        XCTAssertGreaterThan(s.flash, 0); XCTAssertGreaterThan(s2.grey, 0.8); XCTAssertEqual(s2.words, 1, accuracy: 0.01); XCTAssertGreaterThan(s2.zoom, 1)
        XCTAssertEqual(FunnyMoment.look("scratch", dt: 3, freeze: 2.6), FunnyMoment.Look(), "after the freeze it's back to normal")
        // The dramatic zoom steps in with each note.
        XCTAssertLessThan(FunnyMoment.look("dramatic", dt: 0.2, freeze: 0).zoom, FunnyMoment.look("dramatic", dt: 0.7, freeze: 0).zoom)
        XCTAssertLessThan(FunnyMoment.look("dramatic", dt: 0.7, freeze: 0).zoom, FunnyMoment.look("dramatic", dt: 1.2, freeze: 0).zoom)
        // Horns shake; a boing squashes.
        XCTAssertNotEqual(FunnyMoment.look("horn", dt: 0.3, freeze: 0).dx, 0)
        XCTAssertNotEqual(FunnyMoment.look("boing", dt: 0.05, freeze: 0).squash, 1)
    }
    func testJokeTimes() {
        let jokes = [FunnyMoment.Joke(kind: "scratch", at: 2, words: "Oh no"), FunnyMoment.Joke(kind: "boing", at: 3.7), FunnyMoment.Joke(kind: "crickets", at: 5.5)]
        let t = FunnyMoment.times(jokes, start: 0, end: 8); XCTAssertEqual(t.at[0], 2, accuracy: 0.001); XCTAssertEqual(t.at[1], 6.3, accuracy: 0.001); XCTAssertEqual(t.at[2], 8.1, accuracy: 0.001); XCTAssertEqual(t.total, 13, accuracy: 0.001)
        let end = FunnyMoment.times([FunnyMoment.Joke(kind: "rimshot", at: 7.9)], start: 0, end: 8); XCTAssertEqual(end.total, 7.9 + FunnyMoment.kind("rimshot").freeze, accuracy: 0.001)
    }
}

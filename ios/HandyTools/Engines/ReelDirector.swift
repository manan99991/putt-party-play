import Foundation
import CoreGraphics

/// The reel's editor (25 Dec rebuild): what the clips hold (ReelAnalyzer) and where the music's beats and drop fall
/// become an edit — which moment of which clip goes where, cut exactly on the beat, the best moments on the drop, how
/// each shot moves and how it hands over to the next. Pure numbers, so it is tested on any machine and the same
/// request always makes the same edit (a "Shuffle" gives another `take`).
enum ReelDirector {
    /// One look at a clip: how sharp, bright and lively it is, the faces in it (0…1, top-left origin, upright) and how
    /// loud its own sound is there.
    struct Look: Equatable, Sendable {
        var t: Double
        var sharp: Double = 0.5
        var bright: Double = 0.5
        var motion: Double = 0.2
        var shake: Double = 0
        var faces: [CGRect] = []
        var smile: Double = 0
        var loud: Double = 0
        /// Where the detail is (0…1, top-left), for shots with no face: the crop goes there, not onto a blank wall.
        var interest: CGPoint?
    }
    /// A clip as the director sees it. Photos are clips too (`photo`), with one long look.
    struct Clip: Equatable, Sendable {
        var length: Double
        /// Upright size, so faces can be kept in the frame when it is reshaped.
        var size: CGSize
        var looks: [Look]
        var photo = false
        var fps: Double = 30
    }
    /// The music's beats (seconds, steady), which are the first of a bar, how loud each beat is (0…1) and where the
    /// drop is (seconds), if there is one.
    struct Beats: Equatable, Sendable {
        var times: [Double]
        var downbeatPhase = 0
        var energy: [Double] = []
        var drop: Double?
        var period: Double { times.count > 1 ? times[1] - times[0] : 0.5 }

        /// An even grid: `period` seconds apart from `phase`, for `seconds`, the drop at the second bar.
        static func steady(period: Double, phase: Double = 0, seconds: Double) -> Beats {
            let p = max(0.2, period)
            let times = Array(stride(from: max(0, phase), through: seconds + p * 8, by: p))
            return Beats(times: times, downbeatPhase: 0, energy: times.indices.map { $0 < 4 ? 0.55 : 0.85 }, drop: times.count > 4 ? times[4] : nil)
        }
    }
    /// A piece of one shot played at one speed: `source` seconds of clip fill `lasts` seconds of reel.
    struct Piece: Equatable, Sendable { var source: Double; var lasts: Double }

    struct Shot: Equatable, Sendable {
        var clip: Int
        /// Where in the clip it starts.
        var from: Double
        /// Where in the reel it starts, and for how long (both exact, on beats).
        var start: Double
        var duration: Double
        var pieces: [Piece]
        var transition: ReelTransition
        /// The two-shot transition's length (centred on `start`); 0 for single-shot ones.
        var overlap: Double
        var motion: ReelMotion
        /// The middle of what matters (faces), 0…1 of the upright clip, and the box all faces fit in (nil: none).
        var focus: CGPoint
        var faces: CGRect?
        var hero: Bool
        var freezeAt: Double?
        var end: Double { start + duration }
        var sourceLength: Double { pieces.reduce(0) { $0 + $1.source } }
        var slow: Bool { pieces.contains { $0.lasts > $0.source * 1.3 } }
    }

    struct Plan: Equatable, Sendable {
        var shots: [Shot]
        /// When the music ends (the last shot carries on ringing a little past the last beat).
        var total: Double
        var beats: [Double]
        var drop: Double?
        var titleSpan: ClosedRange<Double>?
        var endSpan: ClosedRange<Double>
        var fps: Int
    }

    // MARK: scoring moments

    /// How good a moment is to show: faces and smiles, sharp and lively, loud (laughter, cheers); dark, blurry and
    /// shaky moments are pushed far down.
    static func score(_ l: Look) -> Double {
        var s = 0.35 * l.sharp + 0.25 * min(1, l.motion * 2.2) - 0.25 * max(0, l.motion - 0.7)
        if !l.faces.isEmpty {
            let biggest = l.faces.map { $0.width * $0.height }.max() ?? 0
            s += 0.35 + 0.4 * min(1, Double(biggest) * 12)
        }
        s += 0.35 * l.smile + 0.25 * l.loud
        if l.bright < 0.13 { s -= 2.2 } else if l.bright < 0.22 { s -= 0.3 }
        if l.bright > 0.93 { s -= 0.4 }
        if l.sharp < 0.12 { s -= 1.6 } else if l.sharp < 0.22 { s -= 0.2 }
        s -= 0.6 * max(0, l.shake - 0.45)
        return s
    }

    /// The average score of `clip` from `from` for `length` seconds.
    static func windowScore(_ clip: Clip, from: Double, length: Double) -> Double {
        let inside = clip.looks.filter { $0.t >= from - 0.13 && $0.t <= from + length + 0.13 }
        guard !inside.isEmpty else { return clip.looks.isEmpty ? 0.3 : score(nearest(clip, from + length / 2)) }
        let scores = inside.map(score)
        // The best moment counts a bit extra, the worst pulls down hard: one dark or blurry second spoils a shot, and showing
        // a good moment again is better than showing a black or smeared one.
        return 0.5 * scores.reduce(0, +) / Double(scores.count) + 0.2 * (scores.max() ?? 0) + 0.3 * (scores.min() ?? 0)
    }
    static func nearest(_ clip: Clip, _ t: Double) -> Look {
        clip.looks.min { abs($0.t - t) < abs($1.t - t) } ?? Look(t: t)
    }
    /// The middle of the faces seen in a stretch, and the box they all fit in.
    static func focus(_ clip: Clip, from: Double, length: Double) -> (CGPoint, CGRect?) {
        let faces = clip.looks.filter { $0.t >= from - 0.3 && $0.t <= from + length + 0.3 }.flatMap(\.faces)
        guard !faces.isEmpty else {
            let pts = clip.looks.filter { $0.t >= from - 0.3 && $0.t <= from + length + 0.3 }.compactMap(\.interest)
            guard !pts.isEmpty else { return (CGPoint(x: 0.5, y: 0.45), nil) }
            return (CGPoint(x: pts.map(\.x).reduce(0, +) / CGFloat(pts.count), y: pts.map(\.y).reduce(0, +) / CGFloat(pts.count)), nil)
        }
        let box = faces.dropFirst().reduce(faces[0]) { $0.union($1) }
        // Lean a little to the biggest face (the person the clip is about).
        let big = faces.max { $0.width * $0.height < $1.width * $1.height } ?? box
        return (CGPoint(x: 0.6 * big.midX + 0.4 * box.midX, y: 0.6 * big.midY + 0.4 * box.midY), box)
    }

    // MARK: the edit

    /// How long, in beats, each shot lasts: the style's pace, quicker where the music is loud and toward the end for
    /// styles that build, and always whole beats, so every cut lands on one.
    static func slots(style: ReelStyle, beats: Beats, total: Double, clips: Int) -> [(beat: Int, count: Int)] {
        let n = beats.times.firstIndex { $0 >= total - 0.001 } ?? beats.times.count
        var out: [(Int, Int)] = []
        var b = 0
        let dropBeat = beats.drop.flatMap { d in beats.times.firstIndex { abs($0 - d) < 0.02 } }
        while b < n {
            var c = style.beatsPerShot
            let e = beats.energy.indices.contains(b) ? beats.energy[b] : 0.7
            if e < 0.5 { c *= 2 }                                   // a quiet intro: longer looks
            if style.speedsUp && Double(b) > Double(n) * 0.6 { c = max(1, c / 2) }
            if let d = dropBeat {
                // A shot never runs across the drop: the drop always starts a shot.
                if b < d && b + c > d { c = d - b }
                // The drop shot (the hero) lasts a little longer so it can be savoured.
                if b == d { c = max(c, 4) }
            }
            // Fewer clips than shots in a short reel is fine (moments repeat from other parts); but a single photo
            // shouldn't flicker: at least 2 beats.
            if clips == 1 { c = max(c, 2) }
            c = max(1, min(c, n - b))
            out.append((b, c)); b += c
        }
        return out
    }

    /// The whole edit. `seconds`: wanted length (nil: from what was given). `take`: 0 for the best edit, 1, 2… for others.
    static func plan(clips: [Clip], style: ReelStyle, beats: Beats, seconds: Double?, take: Int = 0, title: Bool = false) -> Plan? {
        let usable = clips.indices.filter { clips[$0].length > 0.15 }
        guard !usable.isEmpty, beats.times.count > 2 else { return nil }
        let p = beats.period, bar = p * 4
        let given = usable.reduce(0.0) { $0 + (clips[$1].photo ? 2.5 : min(clips[$1].length, 20)) }
        let want = seconds ?? min(45, max(10, given * 0.75))
        let bars = max(2, Int((want / bar).rounded()))
        let first = beats.times[0]
        let total = min(beats.times.last ?? 0, first + Double(bars) * bar)
        let sl = slots(style: style, beats: beats, total: total, clips: usable.count)
        guard !sl.isEmpty else { return nil }
        let dropTime = beats.drop.flatMap { d in d < total - p ? d : nil }

        // Which slot matters most: the drop, then the loudest downbeats, then the rest; the first shot (opening) too.
        func importance(_ i: Int) -> Double {
            let s = sl[i], t = beats.times[s.beat]
            var v = beats.energy.indices.contains(s.beat) ? beats.energy[s.beat] : 0.6
            if let d = dropTime, abs(t - d) < 0.02 { v += 2 }
            if (s.beat - beats.downbeatPhase) % 4 == 0 { v += 0.2 }
            if i == 0 { v += 0.6 }
            return v
        }
        let order = sl.indices.sorted { importance($0) > importance($1) || (importance($0) == importance($1) && $0 < $1) }
        var used: [Int: [ClosedRange<Double>]] = [:]
        var picks = [Int: (clip: Int, from: Double, pieces: [Piece], hero: Bool, freeze: Double?)]()
        var rng = SeededRandom(seed: UInt64(1000 + take * 7919))
        var useCount = [Int: Int]()

        for i in order {
            let s = sl[i]
            let start = beats.times[s.beat], end = beats.times[min(beats.times.count - 1, s.beat + s.count)]
            let lasts = end - start
            let hero = dropTime.map { abs(start - $0) < 0.02 } ?? false
            // Speed: slow motion on the hero for styles that have it; a fast-then-slow ramp on some others.
            var pieces: [Piece]
            var freeze: Double?
            if hero && style.slowOnDrop {
                pieces = [Piece(source: lasts * 0.3, lasts: lasts * 0.3), Piece(source: lasts * 0.35, lasts: lasts * 0.7)]
            } else if style.ramps && lasts >= p * 1.9 && (i + take) % 3 == 1 {
                pieces = [Piece(source: lasts * 0.5 * 1.8, lasts: lasts * 0.5), Piece(source: lasts * 0.5 * 0.6, lasts: lasts * 0.5)]
            } else {
                pieces = [Piece(source: lasts, lasts: lasts)]
            }
            if style.freezeOnHit && hero {
                // The moment frozen for the last third, with a shake (the picture is held; the clip doesn't move on).
                let keep = lasts * 0.67
                pieces = [Piece(source: keep * 0.6, lasts: keep), Piece(source: 1.0 / 30, lasts: lasts - keep)]
                freeze = start + keep
            }
            let need = pieces.reduce(0) { $0 + $1.source }

            // The best stretch anywhere that isn't used yet; clips that have had fewer turns lean ahead, and the
            // shot next to this one shouldn't be the same clip when there's a choice.
            var best: (score: Double, clip: Int, from: Double)?
            for c in usable {
                let clip = clips[c]
                let len = clip.length
                let fits = min(need, len)
                let stepCount = max(1, Int(((len - fits) / 0.25).rounded(.down)))
                for k in 0...stepCount {
                    let from = clip.photo ? 0 : min(len - fits, Double(k) * 0.25)
                    let range = from...(from + fits)
                    let overlapsUsed = used[c]?.contains { $0.overlaps(range) } ?? false
                    var sc = windowScore(clip, from: from, length: fits)
                    if overlapsUsed { sc -= clip.photo ? 0.15 : 1.4 }
                    sc -= 0.35 * Double(useCount[c] ?? 0)
                    // Never the same clip back to back when another clip can go there.
                    for nb in [i - 1, i + 1] where picks[nb]?.clip == c && usable.count > 1 { sc -= 0.5 }
                    // Stretching a short clip into slow motion beyond what it has: a little less good.
                    if fits < need - 0.01 { sc -= 0.15 }
                    sc += rng.next(0, take == 0 ? 0.02 : 0.35)
                    if best.map({ sc > $0.score }) ?? true { best = (sc, c, from) }
                    if clip.photo { break }
                }
            }
            guard let b = best else { continue }
            let len = clips[b.clip].length
            if need > len {
                // Not enough clip: the whole piece is spread over the time (slower), never past the clip's end.
                let k = len / need
                pieces = pieces.map { Piece(source: $0.source * k, lasts: $0.lasts) }
            }
            used[b.clip, default: []].append(b.from...(b.from + min(need, len)))
            useCount[b.clip, default: 0] += 1
            picks[i] = (b.clip, b.from, pieces, hero, freeze)
        }

        // Within one clip, its non-hero turns go in the order they were filmed (a story, not a jumble).
        for c in usable {
            let mine = sl.indices.filter { picks[$0]?.clip == c && picks[$0]?.hero == false }
            let froms = mine.compactMap { picks[$0]?.from }.sorted()
            let need = mine.compactMap { picks[$0]?.pieces.reduce(0) { $0 + $1.source } }
            // Only swap when every piece still fits where it goes.
            let ok = zip(froms, mine).allSatisfy { from, i in from + (picks[i]?.pieces.reduce(0) { $0 + $1.source } ?? 0) <= clips[c].length + 0.001 }
            if ok && need.count == froms.count { for (i, f) in zip(mine, froms) { picks[i]?.from = f } }
        }

        var shots: [Shot] = []
        for (i, s) in sl.enumerated() {
            guard let pk = picks[i] else { continue }
            let start = beats.times[s.beat], end = beats.times[min(beats.times.count - 1, s.beat + s.count)]
            let tr: ReelTransition = i == 0 ? .cut : pk.hero ? style.transitions[0] : style.transitions[(i + take) % style.transitions.count]
            let srcLen = pk.pieces.reduce(0) { $0 + $1.source }
            let (f, box) = focus(clips[pk.clip], from: pk.from, length: srcLen)
            shots.append(Shot(clip: pk.clip, from: pk.from, start: start, duration: end - start, pieces: pk.pieces, transition: tr, overlap: 0,
                              motion: style.motion, focus: f, faces: box, hero: pk.hero, freezeAt: pk.freeze))
        }
        guard !shots.isEmpty else { return nil }
        // Two-shot transitions: centred on the cut, never longer than 40% of either shot.
        for i in shots.indices.dropFirst() where shots[i].transition.overlaps {
            let l = min(style.transitionBeats * p, 0.4 * shots[i].duration, 0.4 * shots[i - 1].duration, 1.2)
            shots[i].overlap = max(0.12, l)
        }
        guard let reelEnd = shots.last?.end else { return nil }
        let ring = 1.4
        let fps = clips.contains { $0.fps >= 50 } || style.id == "sports" ? 60 : 30
        return Plan(shots: shots, total: reelEnd + ring, beats: beats.times.filter { $0 <= reelEnd + 0.001 }, drop: dropTime,
                    titleSpan: title ? (first + 0.25)...(first + min(3.2, max(1.6, bar * 0.9))) : nil,
                    endSpan: max(first, reelEnd - 0.6)...(reelEnd + ring), fps: fps)
    }

    // MARK: reframing

    /// The part of an upright clip (`source` big) shown in an `out`-shaped frame, `zoom` ≥ 1 times closer, centred
    /// as near `focus` (0…1) as the edges allow, and always holding the whole face box when it can. Never shows past
    /// the clip's edges, so there are never bars. In source pixels, top-left origin.
    static func crop(source: CGSize, out: CGSize, focus: CGPoint, faces: CGRect?, zoom: Double = 1) -> CGRect {
        guard source.width > 0, source.height > 0, out.width > 0, out.height > 0 else { return CGRect(origin: .zero, size: source) }
        let aspect = out.width / out.height
        // The largest out-shaped box inside the clip…
        var w = source.width, h = w / aspect
        if h > source.height { h = source.height; w = h * aspect }
        // …closer by `zoom`, but never so close that the faces are cut.
        var z = max(1, CGFloat(zoom))
        if let f = faces {
            let fw = f.width * source.width * 1.25, fh = f.height * source.height * 1.35
            let maxZ = min(w / max(1, fw), h / max(1, fh))
            z = max(1, min(z, maxZ))
        }
        w /= z; h /= z
        var cx = focus.x * source.width, cy = focus.y * source.height
        if let f = faces {
            // Keep the face box inside: pull the centre toward it as far as needed.
            let fx0 = f.minX * source.width, fx1 = f.maxX * source.width, fy0 = f.minY * source.height, fy1 = f.maxY * source.height
            if fx1 - fx0 <= w { cx = min(max(cx, fx1 - w / 2), fx0 + w / 2) } else { cx = (fx0 + fx1) / 2 }
            if fy1 - fy0 <= h {
                // Faces sit a little above the middle (head room, like a person framing a shot).
                let want = (fy0 + fy1) / 2 + h * 0.08
                cy = min(max(want, fy1 - h / 2 + h * 0.02), fy0 + h / 2)
            } else { cy = (fy0 + fy1) / 2 }
        }
        cx = min(max(cx, w / 2), source.width - w / 2)
        cy = min(max(cy, h / 2), source.height - h / 2)
        return CGRect(x: cx - w / 2, y: cy - h / 2, width: w, height: h)
    }

    /// How close a shot is `dt` seconds in (1 = the crop as planned): its motion, a bump on each beat for `.beat`,
    /// a landing for `.punch` transitions. Pure.
    static func zoom(_ s: Shot, at t: Double, beats: [Double]) -> Double {
        let dt = t - s.start, u = min(1, max(0, dt / max(0.1, s.duration)))
        var z = 1.0
        switch s.motion {
        case .push: z = 1.0 + 0.1 * u
        case .drift: z = 1.06
        case .handheld: z = 1.05
        case .beat:
            z = 1.03
            if let b = beats.last(where: { $0 <= t + 0.0005 }), t - b < 0.3 { z += 0.07 * exp(-(t - b) * 9) }
        case .still: z = 1.0
        }
        if s.transition == .punch, dt >= 0, dt < 0.35 { z += 0.16 * pow(1 - dt / 0.35, 2) }
        if s.hero && s.motion != .push { z += 0.05 * u }
        return z
    }

    /// The sideways and up-down nudge (in parts of the frame) for drifting, hand-held and the shake on a freeze.
    static func nudge(_ s: Shot, at t: Double) -> CGPoint {
        let dt = t - s.start
        var x = 0.0, y = 0.0
        switch s.motion {
        case .drift: x = 0.018 * (dt / max(0.1, s.duration) - 0.5) * 2
        case .handheld: x = 0.006 * sin(dt * 2.1 + Double(s.clip)); y = 0.005 * sin(dt * 1.7 + 1.3)
        default: break
        }
        if let f = s.freezeAt, t >= f, t - f < 0.45 {
            let k = exp(-(t - f) * 7)
            x += 0.022 * k * sin((t - f) * 70); y += 0.016 * k * cos((t - f) * 61)
        }
        return CGPoint(x: x, y: y)
    }
}

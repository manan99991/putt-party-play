import AVFoundation
import UIKit

/// The reel from start to finish (25 Dec rebuild): read the clips once, then for any style, song, shape and take make
/// the edit in a moment — to watch live as a preview, and to save once at full quality.
enum ReelMaker {
    /// Old style names (the four music moods) still open the nearest style.
    static func styleID(_ id: String) -> String {
        switch id { case "upbeat": return "travel"; case "chill": return "family"; case "epic": return "cinematic"; default: return id }
    }

    /// The music under an edit, and its beats.
    struct Music { let url: URL?; let beats: ReelDirector.Beats; let own: Bool }

    /// Beats for planning: Tenzy's music in the style, or the person's song (read for its loud and quiet parts).
    static func beats(style: ReelStyle, song: MusicTrack.Pick?, seconds: Double) async -> ReelDirector.Beats {
        guard let song else { return ReelAnalyzer.ownBeats(style, seconds: seconds) }
        guard let period = song.beat else { return .steady(period: 0.5, seconds: seconds) }
        let file = song.file
        let env = await Task.detached(priority: .userInitiated) { MusicTrack.envelope(file) }.value
        guard let env else { return .steady(period: period, seconds: seconds) }
        return ReelAnalyzer.songBeats(energy: env.energy, rate: MusicTrack.hopRate, period: period, start: song.start, seconds: seconds)
    }

    /// The sound file for a finished plan: Tenzy's music made to its exact bars (its last hit on the last cut), or the
    /// person's song from where it starts. nil only if their song couldn't be read (then there's no reel: it would be
    /// the wrong one).
    static func music(style: ReelStyle, song: MusicTrack.Pick?, plan: ReelDirector.Plan) async -> (ok: Bool, url: URL?) {
        let reelEnd = plan.shots.last?.end ?? plan.total
        if let song {
            let len = plan.total
            let f = await Task.detached(priority: .userInitiated) { MusicTrack.soundtrack(song, length: len) }.value
            return (f != nil, f)
        }
        let st = style
        let samples = await Task.detached(priority: .userInitiated) { Synth.track(st.music, seconds: reelEnd, bpm: st.bpm).samples }.value
        return (true, Synth.file(samples, name: "reel-\(st.id)-\(Int(reelEnd * 100))"))
    }

    /// An edit of `sources` ready to play and save.
    static func edit(_ sources: [ReelAnalyzer.Source], style: ReelStyle, song: MusicTrack.Pick?, seconds: Double?, shape: ReelShape,
                     take: Int, title: String?) async -> (built: ReelRenderer.Built, plan: ReelDirector.Plan)? {
        guard !sources.isEmpty else { BeatReel.problem("no clips could be read"); return nil }
        let given = sources.reduce(0.0) { $0 + ($1.facts.photo ? 2.5 : min($1.facts.length, 20)) }
        let want = seconds ?? min(45, max(10, given * 0.75))
        let beats = await beats(style: style, song: song, seconds: want + 8)
        let t = title?.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let plan = ReelDirector.plan(clips: sources.map(\.facts), style: style, beats: beats, seconds: want, take: take, title: !(t ?? "").isEmpty) else {
            BeatReel.problem("the edit couldn't be planned from \(sources.count) clips"); return nil
        }
        let m = await music(style: style, song: song, plan: plan)
        guard m.ok else { BeatReel.problem("the song couldn't be read — pick another or use Tenzy's music"); return nil }
        let end = (t ?? "").isEmpty ? endLine() : t
        guard let b = await ReelRenderer.build(plan: plan, sources: sources, style: style, size: shape.size, music: m.url, title: t, endText: end) else { return nil }
        return (b, plan)
    }

    /// The closing words when there's no title: the month and year it was made ("December 2026").
    static func endLine(_ d: Date = Date()) -> String {
        let f = DateFormatter(); f.setLocalizedDateFormatFromTemplate("MMMM yyyy"); return f.string(from: d)
    }
}

extension BeatReel {
    /// The reel from `sources` in one go (read, edit, save), for flows and tests. nil with the reason in `lastProblem`.
    static func make(_ sources: [URL], style styleID: String, seconds: Double? = nil, shape: ReelShape = .tall, song: MusicTrack.Pick? = nil,
                     title: String? = nil, take: Int = 0, progress: ((Double) -> Void)? = nil) async -> URL? {
        lastProblem = nil
        let read = await ReelAnalyzer.read(sources) { p in progress?(0.25 * p) }
        guard !read.sources.isEmpty else { problem("none of the \(sources.count) clips could be read"); return nil }
        let st = ReelStyle.style(ReelMaker.styleID(styleID))
        guard let e = await ReelMaker.edit(read.sources, style: st, song: song, seconds: seconds, shape: shape, take: take, title: title) else { return nil }
        progress?(0.3)
        return await ReelRenderer.export(e.built) { p in progress?(0.3 + 0.7 * p) }
    }
}

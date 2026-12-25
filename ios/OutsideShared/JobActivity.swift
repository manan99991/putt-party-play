import SwiftUI
import ActivityKit

// A long job on the Lock Screen and in the Dynamic Island (21 Dec): how far along it is while Tenzy isn't on screen.
// Shared by the app (which starts and updates it) and the widget extension (which shows it).

struct JobAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        /// 0…1, or nil when the job can't measure itself: then no bar is drawn, never a made-up one.
        var fraction: Double?
        /// "About 40s left", already in the app's language.
        var line: String
    }
    /// The job's name, in the app's language.
    var title: String
    /// Shown once iOS has paused Tenzy and the figures are old.
    var paused: String
    var startedAt: Date
}

struct JobLockView: View {
    let title: String
    let paused: String
    let state: JobAttributes.ContentState
    let stale: Bool

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: stale ? "pause.circle.fill" : "gearshape.2.fill")
                .font(.system(size: 24, weight: .bold)).foregroundStyle(stale ? Color.orange : Color.cyan)
                .frame(width: 44, height: 44).background(.white.opacity(0.12), in: Circle())
            VStack(alignment: .leading, spacing: 5) {
                Text(title).font(.headline).foregroundStyle(.white).lineLimit(1)
                if let f = state.fraction { JobBar(fraction: f, tint: stale ? .orange : .cyan) }
                Text(stale ? paused : state.line)
                    .font(.caption).foregroundStyle(.white.opacity(0.8)).lineLimit(2)
            }
            if let f = state.fraction {
                Text("\(Int(f * 100))%")
                    .font(.system(size: 22, weight: .bold, design: .rounded)).monospacedDigit().foregroundStyle(.white)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
    }
}

/// Drawn by hand so it is the same in the widget and in the picture the tests measure.
struct JobBar: View {
    let fraction: Double
    let tint: Color
    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.2))
                Capsule().fill(tint).frame(width: g.size.width * min(max(fraction, 0), 1))
            }
        }
        .frame(height: 6)
    }
}

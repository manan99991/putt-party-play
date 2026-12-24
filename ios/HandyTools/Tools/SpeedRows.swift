import SwiftUI
import AVKit

/// The speeds, all in sight: a row to go faster, a row to go slower, and a box for any other number. The new length is under them before anything
/// is made. The same on every page that changes a speed, and on Android. (24 Dec, Manan: "2x, 3x, 4x, 5x and 10x faster too and the same with slower")
struct SpeedRows: View {
    @Binding var rate: Double
    /// How long it is now, when there's a clip already.
    var seconds: Double? = nil
    /// Pictures a second in the clip; nil when it isn't known yet, or it's only sound.
    var fps: Double? = nil
    /// The fastest there is: sound can't be squeezed as far as a video.
    var most = Respeed.most
    var video = true
    @State private var own = ""
    @State private var ownSlower = false
    @FocusState private var typing: Bool
    @Environment(\.dynamicTypeSize) private var textSize

    static let steps: [Double] = [1.5, 2, 3, 4, 5, 10]
    static func same(_ a: Double, _ b: Double) -> Bool { a > 0 && b > 0 && abs(log(a / b)) < 0.004 }
    static func number(_ n: Double) -> String { n.formatted(.number.precision(.fractionLength(0...2))) }
    /// "3× slower", "1.5× faster".
    static func words(_ r: Double) -> String { same(r, 1) ? L("Normal speed") : "\(number(r > 1 ? r : 1 / r))× \(L(r > 1 ? "faster" : "slower"))" }
    /// A number typed for the box: a comma counts as a point, and what can't be made is brought to the nearest that can.
    static func typed(_ s: String, slower: Bool, most: Double) -> Double? {
        guard let v = Double(s.replacingOccurrences(of: ",", with: ".").trimmingCharacters(in: CharacterSet(charactersIn: " x×"))), v > 0 else { return nil }
        return min(most, max(Respeed.least, slower ? 1 / v : v))
    }

    private func row(_ title: String, _ slower: Bool) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(L(title)).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: textSize >= .xxLarge ? 3 : 6), spacing: 6) {
                ForEach(Self.steps, id: \.self) { n in
                    let r = slower ? 1 / n : n, on = Self.same(rate, r)
                    Button { typing = false; own = ""; rate = r } label: {
                        Text("\(Self.number(n))×").font(HandyFont.caption.weight(.semibold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.8)
                            .frame(maxWidth: .infinity, minHeight: 44).foregroundStyle(on ? HandyColor.onAccent : HandyColor.textPrimary)
                            .background(on ? HandyColor.accent : HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.small, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: HandyRadius.small, style: .continuous).stroke(on ? HandyColor.accent : HandyColor.border, lineWidth: 1))
                    }.buttonStyle(.plain).accessibilityLabel(Self.words(r)).accessibilityAddTraits(on ? .isSelected : [])
                        .accessibilityIdentifier("speed-\(slower ? "slower" : "faster")-\(ChainPlanner.text(n))")
                }
            }
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            row("Faster", false)
            row("Slower", true)
            VStack(alignment: .leading, spacing: 4) {
                Text(L("Your own number")).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: HandySpacing.s8) {
                    TextField("7", text: $own).keyboardType(.decimalPad).focused($typing).textFieldStyle(.handy).frame(width: 90).accessibilityLabel(L("Your own number")).accessibilityIdentifier("speed-own")
                    HChip(text: "× faster", selected: !own.isEmpty && !ownSlower) { ownSlower = false; take() }.accessibilityIdentifier("speed-own-faster")
                    HChip(text: "× slower", selected: !own.isEmpty && ownSlower) { ownSlower = true; take() }.accessibilityIdentifier("speed-own-slower")
                }
            }
            Text(seconds.map { "\(Self.words(rate)) · \(VideoFacts.clock($0)) → \(VideoFacts.clock($0 / rate))" } ?? Self.words(rate)).font(HandyFont.bodyStrong).monospacedDigit()
                .fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("speed-length")
            if let n = note { Text(n).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("speed-note") }
        }
        .onChange(of: own) { take() }
        .onAppear { if !Self.steps.contains(where: { Self.same($0, rate) || Self.same(1 / $0, rate) }), !Self.same(rate, 1) { ownSlower = rate < 1; own = Self.number(rate < 1 ? 1 / rate : rate) } }
    }

    private func take() { if let r = Self.typed(own, slower: ownSlower, most: most) { rate = r } }
    private var note: String? {
        if !own.isEmpty, let v = Double(own.replacingOccurrences(of: ",", with: ".")), ownSlower ? v > 1 / Respeed.least : v > most { return String(format: L("From 10× slower to %@× faster."), Self.number(most)) }
        guard video else { return nil }
        if rate > Respeed.soundMost { return L("At this speed the clip plays without sound.") }
        if let fps { return Respeed.choppy(fps: fps, rate: rate) ? String(format: L("This will look choppy: %d pictures a second are left. A clip filmed in slow motion stays smooth."), max(1, Int((fps * rate).rounded()))) : nil }
        return rate < 0.6 ? L("Clips filmed in slow motion stay smooth. A normal one looks choppy this slow.") : nil
    }
}

/// A video waiting for its speed: the choices, the new length, and nothing made until the button.
struct SpeedStart: View {
    let url: URL
    @State var rate: Double
    let use: (Double) -> Void
    @State private var facts: Respeed.Facts?
    @State private var player: AVPlayer?
    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            Label(L("How fast should it play?"), systemImage: "gauge.with.dots.needle.67percent").font(HandyFont.bodyStrong)
            if let player { VideoPlayer(player: player).frame(height: 200).clipShape(RoundedRectangle(cornerRadius: 12)) }
            SpeedRows(rate: $rate, seconds: facts?.seconds, fps: facts?.fps)
            Button { player?.pause(); use(rate) } label: { Label(L("Change speed"), systemImage: "checkmark").frame(maxWidth: .infinity) }.primaryButton().disabled(SpeedRows.same(rate, 1)).accessibilityIdentifier("speed-use")
        }
        .cardStyle(padding: HandySpacing.s12)
        .task { facts = await Respeed.facts(url); player = await AVPlayer.loaded(url) }
        .onDisappear { player?.pause() }
    }
}

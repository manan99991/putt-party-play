import SwiftUI

/// The page-kind designs (13 Dec): before a tool's first run, the empty space shows what the answer looks like — a
/// dimmed glass card marked "Example" with a made-up result, so the page explains itself on open and never sits on a
/// big empty void. It disappears the moment a real result (or a remembered last one) takes its place.
struct ExampleCard<Content: View>: View {
    /// Test id for the card (e.g. "parksign-example").
    let id: String
    var tint: Color? = nil
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L("Example").uppercased()).font(.system(size: 11, weight: .bold)).tracking(0.8)
                .foregroundStyle(HandyColor.accent)
                .padding(.horizontal, 8).padding(.vertical, 3)
                .background(HandyColor.accent.opacity(0.14), in: Capsule())
            content()
        }
        .padding(HandySpacing.s16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .glass(radius: 22, tint: tint)
        .opacity(0.78)
        .allowsHitTesting(false)
        // Read as one "Example" element: its made-up words must never be mistaken for a real answer (by VoiceOver, or
        // by a test waiting for the real result's words).
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(L("Example"))
        .accessibilityIdentifier(id)
    }
}

/// One row of an example answer: a small icon, a label, and a value on the right — on one line.
struct ExampleRow: View {
    var icon: String? = nil
    var tint: Color = HandyColor.textSecondary
    let label: String
    var value: String = ""
    var body: some View {
        HStack(spacing: 8) {
            if let icon { Image(systemName: icon).font(.system(size: 14, weight: .semibold)).foregroundStyle(tint).frame(width: 20) }
            Text(L(label)).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.8)
            Spacer(minLength: 6)
            if !value.isEmpty {
                Text(value).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
            }
        }
    }
}

extension View {
    /// Exactly one lime action per state: the main way in is lime until a result brings its own main action, then it
    /// steps back to an outlined pill.
    @ViewBuilder func mainButton(_ main: Bool) -> some View {
        if main { primaryButton() } else { secondaryButton() }
    }
}

/** Compact glass pill for the secondary small actions inside a card (40pt), so a card never adds a second lime. */
struct GlassCompactButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(HandyColor.textPrimary)
            .lineLimit(1)
            .padding(.horizontal, HandySpacing.s12)
            .frame(minHeight: HandySpacing.compactButtonHeight)
            .background(Look.aurora ? Color(hex: 0x1A1650).opacity(configuration.isPressed ? 0.95 : 0.72) : HandyColor.surface.opacity(configuration.isPressed ? 0.95 : 0.85), in: Capsule())
            .overlay(Capsule().strokeBorder(Look.aurora ? AnyShapeStyle(LinearGradient(colors: [Look.violet, Look.blue], startPoint: .leading, endPoint: .trailing)) : AnyShapeStyle(HandyColor.border), lineWidth: 1.2))
            .contentShape(Capsule())
            .scaleEffect(configuration.isPressed ? HandyMotion.pressScale : 1)
    }
}

extension View {
    func glassCompactButton() -> some View { buttonStyle(GlassCompactButtonStyle()) }
}

extension View {
    /// Kind F's big text box (13 Dec designs): a glass panel with a lime edge while you type or talk. The Pro themes keep
    /// their surface and hairline.
    @ViewBuilder func glassBox(active: Bool = false, radius: CGFloat = 18) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        if Look.aurora {
            self.background { GlassPanel(radius: radius) }
                .overlay(shape.strokeBorder(active ? HandyColor.accent : .clear, lineWidth: 1.5))
        } else {
            self.background(HandyColor.surface, in: shape)
                .overlay(shape.stroke(active ? HandyColor.accent : HandyColor.border, lineWidth: 1))
        }
    }
}

/// The round mic that sits inside a kind F text box (bottom-right), lime while it listens.
struct MicInBox: View {
    let listening: Bool
    var id: String? = nil
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: listening ? "stop.fill" : "mic.fill").font(.system(size: 17, weight: .semibold))
                .foregroundStyle(listening ? HandyColor.onAccent : HandyColor.textPrimary)
                .frame(width: 42, height: 42)
                .background { if listening { Circle().fill(HandyColor.accent) } else if Look.aurora { GlassPanel(radius: 21) } else { Circle().fill(HandyColor.surfaceRaised) } }
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .padding(8)
        .accessibilityLabel(L(listening ? "Stop" : "Talk"))
        .accessibilityIdentifier(id ?? "box-mic")
    }
}

/// Kind G's On card line: when the set-once thing next runs ("Next run · Tomorrow 7:00 AM"), so the person can see it's set.
struct NextRunLine: View {
    let date: Date
    var body: some View {
        let cal = Calendar.current
        let day = cal.isDateInToday(date) ? L("Today") : cal.isDateInTomorrow(date) ? L("Tomorrow") : date.formatted(.dateTime.weekday(.wide))
        Label(L("Next run") + " · " + day + " " + date.formatted(date: .omitted, time: .shortened), systemImage: "clock")
            .font(HandyFont.caption).foregroundStyle(HandyColor.accent).lineLimit(1).minimumScaleFactor(0.8)
            .accessibilityIdentifier("next-run")
    }
    /// The next time the clock reads hour:minute (today if still ahead, else tomorrow).
    static func next(hour: Int, minute: Int, from now: Date = Date()) -> Date {
        let cal = Calendar.current
        let today = cal.date(bySettingHour: hour, minute: minute, second: 0, of: now) ?? now
        return today > now ? today : (cal.date(byAdding: .day, value: 1, to: today) ?? today)
    }
}

/// Kind C (video): under the Make button, the promise every long job keeps — it carries on if you leave the app, and
/// a notification says when it's done.
struct KeepsGoingNote: View {
    var body: some View {
        Label(L("Keeps going if you leave — you'll get a note when it's done"), systemImage: "bell.badge")
            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            .lineLimit(1).minimumScaleFactor(0.7)
            .frame(maxWidth: .infinity)
    }
}

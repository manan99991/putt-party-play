import SwiftUI

/// The top of every tool page: the tool's mark on its glowing tile, its name, one line on what it does and,
/// for a flow, the steps it runs as small chips — on a raised card washed in the tool's own colour, so each
/// page opens with a clear face instead of a bare title over buttons.
struct ToolHero<Mark: View>: View {
    let title: String
    let subtitle: String
    var tint: Color
    /// The steps a flow runs, in order (icon, name). Shown only when there are two or more.
    var steps: [(icon: String, title: String)] = []
    /// What good input looks like, shown as a soft line under the steps.
    var hint: String? = nil
    @ViewBuilder var mark: () -> Mark
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        if Look.aurora { centred } else { classic }
    }

    /// The page-kind designs' header (13 Dec): the tool's 3D art on the left, its name and one line beside it, on a
    /// glass card washed in the tool family's colour — compact, so the page's work fits on one screen under it.
    private var centred: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center, spacing: 14) {
                mark().frame(width: 64, height: 64)
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.nunito(size: 20, weight: .bold)).foregroundStyle(HandyColor.textPrimary)
                        .lineLimit(2).minimumScaleFactor(0.8).fixedSize(horizontal: false, vertical: true)
                    if !subtitle.isEmpty {
                        Text(subtitle).font(.nunito(size: 14)).foregroundStyle(HandyColor.textSecondary)
                            .lineLimit(3).minimumScaleFactor(0.9).fixedSize(horizontal: false, vertical: true)
                    }
                }
                Spacer(minLength: 0)
            }
            if steps.count > 1 {
                HandyFlow(spacing: 6, lineSpacing: 6) {
                    ForEach(Array(steps.enumerated()), id: \.offset) { i, s in
                        HStack(spacing: 5) {
                            if i > 0 { Image(systemName: "arrow.right").font(.nunito(size: 9, weight: .bold)).foregroundStyle(HandyColor.textSecondary) }
                            Label(s.title, systemImage: s.icon).font(HandyFont.micro).foregroundStyle(HandyColor.textPrimary)
                                .labelStyle(.titleAndIcon)
                                .padding(.horizontal, 9).padding(.vertical, 5)
                                .background(tint.opacity(0.24), in: Capsule())
                        }
                    }
                }
                .padding(.top, 2)
            }
            if let hint {
                Label(L(hint), systemImage: "lightbulb.max").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.horizontal, HandySpacing.s16).padding(.vertical, 14)
        .frame(maxWidth: .infinity)
        .background { GlassPanel(radius: 26, tint: tint, hero: true) }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }

    private var classic: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(alignment: .center, spacing: 14) {
                mark()
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.nunito(size: 22, weight: .bold)).foregroundStyle(HandyColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                    if !subtitle.isEmpty {
                        Text(subtitle).font(.nunito(size: 15)).foregroundStyle(HandyColor.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                Spacer(minLength: 0)
            }
            if steps.count > 1 {
                HandyFlow(spacing: 6, lineSpacing: 6) {
                    ForEach(Array(steps.enumerated()), id: \.offset) { i, s in
                        HStack(spacing: 5) {
                            if i > 0 { Image(systemName: "arrow.right").font(.nunito(size: 9, weight: .bold)).foregroundStyle(HandyColor.textSecondary) }
                            Label(s.title, systemImage: s.icon).font(HandyFont.micro).foregroundStyle(HandyColor.textPrimary)
                                .labelStyle(.titleAndIcon)
                                .padding(.horizontal, 9).padding(.vertical, 5)
                                .background(tint.opacity(scheme == .dark ? 0.20 : 0.12), in: Capsule())
                        }
                    }
                }
            }
            if let hint {
                Label(L(hint), systemImage: "lightbulb.max").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(HandySpacing.s16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            ZStack {
                RoundedRectangle(cornerRadius: 22, style: .continuous).fill(HandyColor.surfaceRaised)
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .fill(LinearGradient(colors: [tint.opacity(scheme == .dark ? 0.26 : 0.14), tint.opacity(0.02)],
                                         startPoint: .topLeading, endPoint: .bottomTrailing))
            }
        }
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(tint.opacity(0.28), lineWidth: 1))
        .shadow(color: .black.opacity(scheme == .dark ? 0.32 : 0.08), radius: 14, x: 0, y: 6)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

/// While a tool works: one card, not a banner per button. A softly breathing mark in the tool's colour, what is
/// happening now, the real progress, a line on what waits, and Stop.
struct WorkingCard: View {
    var tint: Color
    var icon: String
    var value: Double?
    var label: String
    var note: String? = nil
    var stop: (() -> Void)? = nil
    @State private var breathe = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                ZStack {
                    Circle().fill(tint.opacity(0.16)).frame(width: 48, height: 48)
                        .scaleEffect(breathe ? 1.12 : 0.92).opacity(breathe ? 0.55 : 1)
                    Image(systemName: icon).font(.nunito(size: 20, weight: .semibold)).foregroundStyle(tint)
                }
                .frame(width: 52, height: 52)
                .animation(reduceMotion ? nil : .easeInOut(duration: 1.1).repeatForever(autoreverses: true), value: breathe)
                .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(L("Working on it")).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary)
                    if let note { SayText(note).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true) }
                }
                Spacer(minLength: 0)
            }
            ToolProgressBar(value: value, label: label)
            if let stop {
                Button(role: .cancel, action: stop) { Label(L("Stop"), systemImage: "stop.fill").frame(maxWidth: .infinity) }
                    .secondaryButton().accessibilityIdentifier("run-stop")
            }
        }
        .padding(HandySpacing.s16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .glass(radius: 22, tint: tint, hero: true)
        .accessibilityIdentifier("run-busy-note")
        .onAppear { breathe = true }
    }
}

/// A small label over a group of controls ("START WITH"), so a page reads in steps.
struct SectionLabel: View {
    let text: String
    var icon: String? = nil
    var body: some View {
        HStack(spacing: 6) {
            if let icon { Image(systemName: icon).font(.nunito(size: 11, weight: .bold)) }
            Text(L(text).uppercased()).font(.nunito(size: 12, weight: .semibold)).tracking(0.8)
        }
        .foregroundStyle(HandyColor.textSecondary)
        .accessibilityAddTraits(.isHeader)
    }
}

/// The line that sits on top of a finished result: it worked, and here it is.
struct ResultBanner: View {
    var title: String = "Your result"
    var body: some View {
        if Look.aurora {
            // The concepts' result head: a glowing lime tick and what was done, centred.
            VStack(spacing: 8) {
                Image(systemName: "checkmark").font(.nunito(size: 26, weight: .heavy)).foregroundStyle(HandyColor.accent)
                    .frame(width: 58, height: 58)
                    .overlay(Circle().stroke(HandyColor.accent, lineWidth: 3))
                    .shadow(color: HandyColor.accent.opacity(0.7), radius: 12)
                    .accessibilityHidden(true)
                Text(L(title)).font(.nunito(size: 24, weight: .bold)).foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
        } else { plain }
    }
    private var plain: some View {
        HStack(spacing: 10) {
            Image(systemName: "checkmark.circle.fill").font(.nunito(size: 22)).foregroundStyle(HandyColor.success).accessibilityHidden(true)
            Text(L(title)).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary)
            Spacer(minLength: 0)
        }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isHeader)
    }
}

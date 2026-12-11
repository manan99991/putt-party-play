import SwiftUI

/// Home's pieces in the new look (Manan, 4 Dec): soft pastel tiles for what you have, rich cards for today's jobs with a
/// picture on the right, and the quiet-helpers card. Same calm style as File options.

/// One "Start with what you have" tile: a pastel square, a white circle with the coloured icon, the word under it.
struct HaveTile: View {
    /// The file kind's picture ("photo", "pdf"…); its symbol when there is none.
    var kind = ""
    let title: String
    let icon: String
    let hex: UInt32
    var height: CGFloat = 92
    var body: some View {
        let tint = Color(hex: hex)
        VStack(spacing: 7) {
            Group {
                if let art = ToolArt.have(kind) {
                    Image(uiImage: art).resizable().scaledToFit().frame(width: 46, height: 46)
                } else {
                    Image(systemName: icon).font(.system(size: 19, weight: .semibold)).foregroundStyle(tint)
                        .frame(width: 44, height: 44).background(Color.white.opacity(0.92), in: Circle())
                        .shadow(color: tint.opacity(0.18), radius: 4, y: 2)
                }
            }
            .accessibilityHidden(true)
            Text(L(title)).font(.system(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                .lineLimit(1).minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, minHeight: height, maxHeight: height)
        .background(tint.opacity(0.13), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(tint.opacity(0.16), lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

/// A job card: coloured icon, the job, one plain line, and a small picture of it on the right.
struct TryCard: View {
    /// The tool it opens, for its illustrated picture.
    var id = ""
    let title: String
    let line: String
    let icon: String
    let art: String
    let badge: String
    let hex: UInt32
    var height: CGFloat = 88
    var body: some View {
        let tint = Color(hex: hex)
        HStack(spacing: HandySpacing.s12) {
            Image(systemName: icon).font(.system(size: 21, weight: .semibold)).foregroundStyle(tint)
                .frame(width: 50, height: 50).background(tint.opacity(0.15), in: RoundedRectangle(cornerRadius: 15, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text(L(title)).font(.system(size: 17, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(1).minimumScaleFactor(0.75)
                Text(L(line)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .lineLimit(2).fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            // The picture: the drawn story of the job; the symbol and its sign when there is no drawing yet.
            Group {
                if let pic = ToolArt.image(id) {
                    Image(uiImage: pic).resizable().scaledToFit().frame(width: 72, height: 72)
                } else {
                    ZStack(alignment: .bottomTrailing) {
                        Image(systemName: art).font(.system(size: 36, weight: .regular)).foregroundStyle(tint.opacity(0.75))
                            .frame(width: 62, height: 58)
                        Image(systemName: badge).font(.system(size: 15, weight: .bold)).foregroundStyle(.white)
                            .frame(width: 26, height: 26).background(tint, in: Circle())
                            .overlay(Circle().stroke(.white, lineWidth: 2))
                    }
                    .frame(width: 66, height: 62)
                    .background(Circle().fill(tint.opacity(0.10)).frame(width: 64, height: 64))
                }
            }
            .accessibilityHidden(true)
        }
        .padding(.horizontal, HandySpacing.s12).padding(.vertical, 10)
        .frame(maxWidth: .infinity, minHeight: height, alignment: .leading)
        .background {
            RoundedRectangle(cornerRadius: 20, style: .continuous).fill(HandyColor.surface)
                .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(LinearGradient(colors: [tint.opacity(0.12), tint.opacity(0.04)], startPoint: .leading, endPoint: .trailing)))
        }
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(tint.opacity(0.18), lineWidth: 1))
        .shadow(color: .black.opacity(0.05), radius: 8, y: 3)
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("\(L(title)). \(L(line))"))
        .accessibilityAddTraits(.isButton)
    }
}

/// "Working quietly for you": how many daily helpers are on, and the way in to set them.
struct QuietCard: View {
    let running: Int
    var body: some View {
        HStack(spacing: HandySpacing.s12) {
            Group {
                if let art = UIImage(named: "art-ui-automations") {
                    Image(uiImage: art).resizable().scaledToFit().frame(width: 50, height: 50)
                } else {
                    Image(systemName: "bolt.badge.clock.fill").font(.system(size: 19, weight: .semibold)).foregroundStyle(Color(hex: 0xF97316))
                        .frame(width: 46, height: 46).background(Color(hex: 0xF97316).opacity(0.14), in: Circle())
                }
            }
            .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(L("Working quietly for you")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(1).minimumScaleFactor(0.8)
                Text(L(running > 0 ? "Receipts, drives, backups — done each day" : "Set once — Tenzy does it every day"))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
            }
            Spacer(minLength: 0)
            Text(running > 0 ? "\(running) \(L("on"))" : L("Off")).font(.system(size: 12, weight: .bold))
                .foregroundStyle(running > 0 ? Color.white : HandyColor.textSecondary)
                .padding(.horizontal, 10).padding(.vertical, 5)
                .background(running > 0 ? Color(hex: 0xF97316) : HandyColor.border.opacity(0.6), in: Capsule())
            Image(systemName: "chevron.right").font(.system(size: 12, weight: .bold)).foregroundStyle(HandyColor.textSecondary)
        }
        .padding(.horizontal, HandySpacing.s12).padding(.vertical, 10)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("\(L("Working quietly for you")). \(running > 0 ? "\(running) \(L("on"))" : L("Off"))"))
        .accessibilityAddTraits(.isButton)
    }
}

/// Space FitSteps has left over under its content, for a view that can grow into it (Home's job grid).
private struct FitSlackKey: EnvironmentKey { static let defaultValue: CGFloat = 0 }
extension EnvironmentValues {
    var fitSlack: CGFloat {
        get { self[FitSlackKey.self] }
        set { self[FitSlackKey.self] = newValue }
    }
}

/// Home's jobs (11 Dec redesign): two columns of illustrated tiles. Any room left above the tab bar is shared out
/// between the rows, so a tall phone gets bigger pictures instead of an empty strip at the bottom.
struct MakeGrid: View {
    let picks: [HomeStarters.Starter]
    let rows: Int
    var base: CGFloat = 126
    var gap: CGFloat = 10
    @Environment(\.fitSlack) private var slack
    var body: some View {
        let extra = min(110, max(0, slack) / CGFloat(max(1, rows)))
        let h = base + extra
        VStack(spacing: gap) {
            ForEach(Array(stride(from: 0, to: picks.count, by: 2)), id: \.self) { i in
                HStack(spacing: gap) {
                    tile(picks[i], h)
                    if i + 1 < picks.count { tile(picks[i + 1], h) } else { Color.clear.frame(maxWidth: .infinity, minHeight: h, maxHeight: h) }
                }
            }
        }
    }
    private func tile(_ p: HomeStarters.Starter, _ h: CGFloat) -> some View {
        Button { NotificationCenter.default.post(name: .openTool, object: p.id, userInfo: ["from": "builder"]) } label: {
            MakeTile(id: p.id, title: p.title, line: p.line, icon: p.icon, hex: p.hex, height: h)
        }
        .buttonStyle(.plain).accessibilityIdentifier("try-\(p.id)")
    }
}

/// One job on Home: its drawn picture, what it does in a few words, and a line on what you get.
struct MakeTile: View {
    let id: String
    let title: String
    let line: String
    let icon: String
    let hex: UInt32
    var height: CGFloat = 126
    var body: some View {
        let tint = Color(hex: hex)
        let art = min(120, max(46, height - 80))
        VStack(alignment: .leading, spacing: 3) {
            HStack(alignment: .top, spacing: 0) {
                Group {
                    if let pic = ToolArt.image(id) {
                        Image(uiImage: pic).resizable().scaledToFit()
                    } else {
                        Image(systemName: icon).font(.system(size: art * 0.42, weight: .semibold)).foregroundStyle(tint)
                            .frame(width: art, height: art).background(tint.opacity(0.14), in: RoundedRectangle(cornerRadius: art * 0.28, style: .continuous))
                    }
                }
                .frame(width: art, height: art, alignment: .topLeading)
                Spacer(minLength: 0)
                Image(systemName: "arrow.up.right").font(.system(size: 11, weight: .bold)).foregroundStyle(tint)
                    .frame(width: 24, height: 24).background(tint.opacity(0.14), in: Circle())
            }
            .accessibilityHidden(true)
            Spacer(minLength: 0)
            Text(L(title)).font(.system(size: 15, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                .lineLimit(2).minimumScaleFactor(0.8).multilineTextAlignment(.leading)
            Text(L(line)).font(.system(size: 11.5, weight: .medium)).foregroundStyle(HandyColor.textSecondary)
                .lineLimit(1).minimumScaleFactor(0.8)
        }
        .padding(10)
        .frame(maxWidth: .infinity, minHeight: height, maxHeight: height, alignment: .topLeading)
        .background {
            RoundedRectangle(cornerRadius: 20, style: .continuous).fill(HandyColor.surface)
                .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(LinearGradient(colors: [tint.opacity(0.16), tint.opacity(0.03)], startPoint: .topLeading, endPoint: .bottomTrailing)))
        }
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(tint.opacity(0.2), lineWidth: 1))
        .shadow(color: .black.opacity(0.05), radius: 8, y: 3)
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("\(L(title)). \(L(line))"))
        .accessibilityAddTraits(.isButton)
    }
}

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

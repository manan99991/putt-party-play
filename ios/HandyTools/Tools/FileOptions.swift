import SwiftUI

/// The "file options" look (Manan, 4 Dec): the thing you hold on one clean card at the top — a picture of it, its name,
/// its size and type — then "What would you like to do?" as a calm list of rows, each a soft coloured icon, the job in a
/// few words, one plain line and a chevron. The first few rows show; the rest sit behind one "More options" button.
/// Used everywhere a file, photo, video or recording is handed to Tenzy, so it looks the same from every door.

/// The card for what you hold. Tapping it opens the whole thing (read, play, scroll) when [onOpen] is set.
struct HeldFileCard: View {
    var thumb: UIImage? = nil
    var symbol = "doc.fill"
    var tint = HandyColor.accent
    let title: String
    let meta: String
    /// "+3" over the picture when several were handed over.
    var extra = 0
    var plays = false
    var onOpen: (() -> Void)? = nil

    var body: some View {
        let card = HStack(spacing: HandySpacing.s16) {
            ZStack {
                if let thumb {
                    Image(uiImage: thumb).resizable().scaledToFill().frame(width: 84, height: 84).clipped().contentShape(Rectangle()).accessibilityHidden(true)
                } else {
                    tint.opacity(0.14)
                    Image(systemName: symbol).font(.nunito(size: 34, weight: .semibold)).foregroundStyle(tint).accessibilityHidden(true)
                }
                if plays {
                    Image(systemName: "play.fill").font(.nunito(size: 15, weight: .bold)).foregroundStyle(.white)
                        .frame(width: 32, height: 32).background(.black.opacity(0.45), in: Circle())
                }
                if extra > 0 {
                    Text("+\(extra)").font(HandyFont.micro.weight(.bold)).foregroundStyle(.white)
                        .padding(.horizontal, 6).padding(.vertical, 3).background(.black.opacity(0.6), in: Capsule())
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing).padding(5)
                }
            }
            .frame(width: 84, height: 84)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            VStack(alignment: .leading, spacing: 5) {
                Text(title).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(1).truncationMode(.middle).minimumScaleFactor(0.8)
                Text(meta).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .lineLimit(1).minimumScaleFactor(0.8)
            }
            Spacer(minLength: 0)
            if onOpen != nil {
                Image(systemName: plays ? "play.circle" : "eye").font(.nunito(size: 20, weight: .semibold)).foregroundStyle(HandyColor.accent)
                    .accessibilityHidden(true)
            }
        }
        .padding(HandySpacing.s12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(HandyColor.surface.opacity(0.75), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .contentShape(Rectangle())

        if let onOpen {
            Button(action: onOpen) { card }.buttonStyle(.plain)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text("\(title). \(meta)"))
                .accessibilityHint(L(plays ? "Plays it" : "Opens the whole thing"))
                .accessibilityAddTraits(.isButton)
        } else {
            card.accessibilityElement(children: .ignore).accessibilityLabel(Text("\(title). \(meta)"))
        }
    }
}

/// One thing you can do with it: a soft tile with a coloured icon (or a small preview of the result), the job, one line.
struct ActionRow: View {
    var icon = "wand.and.stars"
    var tint = HandyColor.accent
    var preview: UIImage? = nil
    /// The tool's illustrated picture, shown whole on the soft tile (preview wins when both are set).
    var art: UIImage? = nil
    let title: String
    let line: String
    /// Tenzy's best guess for this file: a small "Best match" note and an accent outline.
    var best: String? = nil
    /// The tool this row opens: a Pro one says so to someone on the free plan, before they tap it.
    var tool: String? = nil
    private var pro: Bool { tool.map(ProMark.shows) ?? false }

    var body: some View {
        HStack(spacing: HandySpacing.s16) {
            ZStack {
                if let preview {
                    Image(uiImage: preview).resizable().scaledToFill().frame(width: 52, height: 52).clipped().contentShape(Rectangle()).accessibilityHidden(true)
                } else if let art {
                    tint.opacity(0.10)
                    Image(uiImage: art).resizable().scaledToFit().padding(4).accessibilityHidden(true)
                } else {
                    tint.opacity(0.14)
                    Image(systemName: icon).font(.nunito(size: 23, weight: .semibold)).foregroundStyle(tint).accessibilityHidden(true)
                }
            }
            .frame(width: 52, height: 52)
            .clipShape(RoundedRectangle(cornerRadius: 15, style: .continuous))
            VStack(alignment: .leading, spacing: 3) {
                if let best {
                    Label(best, systemImage: "sparkles").font(HandyFont.micro.weight(.semibold)).foregroundStyle(HandyColor.accent)
                        .lineLimit(2).fixedSize(horizontal: false, vertical: true)
                }
                HStack(spacing: 6) {
                    Text(title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        .lineLimit(1).minimumScaleFactor(0.8)
                    if pro { ProMark() }
                }
                Text(line).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .lineLimit(1).minimumScaleFactor(0.8)
            }
            Spacer(minLength: 0)
            Image(systemName: "chevron.right").font(.nunito(size: 15, weight: .semibold)).foregroundStyle(HandyColor.textSecondary)
                .accessibilityHidden(true)
        }
        .padding(.horizontal, HandySpacing.s16).padding(.vertical, HandySpacing.s12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous)
            .stroke(best != nil ? HandyColor.accent.opacity(0.7) : .clear, lineWidth: 1.5))
        .shadow(color: .black.opacity(0.06), radius: 10, y: 3)
        .contentShape(Rectangle())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text([best, title, pro ? "Pro" : nil, line].compactMap { $0 }.joined(separator: ". ")))
        .accessibilityAddTraits(.isButton)
    }
}

/// The small lock and "Pro" beside a tool's name, the same as on its tile.
struct ProMark: View {
    @MainActor static func shows(_ tool: String) -> Bool { !StoreManager.shared.isPremium && !Launch.screenshots && (TOOLS.first { $0.id == tool }?.pro ?? false) }
    var body: some View {
        HStack(spacing: 2) { Image(systemName: "lock.fill").font(.nunito(size: 8, weight: .bold)); Text(verbatim: "Pro").font(.nunito(size: 10, weight: .semibold)).fixedSize() }
            .foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 3).background(.black.opacity(0.45), in: Capsule()).accessibilityHidden(true)
    }
}

/// The full-width "More options ⌄" button under the first rows.
struct MoreOptionsButton: View {
    var title = "More options"
    var id = "guide-more-options"
    let count: Int
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                Text("\(L(title)) (\(count))")
                Image(systemName: "chevron.down").font(.nunito(size: 14, weight: .bold))
            }
            .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.onAccent)
            .frame(maxWidth: .infinity).padding(.vertical, 16)
            .background(HandyColor.accent, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(id)
    }
}

enum HeldFacts {
    /// "2.4 MB · PDF", "4032 × 3024 · Photo", "12 words · Text" — what the card says under the name.
    static func meta(_ payload: ChainPayload, count: Int) -> String {
        if count > 1 { return L("Every step works on all of them") }
        switch payload {
        case .image(let i):
            let px = CGSize(width: i.size.width * i.scale, height: i.size.height * i.scale)
            return "\(Int(px.width)) × \(Int(px.height)) · \(L("Photo"))"
        case .file(let d, let ext): return "\(SizeTarget.format(d.count)) · \(ext.uppercased())"
        case .text(let t):
            let words = t.split(whereSeparator: { $0.isWhitespace || $0.isNewline }).count
            return "\(words) \(L(words == 1 ? "word" : "words")) · \(L("Text"))"
        case .video: return L("Video")
        }
    }

    /// The picture for a file with no thumbnail: a PDF, a recording, a document, some text.
    static func symbol(_ payload: ChainPayload) -> (String, Color) {
        switch payload.kind {
        case .pdf: return ("doc.richtext.fill", Color(hex: 0xE5484D))
        case .audio: return ("waveform", Color(hex: 0x8B5CF6))
        case .text: return ("text.alignleft", Color(hex: 0x3B82F6))
        case .video: return ("film.fill", Color(hex: 0x0EA5E9))
        default: return ("doc.fill", Color(hex: 0x64748B))
        }
    }
}

/// The illustrated pictures (4 Dec, soft 3D set): "art-<tool id>" for a tool or job, "have-<kind>" for a file type.
/// nil when a tool has no drawn picture yet, so callers fall back to its symbol.
enum ToolArt {
    static func image(_ id: String) -> UIImage? { UIImage(named: "art-\(id)") ?? UIImage(named: "tool_\(id)") }
    static func have(_ kind: String) -> UIImage? { UIImage(named: "have-\(kind)") }
}

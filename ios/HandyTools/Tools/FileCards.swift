import SwiftUI

/// Kind E (PDF and files, 13 Dec designs): the file you're working on, as one glass card — a thumbnail (or the file's
/// mark), its name, and "pages · size · type" — so the page always says which file it is acting on.
struct FileCard: View {
    let name: String
    /// Size in bytes (0 = not shown).
    var bytes: Int = 0
    var pages: Int? = nil
    var type: String = "PDF"
    var thumb: UIImage? = nil
    var icon: String = "doc.fill"

    var body: some View {
        HStack(spacing: 12) {
            Group {
                if let thumb {
                    Image(uiImage: thumb).resizable().scaledToFill()
                } else {
                    Image(systemName: icon).font(.system(size: 22, weight: .semibold)).foregroundStyle(HandyColor.accent)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .background(HandyColor.accent.opacity(0.12))
                }
            }
            .frame(width: 44, height: 56)
            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            VStack(alignment: .leading, spacing: 3) {
                Text(name).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1).truncationMode(.middle)
                Text(Self.detail(bytes: bytes, pages: pages, type: type)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
            }
            Spacer(minLength: 0)
        }
        .padding(HandySpacing.s12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .glass(radius: 18)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("file-card")
    }

    /// "12 pages · 1.4 MB · PDF" — only the parts that are known.
    static func detail(bytes: Int, pages: Int?, type: String) -> String {
        var parts: [String] = []
        if let pages { parts.append("\(pages) " + L(pages == 1 ? "page" : "pages")) }
        if bytes > 0 { parts.append(ByteCountFormatter.string(fromByteCount: Int64(bytes), countStyle: .file)) }
        if !type.isEmpty { parts.append(type) }
        return parts.joined(separator: " · ")
    }
}

/// One "What would you like to do?" row: an icon, a plain name, a chevron.
struct FileActionRow: View {
    let icon: String
    let title: String
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: icon).font(.system(size: 16, weight: .semibold)).foregroundStyle(HandyColor.accent).frame(width: 24)
            Text(L(title)).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.8)
            Spacer(minLength: 6)
            Image(systemName: "chevron.right").font(.system(size: 12, weight: .semibold)).foregroundStyle(HandyColor.textSecondary)
        }
        .padding(.horizontal, HandySpacing.s12).padding(.vertical, 11)
        .frame(maxWidth: .infinity, alignment: .leading)
        .glass(radius: 14)
    }
}

/// Before a file is picked: a made-up file card and what this tool will do with it, dimmed and marked "Example".
struct FileExampleCard: View {
    let id: String
    var name = "Lease agreement.pdf"
    var pages: Int? = 12
    var size = "1.4 MB"
    var type = "PDF"
    let rows: [(icon: String, title: String)]
    var body: some View {
        ExampleCard(id: id) {
            HStack(spacing: 12) {
                Image(systemName: "doc.text.fill").font(.system(size: 22, weight: .semibold)).foregroundStyle(HandyColor.accent)
                    .frame(width: 40, height: 50)
                    .background(HandyColor.accent.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    Text(L(name)).font(HandyFont.bodyStrong).lineLimit(1)
                    Text(([pages.map { "\($0) " + L($0 == 1 ? "page" : "pages") }, size, type] as [String?]).compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                }
            }
            Text(L("What would you like to do?")).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textSecondary)
            ForEach(Array(rows.enumerated()), id: \.offset) { _, r in FileActionRow(icon: r.icon, title: r.title) }
        }
    }
}

/// Kind D (audio): a still waveform — drawn from fixed bar heights, so it costs nothing to redraw.
struct WaveformStrip: View {
    var bars: [CGFloat] = [0.25, 0.5, 0.8, 0.45, 0.95, 0.6, 0.3, 0.7, 0.9, 0.5, 0.35, 0.75, 0.55, 0.85, 0.4, 0.65, 0.3, 0.8, 0.5, 0.95, 0.45, 0.6, 0.35, 0.7, 0.5, 0.25]
    var tint: Color = HandyColor.accent
    var body: some View {
        HStack(alignment: .center, spacing: 3) {
            ForEach(Array(bars.enumerated()), id: \.offset) { _, h in
                Capsule().fill(tint.opacity(0.85)).frame(maxWidth: .infinity).frame(height: max(4, 44 * h))
            }
        }
        .frame(height: 48)
        .accessibilityHidden(true)
    }
}

/// Before a recording is picked (kind D): a dimmed example — the waveform of a made-up clip and what comes out.
struct AudioExampleCard: View {
    let id: String
    var name = "Voice memo · 2:14"
    let rows: [(icon: String, title: String, value: String)]
    var body: some View {
        ExampleCard(id: id) {
            HStack(spacing: 8) {
                Image(systemName: "waveform").foregroundStyle(HandyColor.accent)
                Text(L(name)).font(HandyFont.bodyStrong).lineLimit(1)
            }
            WaveformStrip()
            ForEach(Array(rows.enumerated()), id: \.offset) { _, r in
                ExampleRow(icon: r.icon, tint: HandyColor.accent, label: r.title, value: L(r.value))
            }
        }
    }
}

/// Before photos are picked (kind B): a dimmed example of what the tool makes — coloured tiles laid out as the result,
/// and the looks it offers as chips (made up, drawn from shapes: no image work).
struct PhotoExampleCard: View {
    let id: String
    var tiles = 4
    var caption: String? = nil
    let looks: [String]
    private let colors: [UInt32] = [0xF59E0B, 0x3B82F6, 0xEC4899, 0x22C55E, 0x8B5CF6, 0x14B8A6]
    var body: some View {
        ExampleCard(id: id) {
            let cols = Array(repeating: GridItem(.flexible(), spacing: 6), count: tiles >= 4 ? 2 : tiles)
            LazyVGrid(columns: cols, spacing: 6) {
                ForEach(0..<tiles, id: \.self) { i in
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(LinearGradient(colors: [Color(hex: colors[i % colors.count]), Color(hex: colors[(i + 2) % colors.count]).opacity(0.7)], startPoint: .topLeading, endPoint: .bottomTrailing))
                        .frame(height: 56)
                }
            }
            if let caption { Text(L(caption)).font(HandyFont.bodyStrong).frame(maxWidth: .infinity).lineLimit(1) }
            HandyFlow(spacing: 6) {
                ForEach(Array(looks.enumerated()), id: \.offset) { i, l in
                    Text(L(l)).font(.system(size: 13, weight: .medium)).lineLimit(1)
                        .foregroundStyle(i == 0 ? HandyColor.onAccent : HandyColor.textPrimary)
                        .padding(.horizontal, 12).padding(.vertical, 6)
                        .background(i == 0 ? HandyColor.accent : HandyColor.surface.opacity(0.6), in: Capsule())
                }
            }
        }
    }
}

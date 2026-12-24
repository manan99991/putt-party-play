import SwiftUI

/// Meme Maker (4 Dec remake). Pick a photo; Tenzy writes three funny captions for what's in it (or type your own) and
/// shows the photo in six meme looks at once, so you pick the funniest, then save, copy into a chat or share.
struct MemeMakerView: View {
    @State private var photo: UIImage?
    @State private var top = ""
    @State private var bottom = ""
    @State private var ideas: [MemeWriter.Lines] = []
    @State private var writing = false
    @State private var previews: [String: UIImage] = [:]
    @State private var chosen = "classic"
    @State private var renderTask: Task<Void, Never>?
    @State private var files: [String: Data] = [:]          // each look as a file, made once off the main thread

    var body: some View {
        ToolPage(title: "Meme Maker", subtitle: "Funny captions written for your photo, in six meme looks.", working: writing) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if photo == nil {
                    VStack(spacing: HandySpacing.s12) {
                        Text("😂").font(.nunito(size: 52))
                        Text(L("Pick a photo. Tenzy writes the jokes and shows it as six kinds of meme.")).font(HandyFont.body)
                            .foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
                        SmartPhotoButton(kind: .photo, max: 1, picked: { if let i = $0.first { take(i) } }) {
                            Label(L("Choose a photo"), systemImage: "photo").frame(maxWidth: .infinity)
                        }.primaryButton()
                    }
                    .cardStyle(padding: HandySpacing.s16)
                } else {
                    editor
                }
            }
            .padding(.horizontal, HandySpacing.gutter).padding(.vertical, HandySpacing.s12)
        }
        .asksBeforeLeaving(!(top + bottom).isEmpty, change: top + bottom)
        .handoffEach("meme") { take($0) }
    }

    private var editor: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            if let big = previews[chosen] {
                Image(uiImage: big).resizable().scaledToFit().frame(maxHeight: 380).frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous)).opensFullSize(big)
            }
            // The six looks, side by side, each already with these words.
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                ForEach(MemeLayouts.looks) { l in
                    Button { chosen = l.id; HandyHaptics.light() } label: {
                        VStack(spacing: 4) {
                            Group {
                                if let p = previews[l.id] { Image(uiImage: p).resizable().scaledToFit() } else { HandyColor.surface }
                            }
                            .frame(height: 92).frame(maxWidth: .infinity)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(chosen == l.id ? HandyColor.accent : HandyColor.border, lineWidth: chosen == l.id ? 2 : 1))
                            Text(L(l.name)).font(HandyFont.micro).foregroundStyle(chosen == l.id ? HandyColor.accent : HandyColor.textSecondary).lineLimit(1)
                        }
                    }
                    .buttonStyle(.plain).accessibilityIdentifier("meme-look-\(l.id)")
                }
            }
            Button { write() } label: {
                Label(L(ideas.isEmpty ? "Write funny lines for me" : "New ideas"), systemImage: "sparkles").frame(maxWidth: .infinity)
            }.secondaryButton().disabled(writing).accessibilityIdentifier("meme-ideas")
            if writing { ToolProgressBar(label: "Thinking of something funny…", showsTime: false) }
            ForEach(ideas, id: \.self) { idea in
                Button { top = idea.top; bottom = idea.bottom } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(idea.top).font(HandyFont.caption.weight(.heavy))
                        Text(idea.bottom).font(HandyFont.caption.weight(.heavy)).foregroundStyle(HandyColor.accent)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading).padding(HandySpacing.s12)
                    .background(idea.top == top && idea.bottom == bottom ? HandyColor.accentSoft : HandyColor.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }.buttonStyle(.plain)
            }
            TextField(L("Top line"), text: $top).textFieldStyle(.handy).accessibilityIdentifier("meme-top")
            TextField(L("Bottom line"), text: $bottom).textFieldStyle(.handy).accessibilityIdentifier("meme-bottom")
            if let d = files[chosen] {
                KeepShare([.data(d, name: "Tenzy meme", ext: "jpg")], tool: "Meme Maker")
            }
            SmartPhotoButton(kind: .photo, max: 1, picked: { if let i = $0.first { take(i) } }) { Label(L("Choose a different photo"), systemImage: "photo") }
                .textButton().font(HandyFont.caption).frame(maxWidth: .infinity)
        }
        .onChange(of: top) { _, _ in rerender() }
        .onChange(of: bottom) { _, _ in rerender() }
    }

    private func take(_ img: UIImage) {
        photo = img.resized(maxDimension: 1400).normalizedUp(); ideas = []
        writing = false   // jokes still being written are for the last photo
        if top.isEmpty && bottom.isEmpty { top = L("WHEN SOMEONE SAYS"); bottom = L("“QUICK QUESTION”") }
        rerender()
        write()   // jokes written straight away, so the first look is already funny
    }

    private func write() {
        guard !writing else { return }
        writing = true
        let p = photo, wasTop = top, wasBottom = bottom
        Task {
            let got = await MemeWriter.suggest(for: p)
            await MainActor.run {
                guard photo === p else { return }     // a newer photo is up
                writing = false; ideas = got
                // Words typed while the ideas were being written stay; the ideas are there to tap.
                if let first = got.first, top == wasTop, bottom == wasBottom { top = first.top; bottom = first.bottom }
            }
        }
    }

    /// All six looks again with the current words (after a short pause while typing).
    private func rerender() {
        renderTask?.cancel()
        guard let p = photo else { return }
        let t = top, b = bottom
        renderTask = Task {
            try? await Task.sleep(nanoseconds: 250_000_000)
            if Task.isCancelled { return }
            let made: ([String: UIImage], [String: Data]) = await Task.detached(priority: .userInitiated) {
                var out: [String: UIImage] = [:]
                for l in MemeLayouts.looks { out[l.id] = MemeLayouts.render(p, top: t, bottom: b, look: l.id, width: 1080) }
                return (out, out.compactMapValues { $0.jpegData(compressionQuality: 0.92) })
            }.value
            if Task.isCancelled { return }
            await MainActor.run { previews = made.0; files = made.1 }
        }
    }
}

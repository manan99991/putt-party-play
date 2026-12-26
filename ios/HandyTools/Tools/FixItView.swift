import SwiftUI
import PhotosUI

/// Fix It: photograph the problem (or pick what it is) and get what it means, how urgent it is, and the steps.
struct FixItView: View {
    @State private var image: UIImage?
    @State private var pickerItem: PhotosPickerItem?
    @State private var showCamera = false
    @State private var busy = false
    @State private var kind: FixIt.Kind?
    @State private var read: FixIt.Read?
    @State private var open: FixIt.Answer?
    @State private var typedCode = ""
    @State private var brand = "Samsung"
    @ObservedObject private var kept = FixKept.shared

    private let cols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]

    var body: some View {
        ToolPage(title: "Fix It", subtitle: "Snap the problem. See what it means and how to fix it.", working: busy, holds: image != nil) {
            HowTo("fixit", [
                "Photograph the warning light, error code, router, stain or plant.",
                "See what it means and how urgent it is.",
                "Follow the steps, safest first.",
            ])
            HStack(spacing: HandySpacing.s8) {
                Button { showCamera = true } label: { Label(L("Photograph"), systemImage: "camera.fill").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("fixit-camera")
                LinePhotosPicker(selection: $pickerItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.secondaryButton()
            }
            if busy { HStack(spacing: HandySpacing.s8) { BusySpinner(); Text(L("Looking at the problem…")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) } }
            if let image {
                Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 200).frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
            }
            if let open { answerCard(open) }
            if let read, open == nil, !busy {
                if read.picked.isEmpty {
                    Text(L(read.kind == nil ? "I couldn't tell from the photo. What is it?" : "Which one is it?")).font(HandyFont.bodyStrong)
                } else if read.picked.count > 1 {
                    Text(L("It could be one of these:")).font(HandyFont.bodyStrong)
                    ForEach(read.picked) { a in row(a) }
                }
            }
            if open == nil {
                if let kind { list(kind) } else { tiles; before }
            } else {
                Button(L("Something else")) { withAnimation { open = nil; read = nil; image = nil; kind = nil } }.textButton().frame(maxWidth: .infinity)
            }
        }
        .sheet(isPresented: $showCamera) { CameraShot { img in showCamera = false; if let img { run(img) } }.ignoresSafeArea() }
        .onChange(of: pickerItem) { _, item in
            guard let item else { return }
            busy = true
            Task {
                let img = (await item.loadData()).flatMap(UIImage.init)
                pickerItem = nil
                if let img { run(img) } else { busy = false }
            }
        }
        .handoffEach("fixit") { run($0) }
    }

    /// Fixes begun or looked at before, to go on with.
    @ViewBuilder private var before: some View {
        if !kept.items.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Text(L("Looked at before")).font(HandyFont.bodyStrong)
                ForEach(kept.items.prefix(6)) { i in
                    Button { kept.open(i.answer); withAnimation { open = i.answer } } label: {
                        HStack(spacing: 10) {
                            Image(systemName: i.fixed ? "checkmark.circle.fill" : "wrench.adjustable.fill").foregroundStyle(i.fixed ? HandyColor.success : HandyColor.accent).frame(width: 30)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(L(i.answer.title)).font(HandyFont.body).multilineTextAlignment(.leading)
                                Text(i.fixed ? L("Fixed") : i.answer.steps.isEmpty ? i.at.formatted(date: .abbreviated, time: .omitted) : LF("%1$d of %2$d steps done", i.done.count, i.answer.steps.count)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                            }
                            Spacer(minLength: 0)
                        }.padding(10).frame(maxWidth: .infinity, minHeight: 44).cardStyle(padding: 0)
                    }.buttonStyle(.plain)
                }
            }
        }
    }

    private var tiles: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(L("Or pick what needs fixing")).font(HandyFont.bodyStrong)
            LazyVGrid(columns: cols, spacing: 8) {
                ForEach(FixIt.Kind.allCases) { k in
                    Button { withAnimation { kind = k } } label: {
                        HStack(spacing: 10) {
                            Image(systemName: k.icon).font(.nunito(size: 18, weight: .semibold)).foregroundStyle(.white)
                                .frame(width: 36, height: 36).background(RoundedRectangle(cornerRadius: 10).fill(Color(hex: k.hex)))
                            Text(L(k.title)).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textPrimary)
                                .multilineTextAlignment(.leading).lineLimit(2)
                            Spacer(minLength: 0)
                        }.padding(10).frame(maxWidth: .infinity, minHeight: 56).cardStyle(padding: 0)
                    }.buttonStyle(.plain).accessibilityIdentifier("fixit-kind-\(k.rawValue)")
                }
            }
        }
    }

    @ViewBuilder private func list(_ k: FixIt.Kind) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Label(L(k.title), systemImage: k.icon).font(HandyFont.bodyStrong)
                Spacer()
                Button(L("Change")) { withAnimation { kind = nil } }.textButton()
            }
            if k == .appliance {
                HandyFlow {
                    ForEach(FixIt.brands, id: \.self) { b in
                        Button { brand = b } label: {
                            Text(b).font(HandyFont.caption.weight(.semibold)).padding(.horizontal, 12).padding(.vertical, 8)
                                .background(Capsule().fill(brand == b ? HandyColor.accent : HandyColor.accent.opacity(0.12)))
                                .foregroundStyle(brand == b ? HandyColor.onAccent : HandyColor.textPrimary)
                        }.buttonStyle(.plain)
                    }
                }
                TextField(L("Type the code on the display, like 4C"), text: $typedCode)
                    .textInputAutocapitalization(.characters).autocorrectionDisabled()
                    .padding(10).background(RoundedRectangle(cornerRadius: HandyRadius.input).fill(HandyColor.accent.opacity(0.08)))
                let hits = FixIt.codes(in: brand + " " + typedCode).matches
                if !typedCode.trimmingCharacters(in: .whitespaces).isEmpty {
                    if hits.isEmpty {
                        Text(L("That code isn't in Tenzy's list yet. The maker's page has every code:")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        Link(destination: FixIt.searchURL("\(brand) \(typedCode) error code")) { Label(L("Search the maker's fix"), systemImage: "magnifyingglass") }.secondaryButton()
                    } else { ForEach(hits.map(\.answer)) { row($0) } }
                } else {
                    ForEach(FixIt.codes.filter { $0.brand == brand }.map(\.answer)) { row($0) }
                }
            } else {
                ForEach(FixIt.answers(k)) { row($0) }
            }
        }
    }

    private func row(_ a: FixIt.Answer) -> some View {
        Button { kept.open(a); withAnimation { open = a } } label: {
            HStack(spacing: 10) {
                Image(systemName: UIImage(systemName: a.icon) != nil ? a.icon : "exclamationmark.triangle.fill")
                    .font(.nunito(size: 17, weight: .semibold)).foregroundStyle(Color(hex: a.urgency.hex)).frame(width: 30)
                Text(L(a.title)).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.leading)
                Spacer(minLength: 4)
                Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
            }.padding(.vertical, 10).padding(.horizontal, 12).frame(maxWidth: .infinity, minHeight: 44).cardStyle(padding: 0)
        }.buttonStyle(.plain)
    }

    private func answerCard(_ a: FixIt.Answer) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: UIImage(systemName: a.icon) != nil ? a.icon : "exclamationmark.triangle.fill")
                    .font(.nunito(size: 26, weight: .semibold)).foregroundStyle(Color(hex: a.urgency.hex))
                VStack(alignment: .leading, spacing: 4) {
                    Text(L(a.title)).font(HandyFont.cardTitle)
                    Text(L(a.urgency.label)).font(HandyFont.caption.weight(.bold)).foregroundStyle(.white)
                        .padding(.horizontal, 8).padding(.vertical, 3).background(Capsule().fill(Color(hex: a.urgency.hex)))
                }
            }
            Text(L(a.meaning)).font(HandyFont.body).fixedSize(horizontal: false, vertical: true)
            if !a.steps.isEmpty {
                Text(L("What to do")).font(HandyFont.bodyStrong)
                ForEach(Array(a.steps.enumerated()), id: \.offset) { i, s in
                    let done = kept.item(a)?.done.contains(i) ?? false
                    Button { kept.tick(a, i); HandyHaptics.light() } label: {
                        HStack(alignment: .top, spacing: 8) {
                            Group { if done { Image(systemName: "checkmark") } else { Text("\(i + 1)") } }.font(HandyFont.caption.weight(.bold)).foregroundStyle(HandyColor.onAccent)
                                .frame(width: 22, height: 22).background(Circle().fill(done ? HandyColor.success : HandyColor.accent))
                            Text(L(s)).font(HandyFont.body).foregroundStyle(done ? HandyColor.textSecondary : HandyColor.textPrimary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 0)
                        }.contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityValue(L(done ? "Done" : "To do")).accessibilityIdentifier("fixit-step-\(i)")
                }
            }
            if !a.steps.isEmpty {
                HStack(spacing: HandySpacing.s8) {
                    Button { kept.fixed(a); HandyHaptics.success() } label: { Label(L(kept.item(a)?.fixed == true ? "Fixed" : "It's fixed"), systemImage: "checkmark.seal").frame(maxWidth: .infinity) }.primaryButton().disabled(kept.item(a)?.fixed == true)
                    ShareButton(item: ([L(a.title), L(a.meaning)] + a.steps.enumerated().map { "\($0 + 1). \(L($1))" }).joined(separator: "\n")) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                }
            }
            if a.guessed {
                Label(L("Apple Intelligence's best guess from your photo. Check the maker's manual too."), systemImage: "sparkles")
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
            Link(destination: FixIt.searchURL((read?.brand.map { $0 + " " } ?? "") + a.title)) {
                Label(L("Search for more"), systemImage: "magnifyingglass").frame(maxWidth: .infinity)
            }.secondaryButton()
        }
        .cardStyle()
        .accessibilityIdentifier("fixit-answer")
    }

    private func run(_ img: UIImage) {
        image = img; open = nil; read = nil; busy = true
        let hint = kind
        Task {
            let r = await FixIt.read(img, hint: hint)
            guard image === img else { return }
            read = r
            if r.kind != nil { kind = r.kind }
            if r.picked.count == 1 { kept.open(r.picked[0]); open = r.picked[0] }
            busy = false
        }
    }
}

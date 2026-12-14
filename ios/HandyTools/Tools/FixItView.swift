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

    private let cols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]

    var body: some View {
        ToolPage(title: "Fix It", subtitle: "Snap the problem. See what it means and how to fix it.", working: busy) {
            HowTo("fixit", [
                "Photograph the warning light, error code, router, stain or plant.",
                "See what it means and how urgent it is.",
                "Follow the steps, safest first.",
            ])
            // Ways in (kind A): the camera is the main way (lime); Photos and a file side by side under it.
            Button { showCamera = true } label: { Label(L("Photograph"), systemImage: "camera.fill").lineLimit(1).frame(maxWidth: .infinity) }
                .mainButton(open == nil).accessibilityIdentifier("fixit-camera")
            HStack(spacing: HandySpacing.s8) {
                PhotosPicker(selection: $pickerItem, matching: .images) { Label(L("From Photos"), systemImage: "photo.on.rectangle").lineLimit(1).frame(maxWidth: .infinity) }.secondaryButton()
                PictureIn(title: "Pick a photo", id: "fixit", camera: .scene, maxCount: 1, pickToo: false, cameraToo: false) { imgs in
                    if let img = imgs.first { run(img) }
                }
            }
            if image == nil && open == nil && read == nil && kind == nil && !busy { example }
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
                if let kind { list(kind) } else { tiles }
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
        .handoffPhotos("fixit") { imgs in if let img = imgs.first { run(img) } }
    }

    /// Before the first photo: what an answer looks like (made up, marked as an example).
    private var example: some View {
        ExampleCard(id: "fixit-example") {
            HStack(spacing: 10) {
                Image(systemName: "engine.combustion.fill").font(.system(size: 24, weight: .semibold)).foregroundStyle(Color(hex: 0xF59E0B))
                VStack(alignment: .leading, spacing: 3) {
                    Text(L("Check engine light")).font(HandyFont.cardTitle).lineLimit(1)
                    Text(L("Get it checked this week")).font(HandyFont.caption.weight(.bold)).foregroundStyle(.white).lineLimit(1)
                        .padding(.horizontal, 8).padding(.vertical, 3).background(Capsule().fill(Color(hex: 0xF59E0B)))
                }
            }
            ExampleRow(icon: "1.circle.fill", tint: HandyColor.accent, label: "Tighten the fuel cap")
            ExampleRow(icon: "2.circle.fill", tint: HandyColor.accent, label: "Have the code read at a garage")
        }
    }

    private var tiles: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(L("Or pick what needs fixing")).font(HandyFont.bodyStrong)
            LazyVGrid(columns: cols, spacing: 8) {
                ForEach(FixIt.Kind.allCases) { k in
                    Button { withAnimation { kind = k } } label: {
                        HStack(spacing: 10) {
                            Image(systemName: k.icon).font(.system(size: 18, weight: .semibold)).foregroundStyle(.white)
                                .frame(width: 36, height: 36).background(RoundedRectangle(cornerRadius: 10).fill(Color(hex: k.hex)))
                            Text(L(k.title)).font(HandyFont.caption.weight(.semibold)).foregroundStyle(HandyColor.textPrimary)
                                .multilineTextAlignment(.leading).lineLimit(1).minimumScaleFactor(0.7)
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
        Button { withAnimation { open = a } } label: {
            HStack(spacing: 10) {
                Image(systemName: UIImage(systemName: a.icon) != nil ? a.icon : "exclamationmark.triangle.fill")
                    .font(.system(size: 17, weight: .semibold)).foregroundStyle(Color(hex: a.urgency.hex)).frame(width: 30)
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
                    .font(.system(size: 26, weight: .semibold)).foregroundStyle(Color(hex: a.urgency.hex))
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
                    HStack(alignment: .top, spacing: 8) {
                        Text("\(i + 1)").font(HandyFont.caption.weight(.bold)).foregroundStyle(.white)
                            .frame(width: 22, height: 22).background(Circle().fill(HandyColor.accent))
                        Text(L(s)).font(HandyFont.body).fixedSize(horizontal: false, vertical: true)
                    }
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
            read = r
            if r.kind != nil { kind = r.kind }
            if r.picked.count == 1 { open = r.picked[0] }
            busy = false
        }
    }
}

import SwiftUI
import Vision
import PhotosUI
import UIKit

/// Studio — start from the job: a product photo ready for a listing, a profile picture, a dark or dull photo
/// fixed, a passport or ID photo, the subject cut out, or a smaller file / another format. Every result is shown
/// before → after with what changed, then saved to Photos or shared. On-device, free, no watermark.
struct StudioView: View {
    @EnvironmentObject var store: StoreManager

    private enum Job: Int, CaseIterable {
        case listing, profile, fix, passport, cutout, smaller
        var title: String { L(["Product photo for a listing", "Profile picture", "Fix a dark or dull photo", "Passport or ID photo", "Cut out the subject", "Smaller file or another format"][rawValue]) }
        var icon: String { ["bag.fill", "person.crop.circle.fill", "sun.max.fill", "person.text.rectangle.fill", "scissors", "arrow.down.right.and.arrow.up.left"][rawValue] }
        var line: String { L(["On pure white, centred, square — sized for Amazon, eBay, Etsy or Marketplace", "Your face centred for the round crop every app uses", "Brighter, clearer, sharper — see exactly what changed", "Measured to your country's rules, fixed, ready to print", "The background removed — see-through or a new colour", "Under a size limit, a pixel size, or JPG / PNG / HEIC"][rawValue]) }
    }
    /// One clear face in the photo (Vision, on the phone).
    private static func hasFace(_ img: UIImage) -> Bool {
        guard let cg = img.resized(maxDimension: 640).cgImage else { return false }
        let r = VNDetectFaceRectanglesRequest()
        try? VNImageRequestHandler(cgImage: cg, orientation: .up).look([r])
        return (r.results ?? []).contains { $0.boundingBox.width * $0.boundingBox.height > 0.01 }
    }
    private enum Output: KeptResult { case png(Data), jpg(Data), heic(Data)
        var keep: [KeepItem] { [.data(data, name: "Studio", ext: kind.lowercased())] }
        var data: Data { switch self { case .png(let d), .jpg(let d), .heic(let d): return d } }
        var kind: String { switch self { case .png: return "PNG"; case .jpg: return "JPG"; case .heic: return "HEIC" } }
    }

    @State private var pickedItem: PhotosPickerItem?
    @Kept("StudioView.original") private var original: UIImage?
    @Kept("StudioView.runTurn") private var runTurn = 0
    @Kept("StudioView.originalBytes") private var originalBytes = 0
    @Kept("StudioView.job") private var job: Job?
    @Kept("StudioView.preview") private var preview: UIImage?
    @Kept("StudioView.output") private var output: Output?
    @Kept("StudioView.changed") private var changed: [String] = []
    @Kept("StudioView.working") private var working = false
    @Kept("StudioView.errorText") private var errorText: String?
    @Kept("StudioView.saved") private var saved: Bool?

    // listing
    @Kept("StudioView.marketIdx") private var marketIdx = 0
    @Kept("StudioView.shadow") private var shadow = true
    // profile
    @Kept("StudioView.profileBG") private var profileBG: ImageStudio.ProfileBackground = .keep
    // fix
    @Kept("StudioView.enhanceUpscale") private var enhanceUpscale = false
    @Kept("StudioView.fixLook") private var fixLook: ImageStudio.Look = .natural
    // cut out
    @Kept("StudioView.bgIdx") private var bgIdx = 0
    /// Cut-out backdrop beyond flat colours: 1 the photo itself, softly blurred; 2 a photo the person picks.
    @Kept("StudioView.cutMode") private var cutMode = 0
    @Kept("StudioView.cutBackdrop") private var cutBackdrop: UIImage?
    @State private var backdropItem: PhotosPickerItem?
    @Kept("StudioView.cutShadow") private var cutShadow = true
    private let backgrounds: [(String, UIColor?)] = [("See-through", nil), ("White", .white), ("Black", .black), ("Light grey", UIColor(white: 0.9, alpha: 1)), ("Blue", UIColor(red: 0.84, green: 0.9, blue: 0.97, alpha: 1))]
    @Kept("StudioView.passportCounted") private var passportCounted = false
    // smaller / format
    @Kept("StudioView.resizeIdx") private var resizeIdx = 1
    private let resizeOptions: [(String, CGFloat)] = [("4096 px", 4096), ("2048 px", 2048), ("1280 px", 1280), ("800 px", 800)]
    @Kept("StudioView.sizeLimitIdx") private var sizeLimitIdx: Int? = 0
    @Kept("StudioView.format") private var format: ImageStudio.Format = .jpg

    private var overQuota: Bool { !Usage.hasRoom("studio", limit: Limits.freeStudioPerDay) }

    var body: some View {
        ToolPage(title: "Photo Studio", subtitle: "What's the photo for? Pick the job — Studio does the rest and shows you before and after.", working: working) {
            if original == nil {
                HStack(spacing: HandySpacing.s8) {
                    CameraButton(took: tookPhoto) { Label(L("Take a photo"), systemImage: "camera").frame(maxWidth: .infinity) }
                        .primaryButton().accessibilityIdentifier("tool-camera")
                    LinePhotosPicker(selection: $pickedItem, matching: .images) {
                        Label(L("From Photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                    }.secondaryButton()
                }
            }
            if let original {
                if let job {
                    HStack {
                        Label(L(job.title), systemImage: job.icon).font(HandyFont.bodyStrong)
                        Spacer()
                        Button(L("Change")) { self.job = nil; reset() }.textButton()
                    }
                    if job == .passport {
                        if overQuota { LimitReachedBanner(message: "You've used today's \(Limits.freeStudioPerDay) free Studio edits.") }
                        else {
                            PassportStudio(original: original, specID: "us", retake: nil)
                                .id(ObjectIdentifier(original))
                                .onAppear { if !passportCounted { passportCounted = true; _ = Usage.use("studio", limit: Limits.freeStudioPerDay) } }
                        }
                    } else {
                        if let preview { CompareSlider(before: original, after: preview, circle: job == .profile) }
                        else { Image(uiImage: original).resizable().scaledToFit().frame(maxHeight: 280).frame(maxWidth: .infinity)
                                .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous)) }
                        if !changed.isEmpty {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(L("What changed")).font(HandyFont.caption.weight(.semibold))
                                ForEach(changed, id: \.self) { Label(L($0), systemImage: "checkmark").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
                            }.frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
                        }
                        controls(job)
                        if !store.isPremium { QuotaChip(name: "studio", limit: Limits.freeStudioPerDay).environmentObject(store) }
                        if overQuota { LimitReachedBanner(message: "You've used today's \(Limits.freeStudioPerDay) free Studio edits.") }
                        if output == nil {
                            Button { run(job) } label: {
                                HStack { if working { BusySpinner().tint(.white) }; Text(working ? L("Working…") : L(actionLabel(job))) }.frame(maxWidth: .infinity)
                            }.primaryButton().disabled(working || overQuota).accessibilityIdentifier("studio-run")
                        }
                        if working { ToolProgressBar(label: "Working on your photo…") }
                        if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                        if let output { landing(output).accessibilityElement(children: .contain).accessibilityIdentifier("studio-result") }
                    }
                } else {
                    Image(uiImage: original).resizable().scaledToFit().frame(maxHeight: 200).frame(maxWidth: .infinity)
                        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    Text(L("What's it for?")).font(HandyFont.bodyStrong)
                    ForEach(Job.allCases, id: \.rawValue) { j in
                        Button { job = j; reset(); if j != .passport && j != .smaller { run(j) } } label: {
                            HStack(spacing: 12) {
                                Image(systemName: j.icon).font(.nunito(size: 20)).foregroundStyle(HandyColor.accent).frame(width: 30)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(L(j.title)).font(HandyFont.body.weight(.semibold)).foregroundStyle(HandyColor.textPrimary)
                                    Text(L(j.line)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.leading)
                                }
                                Spacer(minLength: 0)
                                Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
                            }.padding(12).frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: 0)
                        }.buttonStyle(.plain).accessibilityIdentifier("studio-job-\(j.rawValue)")
                    }
                }
                HStack {
                    LinePhotosPicker(selection: $pickedItem, matching: .images) { Label(L("Another photo"), systemImage: "photo.on.rectangle.angled") }.textButton()
                    Spacer()
                    CameraButton(took: tookPhoto) { Label(L("Take a new one"), systemImage: "camera") }.textButton()
                }.disabled(working)   // a job still running is for the photo that's here
            }
        }
        .keepsWork("StudioView", page: "studio", title: "Photo Studio", has: original != nil)
        .onAppear { if Launch.sample, original == nil { original = SampleAssets.photo(); originalBytes = original?.jpegData(compressionQuality: 0.95)?.count ?? 0 } }
        // Handed a photo from another tool (e.g. the cut-out's "Profile picture"): straight into that job.
        .handoff("studio") { p in
            // 10 Dec, Manan's iPhone: a food photo handed over from "Send it" opened as a profile picture ("No face
            // found"). A face goes to the profile job; anything else is brightened and sharpened, before and after.
            if let img = ToolHandoff.image(p) {
                original = img.normalizedUp(); originalBytes = 0; reset()
                let up = img.normalizedUp()
                let j: Job = Self.hasFace(up) ? .profile : .fix
                job = j; run(j)
            }
        }
        .onChange(of: pickedItem) { _, item in
            Task {
                if let d = await item?.loadData(), let img = BigPhoto.open(d) {
                    await MainActor.run { adopt(img, bytes: d.count) }
                }
            }
        }
    }

    /// A photo, picked or just taken: it becomes the one being worked on, and the chosen job runs again on it.
    private func adopt(_ img: UIImage, bytes: Int) {
        original = img.normalizedUp(); originalBytes = bytes; reset(); passportCounted = false
        if let job, job != .passport, job != .smaller { run(job) }
    }

    private func tookPhoto(_ t: CameraTake) {
        if case .photo(let img) = t { adopt(img, bytes: img.jpegData(compressionQuality: 0.95)?.count ?? 0) }
    }

    private func reset() { preview = nil; output = nil; changed = []; errorText = nil; saved = nil }

    // MARK: controls (only what changes the result; each change re-runs)

    @ViewBuilder private func controls(_ job: Job) -> some View {
        switch job {
        case .listing:
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Where is it going?")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(Array(ImageStudio.markets.enumerated()), id: \.offset) { i, m in
                        HChip(text: m.name, selected: marketIdx == i) { marketIdx = i; reset(); run(.listing) }
                    }
                }
                Toggle(L("Soft shadow under the product"), isOn: $shadow).tint(HandyColor.accent).font(HandyFont.body)
                    .onChange(of: shadow) { _, _ in reset(); run(.listing) }
            }
        case .profile:
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Background")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(ImageStudio.ProfileBackground.allCases, id: \.self) { b in
                        HChip(text: ["keep": "As it is", "blur": "Softly blurred", "plain": "Plain colour"][b.rawValue] ?? b.rawValue, selected: profileBG == b) { profileBG = b; reset(); run(.profile) }
                    }
                }
            }
        case .fix:
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Look")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(ImageStudio.Look.allCases, id: \.self) { l in HChip(text: l.title, selected: fixLook == l) { fixLook = l; reset(); run(.fix) } }
                }
            }
            Toggle(L("Also make it bigger (2×)"), isOn: $enhanceUpscale).tint(HandyColor.accent).font(HandyFont.body)
                .onChange(of: enhanceUpscale) { _, _ in reset(); run(.fix) }
        case .cutout:
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Background")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                HStack(spacing: HandySpacing.s8) {
                    ForEach(0..<backgrounds.count, id: \.self) { i in
                        Button { bgIdx = i; cutMode = 0; reset(); run(.cutout) } label: {
                            ZStack {
                                if backgrounds[i].1 == nil { Checkerboard().frame(width: 32, height: 32).clipShape(Circle()) }
                                else { Circle().fill(Color(backgrounds[i].1!)).frame(width: 32, height: 32) }
                                Circle().stroke(bgIdx == i ? HandyColor.accent : HandyColor.border, lineWidth: bgIdx == i ? 2.5 : 1).frame(width: 32, height: 32)
                            }
                        }.accessibilityLabel(L(backgrounds[i].0))
                    }
                    Spacer()
                }
                // 10 Dec deep pass: five flat colours were the only backdrops. Pro cut-out apps offer the scene blurred
                // behind the subject and any photo of your own, with a shadow so it sits in it.
                HandyFlow(spacing: HandySpacing.s8) {
                    HChip(text: "Blurred photo", selected: cutMode == 1) { cutMode = 1; reset(); run(.cutout) }
                    PhotosPicker(selection: $backdropItem, matching: .images) {
                        Label(L(cutMode == 2 ? "Another backdrop photo" : "Your own backdrop photo"), systemImage: "photo")
                            .font(.nunito(size: 14, weight: .medium)).padding(.horizontal, 12).frame(minHeight: 36)
                            .background(cutMode == 2 ? HandyColor.accentSoft : HandyColor.surface, in: Capsule())
                            .overlay(Capsule().stroke(cutMode == 2 ? HandyColor.accent : HandyColor.border, lineWidth: 1))
                    }.buttonStyle(.plain)
                }
                if cutMode != 0 {
                    Toggle(L("Soft shadow"), isOn: $cutShadow).tint(HandyColor.accent).font(HandyFont.body)
                        .onChange(of: cutShadow) { _, _ in reset(); run(.cutout) }
                }
            }
            .onChange(of: backdropItem) { _, item in
                Task {
                    if let d = await item?.loadData(), let img = BigPhoto.open(d) {
                        await MainActor.run { cutBackdrop = img.normalizedUp(); cutMode = 2; reset(); run(.cutout) }
                    }
                }
            }
        case .smaller:
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L("Under a file size")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(Array(SizeTarget.presets.enumerated()), id: \.offset) { i, p in HChip(text: p.label, selected: sizeLimitIdx == i) { sizeLimitIdx = i; reset() } }
                }
                Text(L("…or a pixel size")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(0..<resizeOptions.count, id: \.self) { i in HChip(text: resizeOptions[i].0, selected: sizeLimitIdx == nil && resizeIdx == i) { resizeIdx = i; sizeLimitIdx = nil; reset() } }
                }
                Segments(L("Format"), selection: $format) { ForEach(ImageStudio.Format.allCases, id: \.self) { Text($0.rawValue).tag($0) } }
                    .onChange(of: format) { _, _ in reset() }
                Text("\(L("Now")) \(SizeTarget.format(originalBytes)). \(L("Location and camera details are left out of the copy."))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }
        case .passport: EmptyView()
        }
    }

    private func actionLabel(_ j: Job) -> String {
        switch j { case .listing: return "Make the listing photo"; case .profile: return "Make the profile picture"; case .fix: return "Fix the photo"
        case .passport: return "Make passport photo"; case .cutout: return "Cut out the subject"; case .smaller: return "Make the copy" }
    }

    // MARK: where it lands

    @ViewBuilder private func landing(_ out: Output) -> some View {
        Text("\(SizeTarget.format(out.data.count)) · \(out.kind)\(originalBytes > 0 ? " · \(L("was")) \(SizeTarget.format(originalBytes))" : "")")
            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        KeepShare([.data(out.data, name: "Studio", ext: out.kind.lowercased())], tool: "Photo Studio")
    }

    // MARK: run

    private func run(_ j: Job) {
        guard let src = original, j != .passport else { return }
        guard Usage.hasRoom("studio", limit: Limits.freeStudioPerDay) else { return }
        runTurn += 1; let turn = runTurn     // the newest tap wins; an older job that ends later changes nothing
        working = true; errorText = nil; output = nil; changed = []
        let market = ImageStudio.markets[marketIdx], sh = shadow, pbg = profileBG, up = enhanceUpscale, lk = fixLook, bg = backgrounds[bgIdx].1, cm = cutMode, backdrop = cutBackdrop, cs = cutShadow
        let rIdx = resizeIdx, sIdx = sizeLimitIdx, fmt = format
        Task { @MainActor in
            defer { if turn == runTurn { working = false } }
            switch j {
            case .listing:
                guard let cut = await Task.detached(priority: .userInitiated) { ImageStudio.cutout(src) }.value,
                      let img = await Task.detached(priority: .userInitiated) { ImageStudio.listing(cut, market: market, shadow: sh) }.value
                else { if turn == runTurn { errorText = "Couldn't find the product. Try a photo with the item clearly in front." }; return }
                guard turn == runTurn else { return }
                preview = img
                changed = ["Background removed and replaced with pure white", "Centred and filling \(Int(market.fill * 100))% of a square", "\(Int(market.side)) × \(Int(market.side)) px for \(market.name)"] + (sh ? ["Soft shadow so it sits on the surface"] : [])
                if let d = await Task.detached(priority: .userInitiated) { img.jpegData(compressionQuality: 0.92) }.value, turn == runTurn { output = .jpg(d) }
            case .profile:
                guard let img = await Task.detached(priority: .userInitiated) { ImageStudio.profile(src, background: pbg) }.value
                else { if turn == runTurn { errorText = "No face found. Try a photo where your face is clear and facing the camera." }; return }
                guard turn == runTurn else { return }
                let close = await Task.detached(priority: .userInitiated) { ImageStudio.takenTooClose(src) }.value
                guard turn == runTurn else { return }
                preview = img
                changed = [close ? "This photo was taken very close, so there's little room around the face. Step back for more." : "Face centred with room above the head", "Square 1080 × 1080 — fits Instagram, LinkedIn, WhatsApp and Slack"] + (pbg == .blur ? ["Background softly blurred"] : pbg == .plain ? ["Background replaced with a plain colour"] : [])
                if let d = await Task.detached(priority: .userInitiated) { img.jpegData(compressionQuality: 0.92) }.value, turn == runTurn { output = .jpg(d) }
            case .fix:
                guard let img = await Task.detached(priority: .userInitiated) { ImageStudio.enhance(src, upscale: up, look: lk) }.value
                else { if turn == runTurn { errorText = "Couldn't fix this photo. Try another image." }; return }
                guard turn == runTurn else { return }
                preview = img
                let c = await Task.detached(priority: .userInitiated) { ImageStudio.changes(from: src, to: img) }.value
                changed = (c.isEmpty ? ["Light clean-up — this photo was already well exposed"] : c + ["Shadows opened up, noise smoothed, detail sharpened"]) + (lk == .natural ? [] : ["\(lk.title) look"])
                if let d = await Task.detached(priority: .userInitiated) { img.jpegData(compressionQuality: 0.95) }.value, turn == runTurn { output = .jpg(d) }
            case .cutout:
                guard let cut = await Task.detached(priority: .userInitiated) { ImageStudio.cutout(src) }.value else { if turn == runTurn { errorText = "Couldn't find a clear subject. Try a photo with a distinct foreground." }; return }
                if cm != 0, let back = cm == 2 ? backdrop : src {
                    let img = await Task.detached(priority: .userInitiated) {
                        ImageStudio.composite(cut, onImage: cm == 1 ? ImageStudio.blurred(back.resized(maxDimension: 1600), radius: 28) : back, shadow: cs)
                    }.value
                    guard turn == runTurn else { return }
                    preview = img; changed = [cm == 1 ? "The scene softly blurred behind the subject" : "Placed on your own photo"] + (cs ? ["Soft shadow so it sits in the scene"] : [])
                    if let d = await Task.detached(priority: .userInitiated) { img.jpegData(compressionQuality: 0.92) }.value, turn == runTurn { output = .jpg(d) }
                } else if let bg {
                    let img = await Task.detached(priority: .userInitiated) { ImageStudio.composite(cut, on: bg) }.value
                    guard turn == runTurn else { return }
                    preview = img; changed = ["Background replaced"]
                    if let d = await Task.detached(priority: .userInitiated) { img.jpegData(compressionQuality: 0.92) }.value, turn == runTurn { output = .jpg(d) }
                } else {
                    guard turn == runTurn else { return }
                    preview = cut; changed = ["Background removed — see-through"]
                    if let d = await Task.detached(priority: .userInitiated) { cut.pngData() }.value, turn == runTurn { output = .png(d) }
                }
            case .smaller:
                if let sIdx {
                    guard let d = await SizeTarget.image(src, targetBytes: SizeTarget.presets[sIdx].bytes) else { if turn == runTurn { errorText = "Couldn't get under that size without ruining it. Try a larger limit." }; return }
                    guard turn == runTurn else { return }
                    preview = BigPhoto.open(d); output = .jpg(d)
                    changed = ["\(SizeTarget.format(originalBytes)) → \(SizeTarget.format(d.count))"]
                } else {
                    let dim = resizeOptions[rIdx].1
                    let r = await Task.detached(priority: .userInitiated) { () -> (UIImage, Data?) in
                        let img = src.resized(maxDimension: dim)
                        return (img, ImageStudio.encode(img, as: fmt, quality: 0.9))
                    }.value
                    guard let d = r.1 else { if turn == runTurn { errorText = "This phone can't write \(fmt.rawValue)." }; return }
                    guard turn == runTurn else { return }
                    preview = r.0
                    switch fmt { case .jpg: output = .jpg(d); case .png: output = .png(d); case .heic: output = .heic(d) }
                    changed = ["Longest side \(Int(dim)) px, \(fmt.rawValue)", "\(SizeTarget.format(originalBytes)) → \(SizeTarget.format(d.count))"]
                }
            case .passport: return
            }
            if turn == runTurn, output != nil { _ = Usage.use("studio", limit: Limits.freeStudioPerDay); HandyHaptics.success() }
        }
    }
}

/// Transparent-background checkerboard so a cut-out reads as "no background".
struct Checkerboard: View {
    var body: some View {
        GeometryReader { geo in
            let s: CGFloat = 12
            Path { p in
                let cols = Int(geo.size.width / s) + 1, rows = Int(geo.size.height / s) + 1
                for r in 0..<rows { for c in 0..<cols where (r + c) % 2 == 0 { p.addRect(CGRect(x: CGFloat(c) * s, y: CGFloat(r) * s, width: s, height: s)) } }
            }.fill(HandyColor.border.opacity(0.35))
        }
    }
}

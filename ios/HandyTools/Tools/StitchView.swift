import SwiftUI
import PhotosUI
import UIKit
import Photos
import PDFKit

/// Long Screenshot — pick the screenshots you took while scrolling (any app), get one tall image.
/// The fixed header/footer appear once and the overlaps are removed automatically.
struct StitchView: View {
    @Environment(\.startAgain) private var startAgain
    @EnvironmentObject var store: StoreManager
    @State private var items: [PhotosPickerItem] = []
    @Kept("StitchView.shots") private var shots: [UIImage] = []
    @Kept("StitchView.result") private var result: UIImage?
    @Kept("StitchView.resultPNG") private var resultPNG: Data?        // encoded once off-main, not on every body render
    @Kept("StitchView.working") private var working = false
    @Kept("StitchView.runTask") private var runTask: Task<Void, Never>?
    @Kept("StitchView.errorText") private var errorText: String?
    @Kept("StitchView.finding") private var finding = false
    @Kept("StitchView.resultPDF") private var resultPDF: Data?
    @Kept("StitchView.savedNote") private var savedNote: String?
    @Kept("StitchView.seams") private var seams: [CGFloat] = []          // where each join is, in pixels from the top
    @Kept("StitchView.hiddenCount") private var hiddenCount: Int?
    @Kept("StitchView.loose") private var loose: [Int] = []              // joins where the two shots share nothing
    @Kept("StitchView.fix") private var fix: Stitcher.Joined?               // the joins, so one can be moved without starting again
    @Kept("StitchView.ordered") private var ordered = false                // the person set the order: it's kept
    @Kept("StitchView.pages") private var pages = 0
    @Kept("StitchView.hiding") private var hiding = false

    private var overQuota: Bool { !Usage.hasRoom("stitch", limit: Limits.freeStitchPerDay) }

    var body: some View {
        ToolPage(title: "Long Screenshot", subtitle: "Take screenshots as you scroll, pick them here, get one tall image.", working: working) {
            HowTo("stitch", [
                "Tap Use the screenshots I just took — or pick them yourself, then fix the order.",
                "It lines them up and merges them into one tall image.",
                "Save it to Photos, share it, or send it as a PDF cut into pages.",
            ])
            Button { useLatest() } label: {
                HStack { if finding { BusySpinner().tint(.white) }; Label(L("Use the screenshots I just took"), systemImage: "sparkles.rectangle.stack") }.frame(maxWidth: .infinity)
            }
            .primaryButton().disabled(finding).accessibilityIdentifier("stitch-latest")
            TenzyPhotosPicker(selection: $items, maxSelectionCount: StitchExtras.most, matching: .screenshots) {
                Label(L(shots.isEmpty ? "Choose screenshots (top to bottom)" : "Choose different screenshots"), systemImage: "rectangle.stack").frame(maxWidth: .infinity)
            }
            .secondaryButton()
            .onAppear { if Launch.sample, shots.isEmpty { shots = SampleAssets.screenshots() } }
            .onChange(of: items) { _, new in load(new) }
            .handoffPhotos("stitch") { result = nil; shots = Array($0.prefix(StitchExtras.most)); ordered = false }
            PickUpTo(StitchExtras.most)

            if shots.isEmpty && result == nil {
                Text(L("Tip: overlap each screenshot a little with the previous one so the join is seamless."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
            }

            if !shots.isEmpty && result == nil {
                HandyFlow(spacing: HandySpacing.s8) {
                        ForEach(Array(shots.enumerated()), id: \.offset) { i, img in
                            VStack(spacing: 4) {
                                Image(uiImage: img).resizable().scaledToFit().frame(height: 120)
                                    .clipShape(RoundedRectangle(cornerRadius: HandyRadius.small, style: .continuous))
                                HStack(spacing: 0) {
                                    Button { move(i, by: -1) } label: { Image(systemName: "chevron.left").frame(width: 40, height: 44).contentShape(Rectangle()) }.disabled(i == 0).accessibilityLabel(L("Move earlier"))
                                    Text("\(i + 1)").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                                    Button { move(i, by: 1) } label: { Image(systemName: "chevron.right").frame(width: 40, height: 44).contentShape(Rectangle()) }.disabled(i == shots.count - 1).accessibilityLabel(L("Move later"))
                                    Button { shots.remove(at: i) } label: { Image(systemName: "xmark.circle.fill").frame(width: 40, height: 44).contentShape(Rectangle()) }.foregroundStyle(HandyColor.textSecondary).accessibilityLabel(L("Leave this one out"))
                                }.font(.nunito(size: 17)).buttonStyle(.plain).foregroundStyle(HandyColor.accent)
                            }
                        }
                    }
                HStack {
                    Text(L("\(shots.count) screenshot\(shots.count == 1 ? "" : "s"), in this order")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Spacer()
                    Button(L("Reverse order")) { shots.reverse(); ordered = true }.textButton().font(HandyFont.caption)
                }

                if !store.isPremium { QuotaChip(name: "stitch", limit: Limits.freeStitchPerDay).environmentObject(store) }
                if overQuota { LimitReachedBanner(message: "You've stitched today's \(Limits.freeStitchPerDay) free screenshots.") }

                Button { run() } label: {
                    HStack { if working { BusySpinner().tint(.white) }; Text(L(working ? "Stitching…" : "Stitch into one image")) }.frame(maxWidth: .infinity)
                }.primaryButton().disabled(working || overQuota || shots.count < 2)
                if working { ToolProgressBar(label: "Stitching your screenshots into one tall image…"); StopJob { stop() } }
            }

            if let errorText { SayText(errorText).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }

            if let result {
                ScrollView {
                    Image(uiImage: result).resizable().scaledToFit().opensFullSize(result)
                        .overlay {
                            // The joins, marked so they can be checked before sharing.
                            GeometryReader { g in
                                ForEach(Array(seams.enumerated()), id: \.offset) { _, y in
                                    Rectangle().fill(HandyColor.accent.opacity(0.8)).frame(height: 1.5)
                                        .offset(y: g.size.height * y / max(1, result.size.height * result.scale))
                                }
                            }.allowsHitTesting(false)
                        }
                        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                }
                .frame(maxHeight: 420)
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
                Text("\(Int(result.size.width)) × \(Int(result.size.height)) px").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                if !seams.isEmpty {
                    Label("\(L("Joined in")) \(seams.count) \(L(seams.count == 1 ? "place — the blue line shows where. Check nothing is doubled or missing." : "places — the blue lines show where. Check nothing is doubled or missing."))", systemImage: "line.3.horizontal")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
                ForEach(loose, id: \.self) { n in
                    Label(String(format: L("Shots %1$d and %2$d don't share anything, so a part between them is probably missing. Take one more in between, or change the order."), n, n + 1), systemImage: "exclamationmark.triangle.fill")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
                }
                if hiddenCount == nil { ForEach(unsure, id: \.self) { n in joinCard(n) } }
                if !loose.isEmpty {
                    Button(L("Go back and change the order")) { self.result = nil; resultPNG = nil; resultPDF = nil; savedNote = nil; seams = []; loose = []; hiddenCount = nil }
                        .secondaryButton().accessibilityIdentifier("stitch-back")
                }
                Button {
                    hiding = true
                    let src = result
                    Task {
                        let r = await Task.detached(priority: .userInitiated) { StitchExtras.hidePersonal(src) }.value
                        hiding = false
                        guard let r else { errorText = "Couldn't check for faces and numbers just now, so nothing was hidden. Try again."; return }
                        errorText = nil; hiddenCount = r.hidden
                        guard r.hidden > 0 else { return }
                        self.result = r.image
                        resultPNG = await Task.detached(priority: .userInitiated) { r.image.pngData() }.value
                        resultPDF = await Task.detached(priority: .utility) { StitchExtras.pdf(r.image) }.value
                        HandyHaptics.success()
                    }
                } label: {
                    HStack { if hiding { BusySpinner() }; Label(L("Hide faces and numbers before sharing"), systemImage: "eye.slash") }.frame(maxWidth: .infinity)
                }.secondaryButton().disabled(hiding || hiddenCount != nil).accessibilityIdentifier("stitch-hide")
                if let hiddenCount {
                    Text(hiddenCount == 0 ? L("No faces or personal numbers found.") : "\(L("Hid")) \(hiddenCount) \(L(hiddenCount == 1 ? "face or number" : "faces and numbers")). \(L("Names written as words aren't hidden — check before you share."))")
                        .font(HandyFont.caption).foregroundStyle(hiddenCount == 0 ? HandyColor.textSecondary : HandyColor.success).fixedSize(horizontal: false, vertical: true)
                }
                if let png = resultPNG {
                    KeepShare([.data(png, name: "Long screenshot", ext: "png")], tool: "Long screenshot")
                    if let pdf = resultPDF {
                        ShareButton(item: PDFFile(data: pdf)) {
                            Label(L("As a PDF"), systemImage: "doc.richtext").frame(maxWidth: .infinity)
                        }.secondaryButton()
                    }
                    if let pdf = resultPDF { Text("\(L("The PDF has")) \(pages) \(L("pages, sized like A4 — easy to print or email.")) (\(ByteCountFormatter.string(fromByteCount: Int64(pdf.count), countStyle: .file)))").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary) }
                    if let savedNote { Text(L(savedNote)).font(HandyFont.caption).foregroundStyle(HandyColor.success) }
                }
                Button(L("Start over")) { defer { KeptWork.shared.startOver("StitchView"); startAgain?() }; self.result = nil; resultPNG = nil; resultPDF = nil; savedNote = nil; shots = []; items = []; seams = []; loose = []; ordered = false; hiddenCount = nil }.textButton()
            }
        }
        .keepsWork("StitchView", page: "stitch", title: "Long Screenshot", has: !shots.isEmpty)
    }

    /// Joins to look at: those that fit in more than one place, and those with nothing in common.
    private var unsure: [Int] { ((fix?.doubt ?? []) + loose).sorted() }

    /// One doubtful join, seen up close, with buttons that slide the lower shot until it's right.
    @ViewBuilder private func joinCard(_ n: Int) -> some View {
        if let result, let fix, seams.indices.contains(n - 1) {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                if fix.doubt.contains(n) {
                    Label(String(format: L((fix.others[n] ?? []).isEmpty ? "Shots %1$d and %2$d aren't clear enough to be sure of this join. Check it and move it if it's wrong." : "Shots %1$d and %2$d fit in more than one place, because the messages look alike. Check this join and move it if it's wrong."), n, n + 1), systemImage: "exclamationmark.triangle.fill")
                        .font(HandyFont.caption).foregroundStyle(HandyColor.amber).fixedSize(horizontal: false, vertical: true)
                }
                if let near = StitchExtras.around(result, seams[n - 1]) {
                    Image(uiImage: near).resizable().scaledToFit().frame(maxWidth: .infinity)
                        .overlay { Rectangle().fill(HandyColor.accent).frame(height: 1.5) }
                        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.small, style: .continuous)).accessibilityLabel(String(format: L("The join between shots %1$d and %2$d"), n, n + 1))
                }
                HandyFlow(spacing: HandySpacing.s8) {
                    if let o = fix.others[n], !o.isEmpty { Button(L("Try the next place")) { nextPlace(n) }.compactButton().accessibilityIdentifier("stitch-next-\(n)") }
                    Button { slide(n, by: -1) } label: { Label(L("Up"), systemImage: "arrow.up") }.compactButton().accessibilityIdentifier("stitch-up-\(n)")
                    Button { slide(n, by: 1) } label: { Label(L("Down"), systemImage: "arrow.down") }.compactButton().accessibilityIdentifier("stitch-down-\(n)")
                }.disabled(working).buttonRepeatBehavior(.enabled)
            }.cardStyle(padding: HandySpacing.s12).accessibilityElement(children: .contain).accessibilityIdentifier("stitch-join-\(n)")
        }
    }
    /// The lower shot moves up or down by about a third of a line of text.
    private func slide(_ n: Int, by way: Int) {
        guard let fix, let s = fix.shifts[n], let w = shots.first.map({ $0.size.width * $0.scale }) else { return }
        place(n, at: max(0, s + way * max(1, Int(w / 90))), others: fix.others[n] ?? [])
    }
    private func nextPlace(_ n: Int) {
        guard let fix, let s = fix.shifts[n], var o = fix.others[n], !o.isEmpty else { return }
        let next = o.removeFirst(); place(n, at: next, others: o + [s])
    }
    private func place(_ n: Int, at shift: Int, others: [Int]) {
        guard var f = fix, !working else { return }
        f.shifts[n] = shift; f.others[n] = others; fix = f
        let input = shots, at = f.shifts, was = f; working = true
        runTask = Task { @MainActor in
            guard var m = await offMain({ Stitcher.stitchWithSeams(input, keepOrder: true, placed: at) }), !Task.isCancelled else { working = false; return }
            m.doubt = was.doubt; m.others = was.others; m.loose = was.loose; fix = m; seams = m.seams; result = m.image; resultPNG = nil; resultPDF = nil
            let out = m.image, png = await offMain { out.pngData() }, pdf = await offMain { StitchExtras.pdf(out) }
            if Task.isCancelled { return }
            resultPNG = png; resultPDF = pdf; pages = pdf.flatMap { Guarded.pdf(data: $0)?.pageCount } ?? 0; working = false
        }
    }

    /// One tap: the screenshots from your latest scroll (taken within a minute and a half of each other).
    private func useLatest() {
        result = nil; resultPNG = nil; resultPDF = nil; errorText = nil; savedNote = nil; finding = true
        Task {
            if PHPhotoLibrary.authorizationStatus(for: .readWrite) == .notDetermined { _ = await PHPhotoLibrary.requestAuthorization(for: .readWrite) }
            let s = PHPhotoLibrary.authorizationStatus(for: .readWrite)
            guard s == .authorized || s == .limited else {
                await MainActor.run { finding = false; errorText = "Tenzy needs Photos access to find your latest screenshots — or choose them yourself below." }
                return
            }
            let found = await StitchExtras.latestRun()
            await MainActor.run {
                finding = false
                if found.count >= 2 { shots = found; ordered = false }
                else { errorText = "Your latest screenshots weren't taken one after another. Scroll and take a few, or choose them yourself." }
            }
        }
    }

    private func move(_ i: Int, by d: Int) {
        let j = i + d
        guard shots.indices.contains(i), shots.indices.contains(j) else { return }
        shots.swapAt(i, j); ordered = true
    }

    private func load(_ picked: [PhotosPickerItem]) {
        result = nil; errorText = nil
        Task {
            var out: [UIImage] = []
            for item in picked { if let d = await item.loadData(), let img = BigPhoto.open(d, limit: BigPhoto.many) { out.append(img) } }
            await MainActor.run { shots = out; ordered = false }
        }
    }

    /// Stop: the page is free at once and what was picked stays; the stopped job's result is nobody's.
    private func stop() { runTask?.cancel(); runTask = nil; working = false; HandyHaptics.light() }

    private func run() {
        guard Usage.hasRoom("stitch", limit: Limits.freeStitchPerDay) else { return }
        working = true; errorText = nil
        let input = shots, keep = ordered
        runTask = Task { @MainActor in
            // Stitch (per-image re-render, overlap search, tall composite) and the PNG encode both run
            // off the main thread — a 12-shot tall image would otherwise lock the UI for seconds.
            let made = await offMain { Stitcher.stitchWithSeams(input, keepOrder: keep) }
            if Task.isCancelled { return }
            fix = made; if let made, made.order.count == input.count { shots = made.order.map { input[$0] }; ordered = true }      // kept as they were joined, so a join can be moved
            seams = made?.seams ?? []; loose = made?.loose ?? []; hiddenCount = nil
            if let out = made?.image {
                let png = await offMain { out.pngData() }
                if Task.isCancelled { return }
                _ = Usage.use("stitch", limit: Limits.freeStitchPerDay)
                result = out; resultPNG = png
                resultPDF = await offMain { StitchExtras.pdf(out) }
                if Task.isCancelled { return }
                pages = resultPDF.flatMap { Guarded.pdf(data: $0)?.pageCount } ?? 0
                working = false
                HandyHaptics.success()
            } else {
                working = false
                errorText = "Couldn't line those up. Make sure they're from the same screen and overlap a little."
            }
        }
    }
}

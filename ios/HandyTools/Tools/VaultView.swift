import SwiftUI
import PhotosUI
import Photos
import QuickLook
import AVKit
import PDFKit
import UniformTypeIdentifiers

/// Vault — notes, secrets (PINs, door codes, Wi‑Fi passwords), photos and documents, each encrypted
/// with a key only Face ID can release. Take a photo straight into the vault so it never touches
/// the camera roll; move a photo in and delete the original; copy a secret and the clipboard clears
/// itself after 30 seconds. Locks the moment you leave.
struct VaultView: View {
    @StateObject private var vault = VaultStore()
    @Environment(\.scenePhase) private var scenePhase
    @State private var adding: VaultStore.Item.Kind?
    @State private var title = ""
    @State private var body_ = ""
    @State private var photoItems: [PhotosPickerItem] = []
    @State private var importing: (done: Int, of: Int)?
    // 30 Nov (Manan: "I locked a picture and it was still in the Photos app"): hiding something in the Vault means it
    // leaves Photos, so taking the original out of Photos is on from the start (iPhone asks to confirm each time).
    @AppStorage("vault.moveOriginal") private var moveOriginal = true
    @State private var showCamera = false
    @State private var showFiles = false
    @State private var viewing: VaultStore.Item?
    @State private var revealed: Set<UUID> = []
    @State private var toast: String?
    @State private var thumbs: [UUID: UIImage] = [:]
    @State private var loadingThumbs: Set<UUID> = []
    @State private var unlocking = false
    @State private var query = ""
    @State private var editing: VaultStore.Item?
    @State private var draftTitle = ""
    @State private var draftText = ""
    @State private var showDeleted = false
    @State private var shredding: VaultStore.Item?
    @State private var given: [ChainPayload] = []

    var body: some View {
        ToolPage(title: "Vault", subtitle: "Notes, secrets, photos, videos and documents — encrypted, opened only by your face or passcode.") {
            HowTo("vault", [
                "Set it up with Face ID so only you can open it.",
                "Add private notes and photos; they are encrypted on your phone.",
                "Lock it when you are done — nothing syncs off the device.",
            ])
            if vault.unlocked { unlockedBody } else { lockedBody }
            if let p = importing { ToolProgressBar(value: Double(p.done) / Double(max(1, p.of)), label: "\(L("Locking")) \(p.done) \(L("of")) \(p.of)…") }
            if let toast { Text(toast).font(HandyFont.caption).foregroundStyle(HandyColor.accent) }
        }
        .onChange(of: scenePhase) { _, p in 
            guard p != .active else { return }
            commitEdit()          // while the key is still here
            vault.lock(); thumbs = [:]; revealed = []; query = ""; showDeleted = false
            // Nothing that was open stays on screen (or on disk) once the app is left.
            if p == .background { viewing = nil; VaultOpen.clear() }
        }
        .onChange(of: photoItems) { _, items in importMedia(items) }
        // Something handed over from the file page waits for the face or passcode, then goes in.
        .handoffAll("vault") { given = $0; putGiven() }
        .onChange(of: vault.unlocked) { _, open in if open { putGiven() } }
        .fullScreenCover(isPresented: $showCamera) {
            VaultCamera { data, video in
                showCamera = false
                guard let data else { return }
                let when = Date().formatted(date: .abbreviated, time: .shortened)
                if video { if vault.addBlob(data, kind: .video, title: "\(L("Video")) · \(when)", ext: "mov") != nil { HandyHaptics.success() } else { toast = L("The recording couldn't be saved. The phone may be full.") } }
                else if let id = vault.addBlob(data, kind: .photo, title: "\(L("Photo")) · \(when)", ext: "jpg") { HandyHaptics.success(); readExpiry(id, data) } else { toast = L("Couldn't save") }
            }.ignoresSafeArea()
        }
        .sheet(isPresented: Binding(get: { editing != nil }, set: { if !$0 { commitEdit() } })) {
            VaultNoteSheet(secret: editing?.kind == .secret, title: $draftTitle, text: $draftText) { commitEdit() }
        }
        .confirmationDialog(L("Shred this for good? It can't be brought back."), isPresented: Binding(get: { shredding != nil }, set: { if !$0 { shredding = nil } }), titleVisibility: .visible, presenting: shredding) { item in
            Button(L("Shred it"), role: .destructive) { vault.shred(item) }
        }
        .fileImporter(isPresented: $showFiles, allowedContentTypes: [.item], allowsMultipleSelection: true) { res in
            if case .success(let urls) = res { for url in urls {
                let ok = url.startAccessingSecurityScopedResource(); defer { if ok { url.stopAccessingSecurityScopedResource() } }
                if let d = try? Data(contentsOf: url), vault.addBlob(d, kind: VaultView.isVideo(url.pathExtension) ? .video : .document, title: VaultView.niceTitle(url.deletingPathExtension().lastPathComponent, ext: url.pathExtension), ext: url.pathExtension) != nil { HandyHaptics.success() } else { toast = L("Couldn't save") + ": " + url.lastPathComponent }
            } }
        }
        // 26 Dec: the viewer opens the item itself (it used to read a second piece of state set in the same tap, got the old
        // nil, and showed only a bare fallback line for every video and document).
        .sheet(item: $viewing) { item in
            VaultViewer(item: item, vault: vault) { viewing = nil }
        }
    }

    // MARK: locked

    private var lockedBody: some View {
        VStack(spacing: HandySpacing.s16) {
            ZStack { Circle().fill(HandyColor.accentSoft).frame(width: 72, height: 72); Image(systemName: "lock.fill").font(.nunito(size: 30)).foregroundStyle(HandyColor.accent) }.padding(.top, HandySpacing.s32)
            Text(L("Locked")).font(HandyFont.title)
            Text(L("Everything in here is encrypted with a key that lives only in this phone's Secure Enclave-protected keychain and is released by Face ID or your passcode."))
                .font(HandyFont.body).foregroundStyle(HandyColor.textSecondary).multilineTextAlignment(.center)
            Button {
                guard !unlocking else { return }
                unlocking = true
                Task { await vault.unlock(); unlocking = false }
            } label: {
                HStack { if unlocking { BusySpinner().tint(.white) }; Label(L("Unlock"), systemImage: "faceid") }.frame(maxWidth: .infinity)
            }.primaryButton().disabled(unlocking)
            if let e = vault.errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger).multilineTextAlignment(.center) }
        }.frame(maxWidth: .infinity)
    }

    // MARK: unlocked

    private var unlockedBody: some View {
        VStack(spacing: HandySpacing.s12) {
            LazyVGrid(columns: [GridItem(.flexible(), spacing: HandySpacing.s8), GridItem(.flexible(), spacing: HandySpacing.s8), GridItem(.flexible(), spacing: HandySpacing.s8)], spacing: HandySpacing.s8) {
                addButton(.note, "Note", "square.and.pencil"); addButton(.secret, "Secret", "key.fill")
                Button { showCamera = true } label: { VStack(spacing: 4) { Image(systemName: "camera.fill"); Text(L("Camera")).font(HandyFont.micro) }.frame(maxWidth: .infinity, minHeight: 56) }.secondaryButton()
                TenzyPhotosPicker(selection: $photoItems, maxSelectionCount: 100, selectionBehavior: .ordered, matching: .any(of: [.images, .videos]), photoLibrary: .shared()) { VStack(spacing: 4) { Image(systemName: "photo.badge.plus"); Text(L("Photo or video")).font(HandyFont.micro).lineLimit(1).minimumScaleFactor(0.8) }.frame(maxWidth: .infinity, minHeight: 56) }.secondaryButton()
                Button { showFiles = true } label: { VStack(spacing: 4) { Image(systemName: "doc.badge.plus"); Text(L("File")).font(HandyFont.micro) }.frame(maxWidth: .infinity, minHeight: 56) }.secondaryButton()
            }
            Toggle(isOn: $moveOriginal) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(L("Take it out of Photos")).font(HandyFont.caption)
                    Text(L(moveOriginal ? "Only the Vault keeps it. iPhone asks you to confirm." : "Off: a copy stays visible in Photos.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                }
            }.tint(HandyColor.accent)

            if let kind = adding { composer(kind) }
            travelPack

            if vault.items.isEmpty { EmptyState(icon: "lock.open.fill", line: "Nothing here yet", sub: "Add a note, a secret, a photo straight from the camera, or a document.") }
            if vault.items.count > 5 {
                TextField(L("Search the Vault"), text: $query).textFieldStyle(.handy).autocorrectionDisabled().accessibilityIdentifier("vault-search")
            }
            let shown = VaultStore.find(query, in: vault.items)
            if shown.isEmpty, !vault.items.isEmpty { Text(L("Nothing by that name.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            ForEach(shown) { item in row(item) }
            deletedCard

            HStack {
                Text(L("\(vault.items.count) item\(vault.items.count == 1 ? "" : "s") · \(SizeTarget.format(vault.totalBytes))")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                Spacer()
                Button { vault.lock(); thumbs = [:]; revealed = [] } label: { Label(L("Lock now"), systemImage: "lock.fill") }.compactButton()
            }
            Text(L("Camera photos never touch the camera roll or iCloud. Copied secrets leave the clipboard after 30 s. Deleted things stay in here, locked, for 30 days, then the file is shredded. Lost passcode = lost vault — there is no recovery, by design."))
                .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
        }
    }

    /// Passport, visa, insurance, tickets and bookings together at the top — offline, with what to fix before you go.
    @ViewBuilder private var travelPack: some View {
        let pack = vault.items.filter { TravelPack.belongs(title: $0.title, expires: $0.expires, chosen: $0.travel) }
        if !pack.isEmpty {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Label(L("Travel pack"), systemImage: "airplane.departure").font(HandyFont.bodyStrong)
                Text(L("Everything you need at the border or the check-in desk, here even with no signal.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                ForEach(pack) { item in
                    Button { open(item) } label: {
                        HStack(spacing: HandySpacing.s8) {
                            Image(systemName: item.kind == .photo ? "person.text.rectangle" : "doc.text").foregroundStyle(HandyColor.accent).frame(width: 22)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.title).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                                if let w = TravelPack.warning(title: item.title, expires: item.expires) {
                                    Text(L(w)).font(HandyFont.micro).foregroundStyle(HandyColor.danger).fixedSize(horizontal: false, vertical: true)
                                } else if let exp = item.expires {
                                    Text("\(L("Valid until")) \(exp.formatted(date: .abbreviated, time: .omitted))").font(HandyFont.micro).foregroundStyle(HandyColor.success)
                                }
                            }
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }.contentShape(Rectangle())
                    }.buttonStyle(.plain)
                }
            }
            .cardStyle(padding: HandySpacing.s12)
            .accessibilityIdentifier("vault-travel")
        }
    }

    private func putGiven() {
        guard !given.isEmpty else { return }
        guard vault.unlocked else { toast = L("Open the Vault and it goes in."); return }
        let when = Date().formatted(date: .abbreviated, time: .shortened), all = given; given = []; importing = (0, all.count)
        Task {
            var kept = 0
            for (i, p) in all.enumerated() {
                let item = await Task.detached(priority: .userInitiated) { () -> (Data, VaultStore.Item.Kind, String)? in
                    switch p {
                    case .image(let img): return img.jpegData(compressionQuality: 0.95).map { ($0, .photo, "jpg") }
                    case .file(let d, let ext): return (d, ChainPayload.isPhoto(ext) ? .photo : .document, ext.isEmpty ? "bin" : ext)
                    case .video(let u): return (try? Data(contentsOf: u, options: .mappedIfSafe)).map { ($0, .video, u.pathExtension) }
                    case .text(let t): return (Data(t.utf8), .document, "txt")
                    }
                }.value
                if let (d, kind, ext) = item, let id = vault.addBlob(d, kind: kind, title: "\(L(kind == .video ? "Video" : kind == .photo ? "Photo" : "Document")) · \(when)", ext: ext) { kept += 1; if kind == .photo { readExpiry(id, d) } }
                importing = (i + 1, all.count)
            }
            importing = nil
            if kept > 0 { HandyHaptics.success(); toast = String(format: L("Locked %@."), kept == 1 ? L("1 item") : String(format: L("%d items"), kept)) }
        }
    }
    private func addButton(_ k: VaultStore.Item.Kind, _ label: String, _ icon: String) -> some View {
        Button { adding = adding == k ? nil : k; title = ""; body_ = "" } label: { VStack(spacing: 4) { Image(systemName: icon); Text(L(label)).font(HandyFont.micro) }.frame(maxWidth: .infinity, minHeight: 56) }.secondaryButton()
    }

    private func composer(_ kind: VaultStore.Item.Kind) -> some View {
        VStack(spacing: HandySpacing.s8) {
            TextField(kind == .secret ? "What is it? (Wi‑Fi at mum's, garage code…)" : "Title", text: $title)
                .padding(HandySpacing.s12).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            if kind == .secret {
                TextField(L("The secret itself"), text: $body_).textInputAutocapitalization(.never).autocorrectionDisabled().font(.system(.body, design: .monospaced))
                    .padding(HandySpacing.s12).background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            } else {
                TextEditor(text: $body_).frame(minHeight: 110, maxHeight: 260).padding(HandySpacing.s8).scrollContentBackground(.hidden)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
            }
            HStack {
                Button(L(kind == .secret ? "Save secret" : "Save note")) {
                    if kind == .secret { vault.addSecret(title: title, value: body_) } else { vault.addNote(title: title, text: body_) }
                    adding = nil; title = ""; body_ = ""; HandyHaptics.success()
                }.compactButton().disabled(body_.trimmingCharacters(in: .whitespaces).isEmpty)
                Button(L("Cancel")) { adding = nil }.textButton()
                Spacer()
            }
        }.cardStyle(padding: HandySpacing.s12)
    }

    private func row(_ item: VaultStore.Item) -> some View {
        HStack(spacing: HandySpacing.s12) {
            ZStack {
                RoundedRectangle(cornerRadius: HandyRadius.small, style: .continuous).fill(HandyColor.accentSoft).frame(width: 52, height: 52)
                if item.kind == .photo, let t = thumb(item) { Image(uiImage: t).resizable().scaledToFill().frame(width: 52, height: 52).clipShape(RoundedRectangle(cornerRadius: HandyRadius.small, style: .continuous)).contentShape(Rectangle()) }
                else { Image(systemName: item.kind == .note ? "note.text" : item.kind == .secret ? "key.fill" : item.kind == .photo ? "photo" : item.kind == .video ? "video.fill" : "doc.fill").foregroundStyle(HandyColor.accent) }
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(item.title).font(HandyFont.bodyStrong).lineLimit(1)
                switch item.kind {
                case .secret: Text(revealed.contains(item.id) ? item.text : String(repeating: "•", count: max(6, min(14, item.text.count)))).font(.system(.caption, design: .monospaced)).foregroundStyle(HandyColor.textSecondary)
                case .note: Text(item.text).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                default: Text("\(item.date.formatted(date: .abbreviated, time: .shortened)) · \(SizeTarget.format(item.bytes))").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }
                if let exp = item.expires {
                    let soon = exp < (Calendar.current.date(byAdding: .month, value: 6, to: Date()) ?? Date())
                    Label("\(L(exp < Date() ? "Expired" : "Expires")) \(exp.formatted(date: .abbreviated, time: .omitted))", systemImage: soon ? "exclamationmark.circle.fill" : "calendar")
                        .font(HandyFont.micro).foregroundStyle(soon ? HandyColor.amber : HandyColor.textSecondary)
                }
            }
            Spacer()
            if item.kind == .secret {
                Button { if revealed.contains(item.id) { revealed.remove(item.id) } else { revealed.insert(item.id) } } label: { Image(systemName: revealed.contains(item.id) ? "eye.slash" : "eye").accessibilityLabel(L("Show or hide")) }.buttonStyle(.plain).foregroundStyle(HandyColor.textSecondary)
                Button { copySecret(item.text) } label: { Image(systemName: "doc.on.doc").accessibilityLabel(L("Copy")) }.buttonStyle(.plain).foregroundStyle(HandyColor.accent)
            }
            Menu {
                if item.kind == .note { Button { copySecret(item.text) } label: { Label(L("Copy"), systemImage: "doc.on.doc") } }
                if item.kind == .document || item.kind == .photo || item.kind == .video, let f = vault.shareable(item) { ShareButton(item: f) { Label(L("Export"), systemImage: "square.and.arrow.up") }.shareTarget() }
                if item.kind == .photo || item.kind == .document || item.kind == .video {
                    if item.expires != nil { Button { vault.setExpiry(item.id, expires: nil) } label: { Label(L("No expiry reminders"), systemImage: "bell.slash") } }
                    else if item.kind == .photo, let d = vault.data(for: item) { Button { readExpiry(item.id, d) } label: { Label(L("Read the expiry date"), systemImage: "calendar.badge.clock") } }
                }
                if item.kind == .photo || item.kind == .document || item.kind == .video {
                    let inPack = TravelPack.belongs(title: item.title, expires: item.expires, chosen: item.travel)
                    Button { vault.setTravel(item.id, !inPack) } label: { Label(L(inPack ? "Take out of the travel pack" : "Add to the travel pack"), systemImage: "airplane") }
                }
                if item.kind == .note || item.kind == .secret { Button { edit(item) } label: { Label(L("Change"), systemImage: "pencil") } }
                Button(role: .destructive) { vault.delete(item); thumbs[item.id] = nil; HandyHaptics.light(); toast = L("Deleted. It's under Recently deleted, below, for 30 days.") } label: { Label(L("Delete"), systemImage: "trash") }
            } label: { Image(systemName: "ellipsis.circle").accessibilityLabel(L("More")).font(.nunito(size: 20)).foregroundStyle(HandyColor.textSecondary) }
        }
        .padding(HandySpacing.s12)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .contentShape(Rectangle())
        .onTapGesture { open(item) }
    }

    private func edit(_ item: VaultStore.Item) { draftTitle = item.title; draftText = item.text; editing = item }
    /// What was typed is kept when the sheet closes, and when the app is left with it open.
    private func commitEdit() {
        guard let e = editing else { return }
        if draftTitle != e.title || draftText != e.text { vault.edit(e.id, title: draftTitle, text: draftText) }
        editing = nil; draftTitle = ""; draftText = ""
    }

    @ViewBuilder private var deletedCard: some View {
        if !vault.deleted.isEmpty {
            DisclosureGroup(isExpanded: $showDeleted) {
                VStack(spacing: HandySpacing.s8) {
                    ForEach(vault.deleted) { item in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(item.title).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                            Text(String(format: L("Shredded in %d days"), max(0, Int((VaultStore.keepDays - Date().timeIntervalSince(item.deletedAt ?? Date()) / 86_400).rounded(.up))))).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                            HStack(spacing: HandySpacing.s8) {
                                Button(L("Put it back")) { vault.restore(item); HandyHaptics.success() }.compactButton().accessibilityIdentifier("vault-restore")
                                Button(L("Shred now"), role: .destructive) { shredding = item }.textButton().font(HandyFont.caption)
                            }
                        }.frame(maxWidth: .infinity, alignment: .leading)
                    }
                }.padding(.top, HandySpacing.s8)
            } label: { Label("\(L("Recently deleted")) (\(vault.deleted.count))", systemImage: "trash").font(HandyFont.caption) }
                .tint(HandyColor.accent).cardStyle(padding: HandySpacing.s12).accessibilityIdentifier("vault-deleted")
        }
    }

    private func thumb(_ item: VaultStore.Item) -> UIImage? {
        if let t = thumbs[item.id] { return t }
        // Load deferred, not inline during list layout (which re-decrypted every uncached photo while
        // scrolling). Decryption is main-actor-bound (VaultStore), but we yield first so it doesn't
        // block the layout pass, and the UIImage decode + resize runs off the main thread.
        Task { @MainActor in
            guard thumbs[item.id] == nil, !loadingThumbs.contains(item.id) else { return }
            loadingThumbs.insert(item.id)
            await Task.yield()
            if let d = vault.data(for: item) {
                let img = await Task.detached(priority: .userInitiated) { UIImage(data: d)?.resized(maxDimension: 160) }.value
                if let img { thumbs[item.id] = img }
            }
            loadingThumbs.remove(item.id)
        }
        return nil
    }

    private func open(_ item: VaultStore.Item) {
        switch item.kind {
        case .photo, .document, .video: viewing = item
        case .secret: if revealed.contains(item.id) { revealed.remove(item.id) } else { revealed.insert(item.id) }
        case .note: edit(item)
        }
    }

    /// A photo of a passport, licence, visa or card: read what it is and when it runs out, then set the reminders.
    private func readExpiry(_ id: UUID, _ data: Data) {
        Task {
            let found = await Task.detached(priority: .utility) { () -> (name: String?, expires: Date?) in
                guard let img = UIImage(data: data) else { return (nil, nil) }
                return VaultExpiry.read(ChainText.documentText(DocEngine.recognize(img)))
            }.value
            guard let exp = found.expires, exp > Date() else { return }
            vault.setExpiry(id, expires: exp, name: found.name)
            _ = await NotifyPermission.ensure()
            toast = "\(found.name ?? L("Document")): \(L("expires")) \(exp.formatted(date: .abbreviated, time: .omitted)). \(L("Reminders set 6 months and 1 month before."))"
        }
    }

    private func copySecret(_ s: String) {
        UIPasteboard.general.setItems([[UTType.utf8PlainText.identifier: s]], options: [.expirationDate: Date().addingTimeInterval(30), .localOnly: true])
        toast = L("Copied — clears from the clipboard in 30 s"); HandyHaptics.success()
    }

    /// 30 Nov (Manan: swipe-select several at once, and "it was still visible in Photos"): any number of photos and
    /// videos in one go — the picker's own swipe picks a run of them — locked one by one with a running count, then
    /// taken out of Photos together (one iPhone confirmation for all of them), and the message says what happened.
    private func importMedia(_ items: [PhotosPickerItem]) {
        guard !items.isEmpty else { return }
        photoItems = []
        Task {
            var saved: [String] = [], failed = 0
            await MainActor.run { importing = (0, items.count) }
            for (i, item) in items.enumerated() {
                guard let data = await item.loadData() else { failed += 1; continue }
                let isVideo = item.supportedContentTypes.contains { $0.conforms(to: .movie) }
                let ext = item.supportedContentTypes.first { $0.conforms(to: isVideo ? .movie : .image) }?.preferredFilenameExtension ?? (isVideo ? "mov" : "jpg")
                let when = Date().formatted(date: .abbreviated, time: .shortened)
                let id = await vault.keepBlob(data, kind: isVideo ? .video : .photo, title: "\(L(isVideo ? "Video" : "Photo")) · \(when)", ext: ext)
                let ok: Bool = await MainActor.run {
                    if let id, !isVideo, items.count <= 5 { readExpiry(id, data) }
                    importing = (i + 1, items.count)
                    return id != nil
                }
                if ok, let lid = item.itemIdentifier { saved.append(lid) } else if !ok { failed += 1 }
            }
            let locked = items.count - failed
            await MainActor.run { importing = nil; if locked > 0 { HandyHaptics.success() } }
            let what = locked == 1 ? L("1 item") : String(format: L("%d items"), locked)
            guard moveOriginal, !saved.isEmpty else {
                await MainActor.run {
                    toast = failed > 0 ? String(format: L("Locked %@. %d couldn't be read from Photos — try those again."), what, failed) : String(format: L("Locked %@."), what)
                }
                return
            }
            let status = await PHPhotoLibrary.requestAuthorization(for: .readWrite)
            guard status == .authorized || status == .limited else {
                await MainActor.run { toast = L("Saved in the Vault, but it's still in Photos: Tenzy needs Photos access to take it out. Settings › Tenzy › Photos.") }; return
            }
            // A Live Photo, a slow-motion clip or an edited one is in the Vault as a plain file: its original stays in Photos.
            var fine: [String] = []
            PHAsset.fetchAssets(withLocalIdentifiers: saved, options: nil).enumerateObjects { a, _, _ in if !Shrinker.losesAsAFile(a) { fine.append(a.localIdentifier) } }
            let whole = fine, left = saved.count - fine.count, assets = PHAsset.fetchAssets(withLocalIdentifiers: whole, options: nil)
            // Say what really happened: iPhone asks the person, and they can say no.
            var gone = false
            if assets.count > 0 {
                let done: Void? = try? await PHPhotoLibrary.shared().performChanges { PHAssetChangeRequest.deleteAssets(assets) }
                gone = done != nil
            }
            await MainActor.run {
                if gone { toast = String(format: L("Locked %@ in the Vault and took them out of Photos."), what); DeletedNote.show(.photos) }
                else { toast = String(format: L("Locked %@ in the Vault. Still in Photos — the delete wasn't confirmed."), what) }
                if left > 0 { toast = (whole.isEmpty ? String(format: L("Locked %@."), what) : toast ?? "") + " " + String(format: L("%d also stay in Photos: Live Photos, slow motion and edited ones would lose something."), left) }
                if failed > 0 { toast = (toast ?? "") + " " + String(format: L("%d couldn't be read — try those again."), failed) }
            }
        }
    }
}

/// A note or secret, read in full and changed. Closing it keeps what was typed.
private struct VaultNoteSheet: View {
    let secret: Bool
    @Binding var title: String
    @Binding var text: String
    let done: () -> Void
    var body: some View {
        NavigationStack {
            VStack(spacing: HandySpacing.s12) {
                TextField(L("Title"), text: $title).textFieldStyle(.handy)
                TextEditor(text: $text).font(secret ? .system(.body, design: .monospaced) : HandyFont.body)
                    .autocorrectionDisabled(secret).textInputAutocapitalization(secret ? .never : .sentences)
                    .scrollContentBackground(.hidden).padding(HandySpacing.s8)
                    .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                    .accessibilityIdentifier("vault-note-text")
            }
            .padding(HandySpacing.s16)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done"), action: done) } }
        }
    }
}

extension VaultView {
    static func isVideo(_ ext: String) -> Bool { ["mov", "mp4", "m4v", "3gp", "avi"].contains(ext.lowercased()) }
    /// A file's name for the list: its own name, unless that's a meaningless code (a long id like 8BD61237-6442-…).
    static func niceTitle(_ name: String, ext: String) -> String {
        let code = name.range(of: "^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-", options: .regularExpression) != nil || (name.count >= 16 && !name.contains(" ") && name.filter(\.isLetter).count < name.count / 3)
        guard code || name.isEmpty else { return name }
        let kind = isVideo(ext) ? L("Video") : ext.lowercased() == "pdf" ? "PDF" : ["jpg", "jpeg", "png", "heic"].contains(ext.lowercased()) ? L("Picture") : L("File")
        return "\(kind) · \(Date().formatted(date: .abbreviated, time: .shortened))"
    }
}

/// Camera (photo or video) that hands back the data without ever writing to the camera roll.
private struct VaultCamera: UIViewControllerRepresentable {
    let done: (Data?, Bool) -> Void
    func makeUIViewController(context: Context) -> UIImagePickerController {
        let p = UIImagePickerController()
        if UIImagePickerController.isSourceTypeAvailable(.camera) {
            p.sourceType = .camera
            p.mediaTypes = [UTType.image.identifier, UTType.movie.identifier]
            p.videoQuality = .typeHigh
        }
        p.delegate = context.coordinator
        return p
    }
    func updateUIViewController(_ vc: UIImagePickerController, context: Context) {}
    func makeCoordinator() -> Coord { Coord(done: done) }
    final class Coord: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let done: (Data?, Bool) -> Void
        init(done: @escaping (Data?, Bool) -> Void) { self.done = done }
        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            if let url = info[.mediaURL] as? URL {
                let d = try? Data(contentsOf: url); try? FileManager.default.removeItem(at: url)   // the temp recording goes
                done(d, true); return
            }
            let img = (info[.originalImage] as? UIImage)?.normalizedUp()
            done(img?.jpegData(compressionQuality: 0.92), false)
        }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { done(nil, false) }
    }
}

/// One Vault item on screen: a photo, a video or a song with real playback controls, a PDF or document in Quick Look — or,
/// when it truly can't be shown, exactly why, with Export and Tell the developer. Always a Close button. The decrypted copy
/// is a temp file of its own, deleted when this closes (and when the Vault locks or the app is left).
struct VaultViewer: View {
    let item: VaultStore.Item
    @ObservedObject var vault: VaultStore
    let close: () -> Void
    enum Phase: Equatable { case opening, ready(VaultOpen.Ready), failed(VaultOpen.Failure) }
    @State private var phase: Phase = .opening
    @State private var started = Date()
    @State private var player: AVPlayer?
    @State private var played = 0.0
    @State private var picture: UIImage?
    @State private var observer: Any?

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: HandySpacing.s12) {
                PageCloseButton(id: "vault-viewer-close") { close() }
                Text(item.title).font(HandyFont.bodyStrong).foregroundStyle(.white).lineLimit(1)
                Spacer(minLength: 0)
                if case .ready = phase, let f = vault.shareable(item) {
                    ShareButton(item: f) { Image(systemName: "square.and.arrow.up").foregroundStyle(.white).padding(10).background(.ultraThinMaterial, in: Circle()) }.shareTarget()
                }
            }
            .padding(.horizontal, HandySpacing.s16).padding(.vertical, HandySpacing.s8)
            content.frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .background(Color.black.ignoresSafeArea())
        .task { await load() }
        .onDisappear { stop() }
    }

    @ViewBuilder private var content: some View {
        switch phase {
        case .opening:
            TimelineView(.periodic(from: started, by: 1)) { t in
                VStack(spacing: HandySpacing.s8) {
                    BusySpinner().tint(.white)
                    Text("\(L("Opening")) · \(Int(t.date.timeIntervalSince(started))) s").font(HandyFont.caption).foregroundStyle(.white.opacity(0.8))
                }
            }.accessibilityIdentifier("vault-viewer-opening")
        case .ready(let r):
            switch r.show {
            case .player:
                ZStack(alignment: .bottom) {
                    if let player { VideoPlayer(player: player).accessibilityIdentifier("vault-viewer-player") }
                    // How far it has played, so a test (and a person) can see it's really playing.
                    Text(String(format: "%.1f s", played)).font(HandyFont.micro).foregroundStyle(.white.opacity(0.01))
                        .accessibilityIdentifier("vault-viewer-time").accessibilityValue(String(format: "%.1f", played))
                }
            case .picture:
                if let picture { Image(uiImage: picture).resizable().scaledToFit().accessibilityIdentifier("vault-viewer-picture") }
            case .quickLook:
                // PDFs in PDFKit: Quick Look inside a sheet drew a blank grey page on the simulator (26 Dec matrix run).
                if r.ext == "pdf" { VaultPDF(url: r.url).accessibilityIdentifier("vault-viewer-doc") }
                else { VaultQuickLook(url: r.url).accessibilityIdentifier("vault-viewer-doc") }
            }
        case .failed(let f):
            ScrollView {
                VStack(spacing: HandySpacing.s16) {
                    Image(systemName: "exclamationmark.triangle.fill").font(.nunito(size: 40)).foregroundStyle(HandyColor.amber).padding(.top, HandySpacing.s32)
                    Text(L("This one didn't open")).font(HandyFont.title).foregroundStyle(.white)
                    Text(f.why).font(HandyFont.body).foregroundStyle(.white.opacity(0.85)).multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("vault-viewer-why")
                    if f.canExport, let file = vault.shareable(item) {
                        ShareButton(item: file) { Label(L("Export to another app"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }
                            .primaryButton().accessibilityIdentifier("vault-viewer-export")
                    }
                    Button { tellDeveloper(f) } label: { Label(L("Tell the developer"), systemImage: "envelope.fill").frame(maxWidth: .infinity) }
                        .secondaryButton().accessibilityIdentifier("vault-viewer-tell")
                    Button(L("Close")) { close() }.textButton().accessibilityIdentifier("vault-viewer-close-bottom")
                }.padding(HandySpacing.gutter)
            }.accessibilityIdentifier("vault-viewer-failed")
        }
    }

    private func load() async {
        guard phase == .opening else { return }
        guard let s = vault.sealed(for: item) else { phase = .failed(vault.unlocked ? .missing : .locked); return }
        switch await VaultOpen.prepare(sealed: s.url, key: s.key, storedExt: item.fileExt, id: item.id) {
        case .failure(let f): phase = .failed(f)
        case .success(let r):
            switch r.show {
            case .player:
                let asset = AVURLAsset(url: r.url)
                let playable = (try? await asset.load(.isPlayable)) ?? false
                guard playable, !VaultOpen.unplayable.contains(r.ext) else { phase = .failed(.unsupported(r.ext)); return }
                let p = AVPlayer(playerItem: AVPlayerItem(asset: asset))
                observer = p.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 4), queue: .main) { t in played = t.seconds }
                player = p; phase = .ready(r); p.play()
            case .picture:
                let img = await Task.detached(priority: .userInitiated) { UIImage(contentsOfFile: r.url.path)?.preparingForDisplay() }.value
                if let img { picture = img; phase = .ready(r) }
                else if QLPreviewController.canPreview(r.url as NSURL) { phase = .ready(VaultOpen.Ready(url: r.url, ext: r.ext, show: .quickLook, bytes: r.bytes)) }
                else { phase = .failed(.unsupported(r.ext)) }
            case .quickLook:
                phase = QLPreviewController.canPreview(r.url as NSURL) ? .ready(r) : .failed(.unsupported(r.ext))
            }
        }
    }

    private func stop() {
        if let observer { player?.removeTimeObserver(observer) }
        player?.pause(); player = nil; observer = nil; picture = nil
        if case .ready(let r) = phase { try? FileManager.default.removeItem(at: r.url.deletingLastPathComponent()) }
    }

    private func tellDeveloper(_ f: VaultOpen.Failure) {
        let body = VaultOpen.report(kind: item.kind.rawValue, ext: item.fileExt ?? "", bytes: item.bytes, failure: f.code, version: CrashReports.version, os: UIDevice.current.systemVersion)
        var c = URLComponents(); c.scheme = "mailto"; c.path = SUPPORT_EMAIL
        c.queryItems = [URLQueryItem(name: "subject", value: "Tenzy iOS \(CrashReports.version): a Vault item didn't open"), URLQueryItem(name: "body", value: body)]
        if let u = c.url { UIApplication.shared.open(u) }
    }
}

private struct VaultPDF: UIViewRepresentable {
    let url: URL
    func makeUIView(context: Context) -> PDFView {
        let v = PDFView(); v.autoScales = true; v.displayMode = .singlePageContinuous; v.displayDirection = .vertical
        v.backgroundColor = .black; v.document = Guarded.pdf(url: url); return v
    }
    func updateUIView(_ v: PDFView, context: Context) {}
}

private struct VaultQuickLook: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> QLPreviewController { let c = QLPreviewController(); c.dataSource = context.coordinator; return c }
    func updateUIViewController(_ c: QLPreviewController, context: Context) {}
    func makeCoordinator() -> Coord { Coord(url: url) }
    final class Coord: NSObject, QLPreviewControllerDataSource {
        let url: URL; init(url: URL) { self.url = url }
        func numberOfPreviewItems(in controller: QLPreviewController) -> Int { 1 }
        func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> QLPreviewItem { url as NSURL }
    }
}

/// Export any vault blob with its original extension.
struct TextFileOrData: Transferable {
    let data: Data
    let ext: String
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .data) { item in
            let url = FileManager.default.temporaryDirectory.appendingPathComponent("vault-export-\(UUID().uuidString.prefix(6))").appendingPathExtension(item.ext)
            try item.data.write(to: url)
            return SentTransferredFile(url)
        }
    }
}

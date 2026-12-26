import Foundation
import CryptoKit
import Security
import LocalAuthentication

/// Real encryption for the Vault: every item is sealed with AES-GCM under a 256-bit key that lives
/// only in this device's Keychain and can only be read after Face ID / Touch ID / passcode
/// (after first unlock, this device only, behind Face ID / passcode; see unlockKey). No passcode → no vault.
/// Backups and other devices never see a usable key, so the files are noise anywhere else.
enum VaultCrypto {
    static let service = "com.tenzy.vault.key"
    static let account = "master"

    enum VaultError: LocalizedError {
        case noPasscode, cancelled, keychain(OSStatus), corrupt
        var errorDescription: String? {
            switch self {
            case .noPasscode: return "Set a device passcode (Settings › Face ID & Passcode) to use the Vault."
            case .cancelled: return "Unlock was cancelled."
            case .keychain(let s): return "Keychain error \(s)."
            case .corrupt: return "This item couldn't be decrypted."
            }
        }
    }

    // MARK: key management

    /// Authenticate an LAContext exactly once, via a single Face ID / Touch ID / passcode prompt.
    private static func authenticate(_ ctx: LAContext, reason: String) async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in  // waits: a person
            ctx.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason) { ok, error in
                if ok { cont.resume() }
                else if let e = error as? LAError, e.code == .userCancel || e.code == .appCancel || e.code == .systemCancel {
                    cont.resume(throwing: VaultError.cancelled)
                } else { cont.resume(throwing: VaultError.cancelled) }
            }
        }
    }

    /// Fetches the vault key, prompting for biometrics/passcode ONCE; creates it on first use.
    /// The context is authenticated up front and reused for the keychain operation, so the user sees
    /// a single prompt instead of one per keychain access.
    static func unlockKey(reason: String = "Unlock your vault") async throws -> SymmetricKey {
        let ctx = LAContext()
        ctx.localizedReason = reason
        ctx.touchIDAuthenticationAllowableReuseDuration = 10   // reuse this auth for quick follow-ups
        var err: NSError?
        guard ctx.canEvaluatePolicy(.deviceOwnerAuthentication, error: &err) else { throw VaultError.noPasscode }

        // One prompt, here. The keychain read/write below reuses this authenticated context and does
        // NOT pass kSecUseOperationPrompt, so iOS does not evaluate biometrics a second time.
        try await authenticate(ctx, reason: reason)

        // 26 Dec: the first key was kept "only while a passcode is set": turning the passcode off made iOS delete it, and
        // every vault item with it. The same key bytes now live in a second item, kept after first unlock on this device
        // only, still behind Face ID / passcode. The old item is never deleted (nothing needs re-sealing: same key).
        switch read(account2, ctx) {
        case .success(let k): return k
        case .failure(let e): if case .keychain(let st) = e, st == errSecItemNotFound {} else { throw e }
        }
        switch read(account, ctx) {
        case .success(let k):
            _ = add(k.withUnsafeBytes { Data($0) }, ctx)        // best effort: the old item still works if this fails
            return k
        case .failure(let e):
            guard case .keychain(let st) = e, st == errSecItemNotFound else { throw e }
            let key = SymmetricKey(size: .bits256)
            let st2 = add(key.withUnsafeBytes { Data($0) }, ctx)
            guard st2 == errSecSuccess else { throw VaultError.keychain(st2) }
            return key
        }
    }

    static let account2 = "master-afu"
    /// The access class for the vault key: survives the passcode being turned off; never leaves this phone.
    static let keyAccessible = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly

    private static func read(_ acct: String, _ ctx: LAContext) -> Result<SymmetricKey, VaultError> {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: acct,
                                kSecReturnData as String: true, kSecUseAuthenticationContext as String: ctx]
        var out: CFTypeRef?
        let status = SecItemCopyMatching(q as CFDictionary, &out)
        switch status {
        case errSecSuccess:
            guard let d = out as? Data, d.count == 32 else { return .failure(.corrupt) }
            return .success(SymmetricKey(data: d))
        case errSecUserCanceled, errSecAuthFailed: return .failure(.cancelled)
        default: return .failure(.keychain(status))
        }
    }

    /// Add-only: never deletes or replaces a key that's there.
    private static func add(_ data: Data, _ ctx: LAContext) -> OSStatus {
        guard let ac = SecAccessControlCreateWithFlags(nil, keyAccessible, [.userPresence], nil) else { return -1 }
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: account2,
                                kSecValueData as String: data, kSecAttrAccessControl as String: ac, kSecUseAuthenticationContext as String: ctx]
        return SecItemAdd(q as CFDictionary, nil)
    }

    // MARK: sealing

    static func seal(_ plain: Data, with key: SymmetricKey) throws -> Data {
        let box = try AES.GCM.seal(plain, using: key)
        guard let combined = box.combined else { throw VaultError.corrupt }
        return combined
    }
    static func open(_ sealed: Data, with key: SymmetricKey) throws -> Data {
        guard let box = try? AES.GCM.SealedBox(combined: sealed) else { throw VaultError.corrupt }
        do { return try AES.GCM.open(box, using: key) } catch { throw VaultError.corrupt }
    }

    /// Overwrite then unlink — a best-effort shred for flash storage.
    static func shred(_ url: URL) {
        if let size = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size]) as? Int, size > 0, size < 50_000_000, let h = try? FileHandle(forWritingTo: url) {
            try? h.write(contentsOf: Data(count: size)); try? h.synchronize(); try? h.close()
        }
        try? FileManager.default.removeItem(at: url)
    }
}

/// The encrypted index + blobs on disk. Everything under Documents/Vault is ciphertext.
@MainActor final class VaultStore: ObservableObject {
    struct Item: Identifiable, Codable, Equatable {
        enum Kind: String, Codable { case note, secret, photo, document, video }
        var id = UUID()
        var kind: Kind
        var title: String
        var text: String = ""          // note body or secret value (encrypted with the index)
        var file: String? = nil        // encrypted blob filename for photo/document
        var fileExt: String? = nil     // original extension for documents
        var date = Date()
        var bytes: Int = 0
        var expires: Date? = nil       // for a passport, licence, visa, card — read from its photo
        var travel: Bool? = nil        // in the travel pack: true = added, false = taken out, nil = decided by what it is
        var deletedAt: Date? = nil     // in the Vault's own Recently deleted; shredded 30 days later
    }

    @Published private(set) var items: [Item] = []
    /// Deleted in the last 30 days, still encrypted, only seen in here.
    @Published private(set) var deleted: [Item] = []
    nonisolated static let keepDays = 30.0
    @Published private(set) var unlocked = false
    @Published var errorText: String?
    private var key: SymmetricKey?
    nonisolated static let dir: URL = {
        let d = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("Vault", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.complete])
        return d
    }()
    private let folder: URL
    private var indexURL: URL { folder.appendingPathComponent("index.enc") }
    init(folder: URL? = nil) { self.folder = folder ?? (Self.testMode ? Self.testDir : Self.dir); VaultOpen.clear() }

    /// UI tests only: a Vault of its own (never the real one) opened with a fixed key, since Face ID can't be answered there.
    nonisolated static var testMode: Bool { Launch.uitest && Launch.args.contains("-vaulttest") }
    nonisolated static let testDir: URL = {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("VaultUITest", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()

    func unlock() async {
        errorText = nil
        if Self.testMode {
            await open(with: SymmetricKey(data: Data(repeating: 7, count: 32)))
            if Launch.args.contains("-vaultseed"), items.isEmpty { await VaultSeed.fill(self) }
            return
        }
        do {
            // Face ID / passcode (the system sheet; does not block main). Unlock must be INSTANT.
            let k = try await VaultCrypto.unlockKey()
            await open(with: k)
        } catch { errorText = error.localizedDescription; unlocked = false }
    }

    /// Opens what's on disk with a key already in hand.
    func open(with k: SymmetricKey, now: Date = Date()) async {
            // Read + AES-GCM decrypt + JSON decode the index OFF the main thread so the unlock never
            // hangs the UI (defect-patterns #23 sync file read on main, #30 heavy work in a view Task).
            // Returns nil only when a present index can't be decrypted (corrupt); an empty array means
            // there is no index yet. (Sendable-clean: no error type crosses the task boundary.)
            let url = indexURL
            let loaded: [Item]? = await Task.detached(priority: .userInitiated) {
                guard let data = try? Data(contentsOf: url) else {
                    // No index yet is an empty vault; one that's there but can't be read is not, or the next save would empty it.
                    return FileManager.default.fileExists(atPath: url.path) ? nil : []
                }
                guard let plain = try? VaultCrypto.open(data, with: k) else { return nil }   // corrupt
                return (try? SafeList.decode([Item].self, from: plain, aside: nil)) ?? []
            }.value
            guard let loaded else { errorText = VaultCrypto.VaultError.corrupt.errorDescription; unlocked = false; return }
            key = k; unlocked = true
            items = loaded.filter { $0.deletedAt == nil }; deleted = loaded.filter { $0.deletedAt != nil }
            for old in deleted where now.timeIntervalSince(old.deletedAt ?? now) > Self.keepDays * 86_400 { shred(old) }
    }

    func lock() { key = nil; items = []; deleted = []; unlocked = false; VaultOpen.clear() }

    /// The sealed file and the key that opens it, for the viewer (nil while locked or for a note).
    func sealed(for item: Item) -> (url: URL, key: SymmetricKey)? {
        guard let key, let f = item.file else { return nil }
        return (folder.appendingPathComponent(f), key)
    }
    /// The item as a file another app can take; decrypted only when Share is tapped.
    func shareable(_ item: Item) -> VaultSealedFile? {
        sealed(for: item).map { VaultSealedFile(sealed: $0.url, key: $0.key, storedExt: item.fileExt, name: item.title) }
    }

    /// True when the list on disk opens again as what was written.
    @discardableResult private func persist() -> Bool {
        guard let key, let plain = try? JSONEncoder().encode(items + deleted), let sealed = try? VaultCrypto.seal(plain, with: key), (try? Self.put(sealed, indexURL)) != nil else { return false }
        return (try? Data(contentsOf: indexURL)).flatMap { try? VaultCrypto.open($0, with: key) } == plain
    }
    /// How a file gets onto the disk; tests put one here that stops halfway.
    nonisolated(unsafe) static var put: @Sendable (Data, URL) throws -> Void = { try $0.write(to: $1, options: [.completeFileProtection, .atomic]) }
    /// Locks `data` away and opens it again: only when exactly the same bytes come back does it count. The name of its file, or nil with nothing left behind.
    nonisolated private static func store(_ data: Data, _ key: SymmetricKey, _ folder: URL) -> String? {
        let name = UUID().uuidString + ".enc", url = folder.appendingPathComponent(name)
        let wrote: Bool = autoreleasepool { guard let sealed = try? VaultCrypto.seal(data, with: key) else { return false }; return (try? put(sealed, url)) != nil }
        let same: Bool = wrote && autoreleasepool { (try? Data(contentsOf: url, options: .mappedIfSafe)).flatMap { try? VaultCrypto.open($0, with: key) } == data }
        if !same { try? FileManager.default.removeItem(at: url); return nil }
        return name
    }
    /// Into the list; out again, file and all, when the list can't be saved.
    private func enter(_ name: String, _ data: Data, kind: Item.Kind, title: String, ext: String?) -> UUID? {
        let item = Item(kind: kind, title: title, file: name, fileExt: ext, bytes: data.count)
        items.insert(item, at: 0); if persist() { return item.id }
        items.removeAll { $0.id == item.id }; try? FileManager.default.removeItem(at: folder.appendingPathComponent(name)); return nil
    }
    /// The same as `addBlob`, off the screen's own thread: for photos and films whose originals are deleted afterwards.
    func keepBlob(_ data: Data, kind: Item.Kind, title: String, ext: String?) async -> UUID? {
        guard let key else { return nil }
        let folder = folder; guard let name = await Task.detached(priority: .userInitiated, operation: { Self.store(data, key, folder) }).value else { return nil }
        guard unlocked else { try? FileManager.default.removeItem(at: folder.appendingPathComponent(name)); return nil }      // locked meanwhile: the list isn't open
        return enter(name, data, kind: kind, title: title, ext: ext)
    }

    func addNote(title: String, text: String) { items.insert(Item(kind: .note, title: title.isEmpty ? L("Note") : title, text: text), at: 0); persist() }
    func addSecret(title: String, value: String) { items.insert(Item(kind: .secret, title: title.isEmpty ? L("Secret") : title, text: value), at: 0); persist() }

    @discardableResult func addBlob(_ data: Data, kind: Item.Kind, title: String, ext: String?) -> UUID? {
        guard let key, let name = Self.store(data, key, folder) else { return nil }
        return enter(name, data, kind: kind, title: title, ext: ext)
    }

    /// Name it and set when it runs out; reminders follow (6 months and 1 month before).
    func setExpiry(_ id: UUID, expires: Date?, name: String? = nil) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        items[i].expires = expires
        if let name, ["Photo", "Camera photo"].contains(items[i].title) || items[i].title.hasPrefix("IMG_") { items[i].title = name }
        persist()
        VaultExpiry.schedule(id: id, expires: expires)
    }

    func setTravel(_ id: UUID, _ on: Bool) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        items[i].travel = on
        persist()
    }

    func data(for item: Item) -> Data? {
        guard let key, let f = item.file, let sealed = try? Data(contentsOf: folder.appendingPathComponent(f)) else { return nil }
        return try? VaultCrypto.open(sealed, with: key)
    }

    /// Out of the list, but kept (still encrypted) for 30 days in the Vault's own Recently deleted. Until 23 Dec one tap
    /// in a menu shredded it on the spot, with no way back.
    func delete(_ item: Item) {
        guard var gone = items.first(where: { $0.id == item.id }) else { return }
        VaultExpiry.schedule(id: item.id, expires: nil)
        gone.deletedAt = Date(); items.removeAll { $0.id == item.id }; deleted.insert(gone, at: 0); persist()
    }
    func restore(_ item: Item) {
        guard var back = deleted.first(where: { $0.id == item.id }) else { return }
        back.deletedAt = nil; deleted.removeAll { $0.id == item.id }; items.insert(back, at: 0); persist()
        if let e = back.expires { VaultExpiry.schedule(id: back.id, expires: e) }
    }
    /// Gone for good: the file is written over, then removed.
    func shred(_ item: Item) {
        if let f = item.file { VaultCrypto.shred(folder.appendingPathComponent(f)) }
        deleted.removeAll { $0.id == item.id }; persist()
    }

    /// A note or secret as it was changed.
    func edit(_ id: UUID, title: String, text: String) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        items[i].title = title.trimmingCharacters(in: .whitespaces).isEmpty ? items[i].title : title; items[i].text = text; persist()
    }
    func rename(_ id: UUID, _ title: String) {
        guard let i = items.firstIndex(where: { $0.id == id }), !title.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        items[i].title = title; persist()
    }

    /// By name or by what a note says. A secret is found by its name only, never by its value.
    nonisolated static func find(_ q: String, in items: [Item]) -> [Item] {
        let words = q.split(separator: " ").map(String.init); guard !words.isEmpty else { return items }
        return items.filter { i in words.allSatisfy { w in i.title.localizedStandardContains(w) || (i.kind == .note && i.text.localizedStandardContains(w)) } }
    }

    var totalBytes: Int { items.reduce(0) { $0 + $1.bytes + $1.text.utf8.count } }
}

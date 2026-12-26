import Foundation
import CryptoKit
import CommonCrypto
import Security
import UserNotifications

/// My Day — a private diary of how each day went. Logging is instant and needs no password (Good / Bad,
/// or a voice note); reading the past needs the diary's own PIN (or Face ID once set up). Everything is
/// encrypted on the phone with a key kept in the Keychain, never uploaded. A daily reminder can ask
/// "How was your day?" with Good / Bad buttons right on the notification.
enum DayDiary {
    enum Mood: String, Codable { case good, bad }

    struct Note: Codable, Equatable, Identifiable {
        var id = UUID()
        var at: Date
        var mood: Mood
        var audio: String?          // encrypted file name in the diary folder
        var seconds: Double = 0
        var transcript: String?
    }

    struct Day: Codable, Equatable {
        var key: String             // yyyy-MM-dd, the phone's own calendar day
        var mood: Mood
        var notes: [Note] = []
        var updated: Date
        /// 1 very hard, 2 hard, 4 good, 5 great; nil when only the one tap was made.
        var level: Int?
        var did: [String]?
    }

    // MARK: - Calendar keys (pure)

    /// The day a mood belongs to: before 4 in the morning it's still last night (11 Dec, Manan's iPhone at 12:52 AM:
    /// the diary asked about Friday, a day that had barely started). Pure.
    static func diaryDay(_ now: Date = Date(), cal: Calendar = .current) -> Date {
        cal.component(.hour, from: now) < 4 ? (cal.date(byAdding: .day, value: -1, to: now) ?? now) : now
    }

    static func key(_ d: Date, cal: Calendar = .current) -> String {
        let c = cal.dateComponents([.year, .month, .day], from: d)
        return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    /// The weeks of a month for a calendar grid: nil = blank cell before the 1st / after the last day.
    static func monthGrid(year: Int, month: Int, cal: Calendar = .current) -> [[Int?]] {
        guard let first = cal.date(from: DateComponents(year: year, month: month, day: 1)),
              let days = cal.range(of: .day, in: .month, for: first)?.count else { return [] }
        let lead = (cal.component(.weekday, from: first) - cal.firstWeekday + 7) % 7
        var cells: [Int?] = Array(repeating: nil, count: lead) + (1...days).map { Optional($0) }
        while cells.count % 7 != 0 { cells.append(nil) }
        return stride(from: 0, to: cells.count, by: 7).map { Array(cells[$0..<$0 + 7]) }
    }

    /// Good and bad days in a set of days, for the month's summary line.
    static func tally(_ days: [Day]) -> (good: Int, bad: Int) {
        (days.filter { $0.mood == .good }.count, days.filter { $0.mood == .bad }.count)
    }

    /// The days in a row (ending today or yesterday) that were logged at all.
    static func streak(_ keys: Set<String>, today: Date = Date(), cal: Calendar = .current) -> Int {
        var d = today
        if !keys.contains(key(d, cal: cal)) { d = cal.date(byAdding: .day, value: -1, to: d) ?? d }
        var n = 0
        while keys.contains(key(d, cal: cal)) { n += 1; d = cal.date(byAdding: .day, value: -1, to: d) ?? d }
        return n
    }

    /// The day a yyyy-MM-dd key stands for (the reverse of `key`). Pure; nil on a malformed key.
    static func parseKey(_ key: String, cal: Calendar = .current) -> Date? {
        let p = key.split(separator: "-")
        guard p.count == 3, let y = Int(p[0]), let m = Int(p[1]), let d = Int(p[2]) else { return nil }
        return cal.date(from: DateComponents(year: y, month: m, day: d))
    }

    /// What the days logged so far add up to — shown inside the locked Review so looking back gives
    /// something back, not just a wall of colour. A flame streak, how many days were good, and (once there
    /// are enough days) the weekday that tends to go best or worst. Pure and deterministic: inject a
    /// calendar and `today` in tests.
    struct Insight: Equatable {
        var total: Int
        var good: Int
        var streak: Int
        var brightWeekday: Int?   // Calendar weekday 1–7 that stands out as mostly good, when one clearly does
        var hardWeekday: Int?     // 1–7 that stands out as mostly hard, when one clearly does
        var goodPct: Int { total == 0 ? 0 : Int((Double(good) / Double(total) * 100).rounded()) }
    }

    static func insight(_ days: [Day], today: Date = Date(), cal: Calendar = .current) -> Insight {
        let good = days.filter { $0.mood == .good }.count
        var total: [Int: Int] = [:], goodBy: [Int: Int] = [:]
        for d in days {
            guard let date = parseKey(d.key, cal: cal) else { continue }
            let wd = cal.component(.weekday, from: date)
            total[wd, default: 0] += 1
            if d.mood == .good { goodBy[wd, default: 0] += 1 }
        }
        // A weekday only "stands out" once there are a handful of days overall, that weekday has been seen
        // at least twice, and its lean is real (mostly good, or mostly hard).
        var bright: Int?, hard: Int?
        if days.count >= 5 {
            var bestRatio = -1.0, worstRatio = 2.0
            for (wd, n) in total where n >= 2 {
                let r = Double(goodBy[wd] ?? 0) / Double(n)
                if r > bestRatio { bestRatio = r; bright = wd }
                if r < worstRatio { worstRatio = r; hard = wd }
            }
            if bestRatio < 0.6 { bright = nil }     // no day is clearly good
            if worstRatio > 0.4 { hard = nil }      // no day is clearly hard
            if bright == hard { bright = nil; hard = nil }   // the same day can't be both
        }
        return Insight(total: days.count, good: good,
                       streak: streak(Set(days.map { $0.key }), today: today, cal: cal),
                       brightWeekday: bright, hardWeekday: hard)
    }

    static func message(for mood: Mood) -> String {
        L(mood == .good ? "Saved. We hope tomorrow is just as beautiful." : "Saved. We hope tomorrow is kinder to you.")
    }

    // MARK: - PIN and recovery (hashes only, never the PIN itself)

    static func hash(_ secret: String, salt: Data) -> Data {
        let normalized = secret.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().folding(options: .diacriticInsensitive, locale: nil)
        var out = Data(count: 32)
        let pw = Array(normalized.utf8).map { Int8(bitPattern: $0) }
        _ = out.withUnsafeMutableBytes { o in
            salt.withUnsafeBytes { s in
                CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), pw, pw.count,
                                     s.bindMemory(to: UInt8.self).baseAddress, salt.count,
                                     CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), 120_000,
                                     o.bindMemory(to: UInt8.self).baseAddress, 32)
            }
        }
        return out
    }

    /// A PIN people can remember but not one a stranger guesses first.
    static func pinProblem(_ pin: String) -> String? {
        guard pin.count >= 4, pin.count <= 8, pin.allSatisfy(\.isNumber) else { return "Use 4 to 8 numbers." }
        if Set(pin).count == 1 { return "Too easy to guess — avoid one digit repeated." }
        let digits = pin.compactMap(\.wholeNumberValue)
        let up = zip(digits, digits.dropFirst()).allSatisfy { $1 == $0 + 1 }
        let down = zip(digits, digits.dropFirst()).allSatisfy { $1 == $0 - 1 }
        if up || down { return "Too easy to guess — avoid 1234-style runs." }
        return nil
    }

    static let questions = [
        "The street you grew up on",
        "Your first pet's name",
        "Your childhood best friend's first name",
        "The city where your parents met",
        "Your favourite teacher's last name",
        "A food you hated as a child",
    ]

    // MARK: - Reminder

    static let category = "DAYDIARY"
    static let goodAction = "DAYDIARY_GOOD"
    static let badAction = "DAYDIARY_BAD"
    static let reminderID = "daydiary-evening"
    static let talkAction = "DAYDIARY_TALK"
    /// The "Saved" note after answering from the notification, with its own "add a short message" button.
    static let savedCategory = "DAYDIARY_SAVED"

    static func savedCategoryDef() -> UNNotificationCategory {
        UNNotificationCategory(identifier: savedCategory,
                               actions: [UNNotificationAction(identifier: talkAction, title: L("🎙 Add a short message"), options: [.foreground])],
                               intentIdentifiers: [], options: [])
    }

    static func registerCategory() -> UNNotificationCategory {
        UNNotificationCategory(identifier: category,
                               actions: [UNNotificationAction(identifier: goodAction, title: L("🟢 Good day"), options: []),
                                         UNNotificationAction(identifier: badAction, title: L("🔴 Bad day"), options: []),
                                         UNNotificationAction(identifier: talkAction, title: L("🎙 Tell me about it"), options: [.foreground])],
                               intentIdentifiers: [], options: [])
    }

    static func scheduleReminder(hour: Int, minute: Int) {
        let c = UNMutableNotificationContent()
        c.title = L("How was your day?")
        // iOS only shows a notification's buttons when it's pressed and held (or pulled down) — so say so plainly
        // (Manan, 22 Nov: "I thought you were going to build happy/sad into the notification itself?").
        c.body = LF("Press and hold for %1$@ or %2$@ — no need to open the app. Only you can read it back.", L("🟢 Good day"), L("🔴 Bad day"))
        c.sound = .default
        c.categoryIdentifier = category
        c.userInfo = ["open": "daydiary"]
        let trigger = UNCalendarNotificationTrigger(dateMatching: DateComponents(hour: hour, minute: minute), repeats: true)
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [reminderID])
        center.add(UNNotificationRequest(identifier: reminderID, content: c, trigger: trigger))
    }

    /// Answered from the notification without opening the app: a quiet "saved" note back.
    static func confirm(_ mood: Mood) {
        let c = UNMutableNotificationContent()
        c.title = L(mood == .good ? "Saved — a good day 🟢" : "Saved — a hard day 🔴")
        c.body = message(for: mood) + " " + L("Press and hold to add a short message about it — or leave it there.")
        c.categoryIdentifier = savedCategory
        c.userInfo = ["open": "daydiary"]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "daydiary-saved-\(UUID().uuidString)", content: c, trigger: nil))
    }

    static func cancelReminder() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [reminderID])
    }
}

/// The diary on disk: one encrypted file per day plus encrypted recordings, in Application Support with
/// complete file protection. The data key lives in the Keychain (this device only, after first unlock), so
/// logging from a notification works without the PIN; reading back is gated by the PIN in the app.
final class DiaryStore {
    static let shared = DiaryStore()

    private let fm = FileManager.default
    private let service = "com.tenzy.daydiary"
    let folder: URL

    init(folder: URL? = nil) {
        let base = folder ?? fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("DayDiary", isDirectory: true)
        self.folder = base
        try? fm.createDirectory(at: base, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
    }

    // MARK: key

    /// The data key, made once and kept: in the Keychain, or — only if the Keychain refuses (it can on some
    /// test hosts) — in a protected file beside the diary, so a key is never silently replaced (which would
    /// make every earlier day unreadable).
    /// 22 Dec: "not there" and "locked right now" were treated alike. A diary reminder answered after a restart, before the
    /// phone's first unlock, deleted the real key and stored a new one. A key is now made only when there has never been one,
    /// and one that can't be read yet means "not now", never "start again".
    private var kept: SymmetricKey?
    private func key() -> SymmetricKey? {
        if let kept { return kept }
        let fileKey = folder.appendingPathComponent(".key")
        let found = Self.decide(keychain: keychainRead("datakey"), file: try? Data(contentsOf: fileKey), fileThere: fm.fileExists(atPath: fileKey.path))
        switch found {
        case .use(let d): kept = SymmetricKey(data: d); remember(d)
        case .wait: return nil
        case .make:
            let k = SymmetricKey(size: .bits256)
            let raw = k.withUnsafeBytes { Data($0) }
            remember(raw)
            guard keychainAdd("datakey", raw)
                    || (try? raw.write(to: fileKey, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])) != nil else { return nil }
            kept = k
        }
        return kept
    }

    enum KeyRead: Equatable { case found(Data), none, locked }
    enum KeyChoice: Equatable { case use(Data), make, wait }
    /// Which key to use. Never `.make` while one exists that only can't be read yet. (A new phone set up without the old key
    /// starts a new one; the old days stay on it untouched.)
    static func decide(keychain: KeyRead, file: Data?, fileThere: Bool) -> KeyChoice {
        if case .found(let d) = keychain, d.count == 32 { return .use(d) }
        if let file, file.count == 32 { return .use(file) }
        return keychain == .none && !fileThere ? .make : .wait
    }

    private func seal(_ d: Data) -> Data? { key().flatMap { k in try? AES.GCM.seal(d, using: k).combined } }
    private func open(_ d: Data) -> Data? {
        guard let box = try? AES.GCM.SealedBox(combined: d) else { return nil }
        if let k = key(), let p = try? AES.GCM.open(box, using: k) { return p }
        // 26 Dec: 1.2.69 could replace the key (a reminder answered before the first unlock), so days sealed with the
        // earlier key looked gone. Every key this diary has ever used is kept and tried.
        for raw in oldKeys() { if let p = try? AES.GCM.open(box, using: SymmetricKey(data: raw)) { return p } }
        return nil
    }

    // MARK: every key ever used (never deleted)

    private var keysFile: URL { folder.appendingPathComponent(".keys") }
    func oldKeys() -> [Data] {
        var out: [Data] = []
        for blob in [keychainGet("datakeys"), try? Data(contentsOf: keysFile), try? Data(contentsOf: folder.appendingPathComponent(".key"))] {
            guard let blob else { continue }
            var i = 0
            while i + 32 <= blob.count { let k = blob.subdata(in: i..<(i + 32)); if !out.contains(k) { out.append(k) }; i += 32 }
        }
        return out
    }
    private func remember(_ raw: Data) {
        guard raw.count == 32 else { return }
        var all = oldKeys()
        if all.contains(raw) { return }
        all.append(raw)
        let blob = all.reduce(Data(), +)
        keychainSet("datakeys", blob)
        try? blob.write(to: keysFile, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    /// Days that are on the phone but open with no key this diary has. Never deleted: kept in case the key comes back
    /// (for example from an encrypted backup of the phone).
    func lockedDays() -> [String] {
        guard key() != nil else { return [] }
        return allKeys().filter { k in (try? Data(contentsOf: url(k))).map { open($0) == nil } ?? false }.sorted()
    }

    /// At launch: a day sealed with an earlier key is sealed again with today's, after a copy of the file as it was is
    /// kept in "Before" (never removed). Returns how many came back.
    @discardableResult
    func recoverOldDays() -> Int {
        guard let k = key() else { return 0 }
        let before = folder.appendingPathComponent("Before", isDirectory: true)
        var back = 0
        for name in allKeys() {
            guard let raw = try? Data(contentsOf: url(name)), let box = try? AES.GCM.SealedBox(combined: raw),
                  (try? AES.GCM.open(box, using: k)) == nil, let plain = open(raw),
                  let sealed = try? AES.GCM.seal(plain, using: k).combined else { continue }
            try? fm.createDirectory(at: before, withIntermediateDirectories: true)
            let copy = before.appendingPathComponent(name + ".day")
            if !fm.fileExists(atPath: copy.path) { try? raw.write(to: copy, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
            guard fm.fileExists(atPath: copy.path) else { continue }
            if (try? sealed.write(to: url(name), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])) != nil { back += 1 }
        }
        return back
    }

    // MARK: days

    private func url(_ key: String) -> URL { folder.appendingPathComponent(key + ".day") }

    func day(_ key: String) -> DayDiary.Day? {
        guard let raw = try? Data(contentsOf: url(key)), let plain = open(raw) else { return nil }
        guard var d = try? JSONDecoder().decode(DayDiary.Day.self, from: plain) else {
            SafeList.putAside(plain, name: "DiaryDay-\(key)", in: folder.appendingPathComponent("Unreadable", isDirectory: true)); return nil
        }
        if d.key.isEmpty { d.key = key }
        return d
    }

    func allKeys() -> Set<String> {
        let names = (try? fm.contentsOfDirectory(atPath: folder.path)) ?? []
        return Set(names.filter { $0.hasSuffix(".day") }.map { String($0.dropLast(4)) })
    }

    func days(inMonthOf year: Int, _ month: Int) -> [String: DayDiary.Day] {
        let prefix = String(format: "%04d-%02d-", year, month)
        var out: [String: DayDiary.Day] = [:]
        for k in allKeys() where k.hasPrefix(prefix) { if let d = day(k) { out[k] = d } }
        return out
    }

    /// Every logged day, for the Review's look-back insight. Decrypted on this device only.
    func allDays() -> [DayDiary.Day] { allKeys().compactMap { day($0) } }

    /// One tap: today's mood (the latest tap wins). Returns the saved day.
    @discardableResult
    func log(_ mood: DayDiary.Mood, at date: Date = Date(), note: DayDiary.Note? = nil) -> DayDiary.Day? {
        let k = DayDiary.key(DayDiary.diaryDay(date))
        let had = day(k)
        // A day that's there but can't be opened right now is never written over: its notes would be gone.
        if had == nil, fm.fileExists(atPath: url(k).path) { return nil }
        var d = had ?? DayDiary.Day(key: k, mood: mood, updated: date)
        if d.mood != mood { d.level = nil }
        d.mood = mood; d.updated = date
        if let note { d.notes.append(note) }
        guard let json = try? JSONEncoder().encode(d), let sealed = seal(json) else { return nil }
        do { try sealed.write(to: url(k), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) } catch { return nil }
        return d
    }

    /// The words of a recording, added once they've been written out. The recording itself is already kept.
    func addWords(_ words: String, to note: UUID, in key: String) -> DayDiary.Day? {
        guard var d = day(key), let i = d.notes.firstIndex(where: { $0.id == note }) else { return nil }
        d.notes[i].transcript = words
        guard let json = try? JSONEncoder().encode(d), let sealed = seal(json),
              (try? sealed.write(to: url(key), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])) != nil else { return nil }
        return d
    }

    /// Keep a recording: encrypted copy in the diary folder; returns its stored name.
    func storeAudio(_ src: URL, keepOriginal: Bool = false) -> String? {
        guard let data = try? Data(contentsOf: src), let sealed = seal(data) else { return nil }
        let name = UUID().uuidString + ".voice"
        do { try sealed.write(to: folder.appendingPathComponent(name), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) } catch { return nil }
        if !keepOriginal { try? fm.removeItem(at: src) }
        return name
    }

    /// A playable (decrypted) temporary copy of a stored recording.
    func playable(_ name: String) -> URL? {
        guard let raw = try? Data(contentsOf: folder.appendingPathComponent(name)), let plain = open(raw) else { return nil }
        let u = fm.temporaryDirectory.appendingPathComponent("diary-\(UUID().uuidString).m4a")
        return (try? plain.write(to: u, options: .completeFileProtection)) != nil ? u : nil
    }

    func update(_ d: DayDiary.Day) {
        guard let json = try? JSONEncoder().encode(d), let sealed = seal(json) else { return }
        try? sealed.write(to: url(d.key), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    // MARK: PIN, recovery, reminder time

    var hasPIN: Bool { keychainGet("pin") != nil }

    func setPIN(_ pin: String, question: String, answer: String) {
        let salt = Data((0..<16).map { _ in UInt8.random(in: 0...255) })
        keychainSet("salt", salt)
        keychainSet("pin", DayDiary.hash(pin, salt: salt))
        keychainSet("answer", DayDiary.hash(answer, salt: salt))
        keychainSet("question", Data(question.utf8))
    }

    func changePIN(_ pin: String) {
        guard let salt = keychainGet("salt") else { return }
        keychainSet("pin", DayDiary.hash(pin, salt: salt))
    }

    func check(pin: String) -> Bool {
        guard let salt = keychainGet("salt"), let stored = keychainGet("pin") else { return false }
        return DayDiary.hash(pin, salt: salt) == stored
    }

    func check(answer: String) -> Bool {
        guard let salt = keychainGet("salt"), let stored = keychainGet("answer") else { return false }
        return DayDiary.hash(answer, salt: salt) == stored
    }

    var question: String? { keychainGet("question").flatMap { String(data: $0, encoding: .utf8) } }

    var useFaceID: Bool {
        get { UserDefaults.standard.bool(forKey: "daydiary.faceid") }
        set { UserDefaults.standard.set(newValue, forKey: "daydiary.faceid") }
    }

    // MARK: keychain

    private func keychainRead(_ account: String) -> KeyRead {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
                                kSecAttrAccount as String: account, kSecReturnData as String: true]
        var out: CFTypeRef?
        switch SecItemCopyMatching(q as CFDictionary, &out) {
        case errSecSuccess: return (out as? Data).map(KeyRead.found) ?? .locked
        case errSecItemNotFound: return .none
        case errSecMissingEntitlement: return .none      // a test host without a Keychain: the file key is used
        default: return .locked
        }
    }

    private func keychainGet(_ account: String) -> Data? {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
                                kSecAttrAccount as String: account, kSecReturnData as String: true]
        var out: CFTypeRef?
        return SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess ? out as? Data : nil
    }

    /// Adds only: never deletes what's there (the diary key is never replaced).
    private func keychainAdd(_ account: String, _ data: Data) -> Bool {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: account,
                                kSecValueData as String: data, kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlock]
        return SecItemAdd(q as CFDictionary, nil) == errSecSuccess
    }

    @discardableResult
    private func keychainSet(_ account: String, _ data: Data) -> Bool {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: account]
        SecItemDelete(q as CFDictionary)
        var add = q
        add[kSecValueData as String] = data
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock   // moves with an encrypted backup to a new phone
        return SecItemAdd(add as CFDictionary, nil) == errSecSuccess
    }
}

// 26 Dec: a day is read field by field. A field that's missing or of another shape gets its default, so a day saved by an
// older or newer Tenzy is never dropped (owner rule: no saved thing is ever lost on an update).
extension DayDiary.Note {
    enum K: String, CodingKey { case id, at, mood, audio, seconds, transcript }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: K.self)
        self.init(id: (try? c.decodeIfPresent(UUID.self, forKey: .id)) ?? UUID(),
                  at: (try? c.decodeIfPresent(Date.self, forKey: .at)) ?? Date(timeIntervalSince1970: 0),
                  mood: (try? c.decodeIfPresent(DayDiary.Mood.self, forKey: .mood)) ?? .good,
                  audio: (try? c.decodeIfPresent(String.self, forKey: .audio)) ?? nil,
                  seconds: (try? c.decodeIfPresent(Double.self, forKey: .seconds)) ?? 0,
                  transcript: (try? c.decodeIfPresent(String.self, forKey: .transcript)) ?? nil)
    }
}

extension DayDiary.Day {
    enum K: String, CodingKey { case key, mood, notes, updated, level, did }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: K.self)
        let notes = ((try? c.decodeIfPresent([SafeList.Maybe<DayDiary.Note>].self, forKey: .notes)) ?? nil)?.compactMap(\.value) ?? []
        self.init(key: (try? c.decodeIfPresent(String.self, forKey: .key)) ?? "",
                  mood: (try? c.decodeIfPresent(DayDiary.Mood.self, forKey: .mood)) ?? notes.last?.mood ?? .good,
                  notes: notes,
                  updated: (try? c.decodeIfPresent(Date.self, forKey: .updated)) ?? Date(timeIntervalSince1970: 0),
                  level: (try? c.decodeIfPresent(Int.self, forKey: .level)) ?? nil,
                  did: (try? c.decodeIfPresent([String].self, forKey: .did)) ?? nil)
    }
}

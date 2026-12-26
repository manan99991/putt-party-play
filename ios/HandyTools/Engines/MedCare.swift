import Foundation
import UserNotifications

/// Caregiver mode for Medicine Reminders, all on the phone:
/// • "Nudge me again" — if a dose isn't marked Taken, a second alert comes 15/30/60 minutes later.
/// • A caregiver (a son, a daughter, a nurse): the follow-up alert has a "Text <name>" button, and one tap
///   sends them this week's summary ("13 of 14 doses taken").
/// • Set up someone else's medicines on your phone, then send the list; on their phone they paste it in.
/// iPhone doesn't let an app send texts by itself, so every message is one you see and send.
enum MedCare {
    static var followUpMinutes: Int { UserDefaults.standard.integer(forKey: "medcare.followup") }   // 0 = off
    static var caregiverName: String { UserDefaults.standard.string(forKey: "medcare.name") ?? "" }
    static var caregiverPhone: String { UserDefaults.standard.string(forKey: "medcare.phone") ?? "" }
    static let textAction = "MED_TEXT"
    static let prefix = "medfu-"
    static let maxFollowUps = 6

    static func followUpID(_ medID: UUID, _ at: Date) -> String { "\(prefix)\(medID.uuidString)-\(Int(at.timeIntervalSince1970))" }

    /// Which doses get a follow-up: today's and tomorrow's not yet taken, whose follow-up time is still ahead.
    static func followUps(_ meds: [Med], taken: (Med, Date) -> Bool, minutes: Int, now: Date = Date(), cal: Calendar = .current) -> [(med: Med, dose: Date, at: Date)] {
        guard minutes > 0 else { return [] }
        let tomorrow = cal.date(byAdding: .day, value: 1, to: now) ?? now
        let doses = MedSchedule.today(meds, now: now, cal: cal) + MedSchedule.today(meds, now: tomorrow, cal: cal)
        return doses.compactMap { d in
            let at = d.at.addingTimeInterval(Double(minutes * 60))
            return at > now && !taken(d.med, d.at) ? (d.med, d.at, at) : nil
        }.sorted { $0.at < $1.at }.prefix(maxFollowUps).map { $0 }
    }

    static func followUpMessage(_ m: Med, dose: Date, caregiver: String) -> (title: String, body: String) {
        return (LF("Did you take your %@?", m.name), LF("It was due at %@.", dose.saidTime) + " " + (caregiver.isEmpty ? LF("Tap %@ if you have.", L("Taken ✓")) : LF("Tap %1$@ if you have, or let %2$@ know.", L("Taken ✓"), caregiver)))
    }

    /// "This week: 13 of 14 doses taken (93%). Missed: Metformin Tue 8 PM."
    static func weekSummary(taken: Int, due: Int, missed: [String], person: String = "") -> String {
        guard due > 0 else { return L("No doses were due this week.") }
        let pct = Int((Double(taken) / Double(due) * 100).rounded())
        var s = person.isEmpty ? LF("This week: %1$d of %2$d doses taken (%3$d%%).", taken, due, pct) : LF("%1$@ this week: %2$d of %3$d doses taken (%4$d%%).", person, taken, due, pct)
        if !missed.isEmpty { s += " " + missedLine(missed) }
        return s + " " + L("— from Tenzy Medicine Reminders")
    }
    private static func missedLine(_ missed: [String]) -> String {
        let named = missed.prefix(4).joined(separator: ", ")
        return missed.count > 4 ? LF("Missed: %1$@ and %2$d more.", named, missed.count - 4) : LF("Missed: %@.", named)
    }

    /// The text a caregiver gets: always something useful — how the week went (or that nothing was due yet), today's
    /// doses and whether each is taken, and the medicines with their times. Pure.
    static func update(to name: String, meds: [Med], taken: Int, due: Int, missed: [String],
                       today: [(name: String, at: Date, taken: Bool)], lastTaken: ((Med) -> Date?)? = nil, now: Date = Date()) -> String {
        var lines: [String] = []
        let first = name.split(separator: " ").first.map(String.init) ?? ""
        lines.append(first.isEmpty ? L("My medicines — an update from Tenzy:") : LF("Hi %@ — my medicines, from Tenzy:", first))
        if due > 0 {
            let pct = Int((Double(taken) / Double(due) * 100).rounded())
            var w = LF("This week: %1$d of %2$d doses taken (%3$d%%).", taken, due, pct)
            if !missed.isEmpty { w += " " + missedLine(missed) }
            lines.append(w)
        } else {
            lines.append(L("Reminders are set up — nothing was due yet this week."))
        }
        if !today.isEmpty {
            lines.append(LF("Today: %@.", today.map { "\($0.name) \($0.at.saidTime) \(L($0.taken ? "✓ taken" : "not yet"))" }.joined(separator: ", ")))
        }
        let active = meds.filter { !$0.paused }
        if let lastTaken, !active.isEmpty {
            // What a caregiver wants to know: when each was last taken and when the next one is due.
            lines.append(medLines(active, lastTaken: lastTaken, now: now).map { "• " + $0 }.joined(separator: "\n"))
        } else if !active.isEmpty {
            lines.append(L("My medicines:") + "\n" + active.map { "• \($0.name) — \(MedSchedule.summary($0))" }.joined(separator: "\n"))
        }
        return lines.joined(separator: "\n")
    }

    /// The text from the missed-dose alert's "Text <name>" button.
    static func missedNote(_ med: String, due: Date?, to name: String) -> String {
        let first = name.split(separator: " ").first.map(String.init) ?? ""
        return (first.isEmpty ? L("Hi") : LF("Hi %@", first)) + " — " + (due.map { LF("my %1$@ (due %2$@) isn't marked taken yet. Just letting you know.", med, $0.saidTime) } ?? LF("my %@ isn't marked taken yet. Just letting you know.", med))
    }

    /// What goes to someone else's phone: the list they can read, and the code Tenzy reads to set it up.
    static func shareMessage(_ meds: [Med]) -> String {
        let readable = meds.map { "• \($0.name) — \(MedSchedule.summary($0))" }.joined(separator: "\n")
        return L("Your medicine reminders:") + "\n\(readable)\n\n" + LF("To set them up: copy this whole message, then open Tenzy → %@.", ["Medicine Reminders", "Family & caregiver", "Add medicines someone sent me"].map { L($0) }.joined(separator: " → ")) + "\n\n\(shareText(meds))"
    }

    // MARK: a weekly nudge to send the caregiver an update
    static let weeklyID = "medcare-weekly"
    static var weeklyOn: Bool { UserDefaults.standard.bool(forKey: "medcare.weekly") }
    static func setWeekly(_ on: Bool, name: String) async {
        UserDefaults.standard.set(on, forKey: "medcare.weekly")
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [weeklyID])
        guard on else { return }
        let c = UNMutableNotificationContent()
        c.title = name.isEmpty ? L("Send this week's medicine update") : LF("Send %@ this week's medicine update", name)
        c.body = L("One tap in Tenzy writes it for you — how many doses were taken and any that were missed.")
        c.sound = .default
        c.userInfo = ["open": "medreminder"]
        var when = DateComponents(); when.weekday = 1; when.hour = 18; when.minute = 0
        try? await center.add(UNNotificationRequest(identifier: weeklyID, content: c, trigger: UNCalendarNotificationTrigger(dateMatching: when, repeats: true)))
    }

    static func smsURL(_ phone: String, body: String) -> URL? {
        let p = phone.filter { $0.isNumber || $0 == "+" }
        guard !p.isEmpty, let b = body.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else { return nil }
        return URL(string: "sms:\(p)&body=\(b)")
    }

    // MARK: sharing a medicine list to another phone

    static let sharePrefix = "tenzy-meds:"
    /// The list as text to send (no dose log, nothing else from this phone).
    static func shareText(_ meds: [Med]) -> String {
        var clean = meds
        for i in clean.indices { clean[i].id = UUID(); clean[i].paused = false; clean[i].supply = clean[i].supply }
        let d = (try? JSONEncoder().encode(clean)) ?? Data()
        return sharePrefix + d.base64EncodedString()
    }
    /// Medicines from text someone sent, or nil if it isn't a Tenzy medicine list: the link
    /// (…/tenzy/m.html#…, tenzy://meds?d=…), or the older "tenzy-meds:" code.
    static func imported(_ text: String) -> [Med]? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        var packed: Substring?, url = false
        for mark in [linkPage + "#", "tenzy://meds?d="] { if let r = t.range(of: mark) { packed = t[r.upperBound...]; url = true; break } }
        if packed == nil, let r = t.range(of: sharePrefix) { packed = t[r.upperBound...] }
        guard let raw = packed?.prefix(while: { !$0.isWhitespace }) else { return nil }
        var b64 = String(raw)
        if url { b64 = b64.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/"); while b64.count % 4 != 0 { b64 += "=" } }
        guard let d = Data(base64Encoded: b64), let meds = try? SafeList.decode([Med].self, from: d, aside: nil), !meds.isEmpty, meds.count <= 40 else { return nil }
        return meds.map { var m = $0; m.id = UUID(); m.paused = false; m.added = nil; return m }
    }

    /// 26 Dec (owner: "Send the list does nothing, and copy/paste is too complex"): the list travels as a link. The medicines
    /// are packed after "#", a part of an address browsers never send to any website, so nothing is uploaded; the page
    /// only hands them to Tenzy (tenzy://meds?d=…) or says how to get Tenzy. Android reads and writes the same link.
    static let linkPage = "https://manan99991.github.io/tenzy/m.html"
    static func shareLink(_ meds: [Med]) -> URL {
        let b64 = String(shareText(meds).dropFirst(sharePrefix.count))
            .replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
        return URL(string: linkPage + "#" + b64)!
    }
    /// The words that go with the link in Messages or WhatsApp.
    static func linkMessage(_ meds: [Med]) -> String {
        L("Your medicine reminders — tap the link to add them to Tenzy:") + "\n" + meds.map { "• \($0.name) — \(MedSchedule.summary($0))" }.joined(separator: "\n")
    }

    /// "Took Skyrizi Mar 25, next due Jun 25." — one line per medicine for the caregiver. Pure.
    static func medLines(_ meds: [Med], lastTaken: (Med) -> Date?, now: Date = Date()) -> [String] {
        let day = Date.FormatStyle(locale: Localizer.shared.locale).month(.abbreviated).day()
        return meds.filter { !$0.paused }.map { m in
            let last = lastTaken(m).map { LF("Took %1$@ %2$@", m.name, $0.formatted(day)) } ?? LF("%@: not taken yet", m.name)
            if m.pattern == .asNeeded { return last + "." }
            guard let next = MedSchedule.next(m, after: now, count: 1).first else { return last + "." }
            let when = Calendar.current.isDateInToday(next) ? L("today") + " " + next.saidTime : Calendar.current.isDateInTomorrow(next) ? L("tomorrow") + " " + next.saidTime : next.formatted(day)
            return last + ", " + LF("next due %@", when) + "."
        }
    }

    // MARK: booking the follow-ups

    @MainActor static func refresh(_ store: MedStore, now: Date = Date()) {
        let center = UNUserNotificationCenter.current()
        let wanted = followUps(store.meds, taken: { store.isTaken($0, at: $1) || store.isSkipped($0, at: $1) }, minutes: followUpMinutes, now: now)
        let name = caregiverName
        center.getPendingNotificationRequests { pending in
            center.removePendingNotificationRequests(withIdentifiers: pending.map(\.identifier).filter { $0.hasPrefix(prefix) })
            for w in wanted {
                let msg = followUpMessage(w.med, dose: w.dose, caregiver: name)
                let c = UNMutableNotificationContent()
                c.title = msg.title; c.body = msg.body; c.sound = .default
                c.categoryIdentifier = MedSchedule.category
                c.userInfo = ["med": w.med.id.uuidString, "dose": w.dose.timeIntervalSince1970]
                let comps = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: w.at)
                center.add(UNNotificationRequest(identifier: followUpID(w.med.id, w.dose), content: c, trigger: UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)))
            }
        }
    }

    static func cancel(_ medID: UUID, dose: Date) {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [followUpID(medID, dose)])
    }
}

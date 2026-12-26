import SwiftUI

/// Home's pieces in the new look (Manan, 4 Dec): soft pastel tiles for what you have, rich cards for today's jobs with a
/// picture on the right, and the quiet-helpers card. Same calm style as File options.

/// One "Start with what you have" tile: a pastel square, a white circle with the coloured icon, the word under it.
struct HaveTile: View {
    /// The file kind's picture ("photo", "pdf"…); its symbol when there is none.
    var kind = ""
    let title: String
    let icon: String
    let hex: UInt32
    var height: CGFloat = 92
    var body: some View {
        let tint = Color(hex: hex)
        VStack(spacing: 7) {
            Group {
                if let art = ToolArt.have(kind) {
                    Image(uiImage: art).resizable().scaledToFit().frame(width: 46, height: 46)
                } else {
                    Image(systemName: icon).font(.nunito(size: 19, weight: .semibold)).foregroundStyle(tint)
                        .frame(width: 44, height: 44).background(Color.white.opacity(0.92), in: Circle())
                        .shadow(color: tint.opacity(0.18), radius: 4, y: 2)
                }
            }
            .accessibilityHidden(true)
            Text(L(title)).font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.textPrimary)
                .lineLimit(1).minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, minHeight: height, maxHeight: height)
        .background(tint.opacity(0.13), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(tint.opacity(0.16), lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

/// A job card: coloured icon, the job, one plain line, and a small picture of it on the right.
struct TryCard: View {
    /// The tool it opens, for its illustrated picture.
    var id = ""
    let title: String
    let line: String
    let icon: String
    let art: String
    let badge: String
    let hex: UInt32
    var height: CGFloat = 88
    var body: some View {
        let tint = Color(hex: hex)
        HStack(spacing: HandySpacing.s12) {
            Image(systemName: icon).font(.nunito(size: 21, weight: .semibold)).foregroundStyle(tint)
                .frame(width: 50, height: 50).background(tint.opacity(0.15), in: RoundedRectangle(cornerRadius: 15, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text(L(title)).font(.system(size: 17, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(1).minimumScaleFactor(0.75)
                Text(L(line)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    .lineLimit(2).fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            // The picture: the drawn story of the job; the symbol and its sign when there is no drawing yet.
            Group {
                if let pic = ToolArt.image(id) {
                    Image(uiImage: pic).resizable().scaledToFit().frame(width: 72, height: 72)
                } else {
                    ZStack(alignment: .bottomTrailing) {
                        Image(systemName: art).font(.nunito(size: 36, weight: .regular)).foregroundStyle(tint.opacity(0.75))
                            .frame(width: 62, height: 58)
                        Image(systemName: badge).font(.nunito(size: 15, weight: .bold)).foregroundStyle(.white)
                            .frame(width: 26, height: 26).background(tint, in: Circle())
                            .overlay(Circle().stroke(.white, lineWidth: 2))
                    }
                    .frame(width: 66, height: 62)
                    .background(Circle().fill(tint.opacity(0.10)).frame(width: 64, height: 64))
                }
            }
            .accessibilityHidden(true)
        }
        .padding(.horizontal, HandySpacing.s12).padding(.vertical, 10)
        .frame(maxWidth: .infinity, minHeight: height, alignment: .leading)
        .background {
            RoundedRectangle(cornerRadius: 20, style: .continuous).fill(HandyColor.surface)
                .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(LinearGradient(colors: [tint.opacity(0.12), tint.opacity(0.04)], startPoint: .leading, endPoint: .trailing)))
        }
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(tint.opacity(0.18), lineWidth: 1))
        .shadow(color: .black.opacity(0.05), radius: 8, y: 3)
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("\(L(title)). \(L(line))"))
        .accessibilityAddTraits(.isButton)
    }
}

/// "Working quietly for you": how many daily helpers are on, and the way in to set them.
struct QuietCard: View {
    let running: Int
    var body: some View {
        HStack(spacing: HandySpacing.s12) {
            Group {
                if let art = UIImage(named: "art-ui-automations") {
                    Image(uiImage: art).resizable().scaledToFit().frame(width: 50, height: 50)
                } else {
                    Image(systemName: "bolt.badge.clock.fill").font(.nunito(size: 19, weight: .semibold)).foregroundStyle(Color(hex: 0xF97316))
                        .frame(width: 46, height: 46).background(Color(hex: 0xF97316).opacity(0.14), in: Circle())
                }
            }
            .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(L("Working quietly for you")).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                    .lineLimit(1).minimumScaleFactor(0.8)
                Text(L(running > 0 ? "Receipts, photos, backups — done each day" : "Set once — Tenzy does it every day"))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
            }
            Spacer(minLength: 0)
            Text(running > 0 ? "\(running) \(L("on"))" : L("Off")).font(.nunito(size: 12, weight: .bold))
                .foregroundStyle(running > 0 ? Color.white : HandyColor.textSecondary)
                .padding(.horizontal, 10).padding(.vertical, 5)
                .background(running > 0 ? Color(hex: 0xF97316) : HandyColor.border.opacity(0.6), in: Capsule())
            Image(systemName: "chevron.right").font(.nunito(size: 12, weight: .bold)).foregroundStyle(HandyColor.textSecondary)
        }
        .padding(.horizontal, HandySpacing.s12).padding(.vertical, 10)
        .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("\(L("Working quietly for you")). \(running > 0 ? "\(running) \(L("on"))" : L("Off"))"))
        .accessibilityAddTraits(.isButton)
    }
}

/// Space FitSteps has left over under its content, for a view that can grow into it (Home's job grid).
private struct FitSlackKey: EnvironmentKey { static let defaultValue: CGFloat = 0 }
extension EnvironmentValues {
    var fitSlack: CGFloat {
        get { self[FitSlackKey.self] }
        set { self[FitSlackKey.self] = newValue }
    }
}

/// Home's jobs (11 Dec redesign): two columns of illustrated tiles. Any room left above the tab bar is shared out
/// between the rows, so a tall phone gets bigger pictures instead of an empty strip at the bottom.
struct MakeGrid: View {
    let picks: [HomeStarters.Starter]
    let rows: Int
    var base: CGFloat = 126
    var gap: CGFloat = 10
    @Environment(\.fitSlack) private var slack
    var body: some View {
        let extra = min(110, max(0, slack) / CGFloat(max(1, rows)))
        let h = base + extra
        VStack(spacing: gap) {
            ForEach(Array(stride(from: 0, to: picks.count, by: 2)), id: \.self) { i in
                HStack(spacing: gap) {
                    tile(picks[i], h)
                    if i + 1 < picks.count { tile(picks[i + 1], h) } else { Color.clear.frame(maxWidth: .infinity, minHeight: h, maxHeight: h) }
                }
            }
        }
    }
    private func tile(_ p: HomeStarters.Starter, _ h: CGFloat) -> some View {
        Button { NotificationCenter.default.post(name: .openTool, object: p.id, userInfo: ["from": "builder"]) } label: {
            MakeTile(id: p.id, title: p.title, line: p.line, icon: p.icon, hex: p.hex, height: h)
        }
        .buttonStyle(.plain).accessibilityIdentifier("try-\(p.id)")
    }
}

/// One job on Home: its drawn picture, what it does in a few words, and a line on what you get.
struct MakeTile: View {
    let id: String
    let title: String
    let line: String
    let icon: String
    let hex: UInt32
    var height: CGFloat = 126
    var locked = false
    var body: some View {
        let tint = Color(hex: hex)
        let art = min(120, max(46, height - 80))
        VStack(alignment: .leading, spacing: 3) {
            HStack(alignment: .top, spacing: 0) {
                Group {
                    if let pic = ToolArt.image(id) {
                        Image(uiImage: pic).resizable().scaledToFit()
                    } else {
                        Image(systemName: icon).font(.nunito(size: art * 0.42, weight: .semibold)).foregroundStyle(tint)
                            .frame(width: art, height: art).background(tint.opacity(0.14), in: RoundedRectangle(cornerRadius: art * 0.28, style: .continuous))
                    }
                }
                .frame(width: art, height: art, alignment: .topLeading)
                Spacer(minLength: 0)
                if locked {
                    HStack(spacing: 2) {
                        Image(systemName: "lock.fill").font(.nunito(size: 8, weight: .bold))
                        Text(verbatim: "Pro").font(.nunito(size: 10, weight: .semibold)).fixedSize()
                    }
                    .foregroundStyle(.white).padding(.horizontal, 6).padding(.vertical, 3).background(.black.opacity(0.45), in: Capsule())
                } else {
                    Image(systemName: "arrow.up.right").font(.nunito(size: 11, weight: .bold)).foregroundStyle(tint)
                        .frame(width: 24, height: 24).background(tint.opacity(0.14), in: Circle())
                }
            }
            .accessibilityHidden(true)
            Spacer(minLength: 0)
            Text(L(title)).font(.system(size: 15, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                .lineLimit(2).minimumScaleFactor(0.8).multilineTextAlignment(.leading)
            Text(L(line)).font(.nunito(size: 11.5, weight: .medium)).foregroundStyle(HandyColor.textSecondary)
                .lineLimit(1).minimumScaleFactor(0.8)
        }
        .padding(10)
        .frame(maxWidth: .infinity, minHeight: height, maxHeight: height, alignment: .topLeading)
        .background {
            RoundedRectangle(cornerRadius: 20, style: .continuous).fill(HandyColor.surface)
                .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(LinearGradient(colors: [tint.opacity(0.16), tint.opacity(0.03)], startPoint: .topLeading, endPoint: .bottomTrailing)))
        }
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(tint.opacity(0.2), lineWidth: 1))
        .shadow(color: .black.opacity(0.05), radius: 8, y: 3)
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("\(L(title)). \(L(line))"))
        .accessibilityAddTraits(.isButton)
    }
}


// MARK: - The Figma Home (12 Dec), the same on iPhone and Android

/// Home's "Most loved": six everyday jobs, three across (Android's HomeShelves.mostLoved, in the same order).
/// 25 Dec (Manan): it goes by what this person really uses, counted on the phone only. Until a tool has been opened at
/// least twice the first three are Audio to transcript, Free up gigabytes and Contacts clean-up. The order is worked out
/// again at most once a day, so tiles never jump around while someone is using Home.
enum HomeLoved {
    static let defaults: [HomeStarters.Starter] = [
        .init(id: "voicenotes", title: "Audio to transcript", line: "Every word, written", icon: "waveform.badge.mic", art: "", badge: "", hex: 0x22C55E),
        .init(id: "reclaim", title: "Free up gigabytes", line: "Shrink big videos", icon: "externaldrive.badge.minus", art: "", badge: "", hex: 0x3B82F6),
        .init(id: "contacts", title: "Contacts clean-up", line: "Merge the doubles", icon: "person.crop.circle.badge.checkmark", art: "", badge: "", hex: 0x06B6D4),
        .init(id: "findphone", title: "Whistle to find your phone", line: "Even on silent", icon: "iphone.radiowaves.left.and.right", art: "", badge: "", hex: 0x14B8A6),
        .init(id: "shield", title: "Is this a scam?", line: "Spot fake links", icon: "exclamationmark.shield", art: "", badge: "", hex: 0xEF4444),
        .init(id: "celebrate", title: "Add effects to a video", line: "Funny faces, music", icon: "sparkles.tv", art: "", badge: "", hex: 0x8B5CF6),
    ]
    /// A tool counts as "really used" from this many opens.
    static let enough = 2

    /// Pure: the six to show. Tools opened `enough` times or more come first, most used first; the defaults fill the rest.
    static func rank(uses: [String: Int], known: (String) -> HomeStarters.Starter?, count: Int = 6) -> [HomeStarters.Starter] {
        var out: [HomeStarters.Starter] = []
        let used = uses.filter { $0.value >= enough && $0.key != "settings" && $0.key != "myreminders" }
            .sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }
        for (id, _) in used where out.count < count {
            if let s = defaults.first(where: { $0.id == id }) ?? known(id) { out.append(s) }
        }
        for d in defaults where out.count < count && !out.contains(where: { $0.id == d.id }) { out.append(d) }
        return out
    }

    /// Pure: whether the stored order is still today's.
    static func fresh(savedDay: Int, today: Int) -> Bool { savedDay == today }

    private static let orderKey = "tenzy.loved.order", dayKey = "tenzy.loved.day"
    static var today: Int { Calendar.current.ordinality(of: .day, in: .era, for: Date()) ?? 0 }

    /// What Home shows: today's order, worked out from the phone's own counts once a day.
    static var picks: [HomeStarters.Starter] {
        let d = UserDefaults.standard
        let known: (String) -> HomeStarters.Starter? = { id in
            TOOLS.first { $0.id == id }.map { t in
                .init(id: t.id, title: HomeShelves.jobName(t.id) ?? t.name, line: t.blurb, icon: t.icon, art: "", badge: "", hex: HomeShelves.shelf(of: t.id)?.hex ?? 0x7B5CFF)
            }
        }
        if fresh(savedDay: d.integer(forKey: dayKey), today: today), let ids = d.stringArray(forKey: orderKey), ids.count == defaults.count {
            let list = ids.compactMap { id in defaults.first { $0.id == id } ?? known(id) }
            if list.count == ids.count { return list }
        }
        let list = rank(uses: HomePicks.uses, known: known)
        d.set(list.map(\.id), forKey: orderKey); d.set(today, forKey: dayKey)
        return list
    }
}

/// "Try something new" (Manan, 12 Dec): one helpful tool this person hasn't opened lately, a different one each day.
/// Never one already on Home (Most loved, or the car and medicines in Today for you). Pure, so it's unit-tested.
enum TryNew {
    struct Pick: Equatable { let id: String; let title: String; let why: String; let art: String }
    static let list: [Pick] = [
        Pick(id: "rest", title: "Sleep sounds", why: "Rain, waves or fan noise to fall asleep to", art: "rest"),
        Pick(id: "subfinder", title: "Find your subscriptions", why: "What you pay for each month, and how to cancel", art: "fy-bill"),
        Pick(id: "brief", title: "Morning summary", why: "Your day in one note: doses, bills, weather", art: "brief"),
        Pick(id: "scrub", title: "Hide faces and location", why: "Before you post a photo anywhere", art: "scrub"),
        Pick(id: "scan", title: "Scan a document", why: "Paper to a clean, searchable PDF", art: "scan"),
        Pick(id: "translate", title: "Translate anything", why: "Point at a sign or menu, read it in yours", art: "translate"),
        Pick(id: "billsplit", title: "Split a bill", why: "Snap the receipt, send each share", art: "receipt"),
        Pick(id: "meme", title: "Make a meme", why: "Funny lines written for your photo", art: "meme"),
        Pick(id: "terms", title: "Explain the fine print", why: "What an email or contract really means", art: "textstudio"),
        Pick(id: "inventory", title: "List what you own", why: "A photo list for insurance, room by room", art: "warranty"),
    ]
    /// Shown elsewhere on Home already, so never suggested here.
    static var onHome: Set<String> { Set(HomeLoved.picks.map(\.id)).union(["medreminder", "gpsdash", "parked"]) }
    static func suggestion(used: Set<String>, day: Int) -> Pick? {
        let left = list.filter { !used.contains($0.id) && !onHome.contains($0.id) }
        guard !left.isEmpty else { return nil }
        return left[((day % left.count) + left.count) % left.count]
    }
}

/// Most loved: three across; the room left above the tab bar is shared out between the rows, so Home has no gap.
struct LovedGrid: View {
    let picks: [HomeStarters.Starter]
    let rows: Int
    var base: CGFloat = 118
    var gap: CGFloat = 8
    let locked: (String) -> Bool
    @Environment(\.fitSlack) private var slack
    var body: some View {
        let h = base + min(90, max(0, slack) / CGFloat(max(1, rows)))
        VStack(spacing: gap) {
            ForEach(Array(stride(from: 0, to: picks.count, by: 3)), id: \.self) { i in
                HStack(spacing: gap) {
                    ForEach(i..<min(i + 3, picks.count), id: \.self) { j in
                        let p = picks[j]
                        Button { NotificationCenter.default.post(name: .openTool, object: p.id, userInfo: ["from": "builder"]) } label: {
                            MakeTile(id: p.id, title: p.title, line: p.line, icon: p.icon, hex: p.hex, height: h, locked: locked(p.id))
                        }
                        .buttonStyle(.plain).accessibilityIdentifier("try-\(p.id)")
                    }
                }
            }
        }
    }
}

/// Today for you: the parked car and the next dose side by side — or, until they're set up, the way to set them up.
struct TodayForYou: View {
    let car: (latitude: Double, longitude: Double, at: Date)?
    let dose: (medID: UUID, name: String, at: Date)?
    var k: CGFloat = 1
    let changed: () -> Void

    /// The next dose not yet taken: due in the next day, or missed in the last 3 hours.
    static func nextDose(_ f: ForYou.Facts) -> (medID: UUID, name: String, at: Date)? {
        f.doses.filter { !$0.taken && $0.at >= f.now.addingTimeInterval(-3 * 3600) && $0.at <= f.now.addingTimeInterval(24 * 3600) }
            .min { $0.at < $1.at }.map { ($0.medID, $0.name, $0.at) }
    }

    var body: some View {
        let loc = Localizer.shared.locale
        VStack(alignment: .leading, spacing: HandySpacing.s8 * k) {
            Text(L("Today for you")).font(.system(size: 21, weight: .bold, design: .serif)).foregroundStyle(HandyColor.textPrimary)
                .lineLimit(1).minimumScaleFactor(0.8).accessibilityAddTraits(.isHeader)
            HStack(spacing: 8) {
                card(art: "art-gpsdash", hex: 0x3B82F6,
                     title: car != nil ? L("Your car is saved") : L("Find my car"),
                     line: car.map { String(format: L("Parked %@"), locale: loc, $0.at.formatted(Date.RelativeFormatStyle(presentation: .named).locale(loc))) } ?? L("Save where you parked"),
                     button: car != nil ? L("Directions") : L("Save spot"), id: "today-car") {
                    if let c = car, let u = URL(string: String(format: "https://maps.apple.com/?daddr=%.6f,%.6f&dirflg=w", c.latitude, c.longitude)) {
                        UIApplication.shared.open(u)
                    } else { NotificationCenter.default.post(name: .openTool, object: "gpsdash", userInfo: ["from": "builder"]) }
                }
                card(art: "art-fy-dose", hex: 0xF97316,
                     title: dose?.name ?? L("Medicines"),
                     line: dose.map { $0.at.formatted(Date.FormatStyle(date: .omitted, time: .shortened).locale(loc)) + " · " + L("Taken?") } ?? L("Never miss a dose"),
                     button: dose != nil ? L("Mark taken") : L("Add"), id: "today-dose") {
                    if let d = dose {
                        let store = MedStore.shared
                        if let m = store.meds.first(where: { $0.id == d.medID }) { store.setTaken(m, at: d.at, true); HandyHaptics.success() }
                        changed()
                    } else { NotificationCenter.default.post(name: .openTool, object: "medreminder", userInfo: ["from": "builder"]) }
                }
            }.fixedSize(horizontal: false, vertical: true)
        }
    }

    private func card(art: String, hex: UInt32, title: String, line: String, button: String, id: String, act: @escaping () -> Void) -> some View {
        let tint = Color(hex: hex)
        return Button(action: act) {
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .top, spacing: 8) {
                    if let pic = UIImage(named: art) { Image(uiImage: pic).resizable().scaledToFit().frame(width: 40, height: 40) }
                    VStack(alignment: .leading, spacing: 1) {
                        Text(title).font(.nunito(size: 15, weight: .bold)).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.8)
                        Text(line).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).lineLimit(2).minimumScaleFactor(0.85)
                    }
                    Spacer(minLength: 0)
                }
                Spacer(minLength: 0)
                Text(button).font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.onAccent).lineLimit(1).minimumScaleFactor(0.8)
                    .padding(.horizontal, 14).frame(minHeight: 32).background(HandyColor.accent, in: Capsule())
            }
            .padding(10 * min(1, k))
            .frame(maxWidth: .infinity, minHeight: 104 * k, maxHeight: .infinity, alignment: .topLeading)      // never shorter than what's in it: the button hung out of a tight card
            .background {
                RoundedRectangle(cornerRadius: 18, style: .continuous).fill(HandyColor.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .fill(LinearGradient(colors: [tint.opacity(0.28), tint.opacity(0.04)], startPoint: .topLeading, endPoint: .bottomTrailing)))
            }
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(tint.opacity(0.4), lineWidth: 1))
            .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("\(title). \(line). \(button)"))
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier(id)
    }
}

/// The card at the foot of Home: one helpful tool not opened yet, and Try it.
struct TryNewCard: View {
    let pick: TryNew.Pick
    var body: some View {
        let violet = Color(hex: 0x7B5CFF)
        Button { NotificationCenter.default.post(name: .openTool, object: pick.id, userInfo: ["from": "builder"]) } label: {
            HStack(spacing: 10) {
                if let pic = UIImage(named: "art-\(pick.art)") { Image(uiImage: pic).resizable().scaledToFit().frame(width: 46, height: 46) }
                VStack(alignment: .leading, spacing: 1) {
                    Text(L("Try something new")).font(.nunito(size: 11, weight: .semibold)).foregroundStyle(HandyColor.accent).lineLimit(1)
                    Text(L(pick.title)).font(.nunito(size: 16, weight: .bold)).foregroundStyle(HandyColor.textPrimary).lineLimit(1).minimumScaleFactor(0.8)
                    Text(L(pick.why)).font(.nunito(size: 12)).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.8)
                }
                Spacer(minLength: 4)
                Text(L("Try it")).font(.nunito(size: 13, weight: .semibold)).foregroundStyle(HandyColor.onAccent).lineLimit(1)
                    .padding(.horizontal, 14).frame(minHeight: 34).background(HandyColor.accent, in: Capsule())
            }
            .padding(.horizontal, 12).padding(.vertical, 8)
            .background {
                RoundedRectangle(cornerRadius: 18, style: .continuous).fill(HandyColor.surface)
                    .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .fill(LinearGradient(colors: [violet.opacity(0.35), violet.opacity(0.05)], startPoint: .leading, endPoint: .trailing)))
            }
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(violet.opacity(0.45), lineWidth: 1))
            .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("\(L("Try something new")): \(L(pick.title)). \(L(pick.why))"))
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier("home-try")
    }
}

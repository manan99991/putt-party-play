import UIKit

/// What was taken, day by day, to look back on and to show a doctor or pharmacist (24 Dec: only this week could be seen). Only what the person
/// marked, in plain words; nothing is judged or advised.
enum MedReport {
    enum State: Equatable { case taken(Date), skipped, open, ahead }      // open: due and not marked
    struct Dose: Identifiable, Equatable { let med: Med; let at: Date; let state: State; var id: String { "\(med.id) \(at.timeIntervalSince1970)" } }

    private static func near(_ a: Date, _ b: Date) -> Bool { abs(a.timeIntervalSince(b)) < 60 }

    /// Everything of one day: what was due, and what was taken as needed or at a time that isn't in the plan any more.
    static func day(_ day: Date, meds: [Med], log: [DoseLog], now: Date = Date(), cal: Calendar = .current) -> [Dose] {
        var out: [Dose] = []
        for m in meds {
            let mine = log.filter { $0.medID == m.id }
            let due = MedSchedule.doses(m, on: day, cal: cal)
            for at in due {
                let l = mine.first { near($0.scheduled, at) }
                if let t = l?.taken { out.append(.init(med: m, at: at, state: .taken(t))) }
                else if l?.skipped == true { out.append(.init(med: m, at: at, state: .skipped)) }
                else if at > now { out.append(.init(med: m, at: at, state: .ahead)) }
                else if m.counts(at) { out.append(.init(med: m, at: at, state: .open)) }
            }
            for l in mine where cal.isDate(l.scheduled, inSameDayAs: day) && !due.contains(where: { near($0, l.scheduled) }) {
                if let t = l.taken { out.append(.init(med: m, at: l.scheduled, state: .taken(t))) } else if l.skipped == true { out.append(.init(med: m, at: l.scheduled, state: .skipped)) }
            }
        }
        return out.sorted { $0.at != $1.at ? $0.at < $1.at : $0.med.name < $1.med.name }
    }

    struct Line: Equatable { var taken = 0, due = 0, skipped = 0 }
    /// The last `days` days of one medicine. `due` counts what was planned and has passed, without what was skipped on purpose.
    static func sum(_ m: Med, log: [DoseLog], days: Int, now: Date = Date(), cal: Calendar = .current) -> Line {
        var out = Line()
        for back in 0..<days {
            guard let d = cal.date(byAdding: .day, value: -back, to: now) else { continue }
            for x in day(d, meds: [m], log: log, now: now, cal: cal) {
                switch x.state { case .taken: out.taken += 1; out.due += 1; case .open: out.due += 1; case .skipped: out.skipped += 1; case .ahead: break }
            }
        }
        return out
    }

    /// The oldest day there is anything to show for.
    static func first(meds: [Med], log: [DoseLog]) -> Date? { (log.map(\.scheduled) + meds.compactMap(\.added)).min() }

    /// "2h 10m", for "last taken … ago".
    static func since(_ d: Date, now: Date = Date()) -> String {
        let f = DateComponentsFormatter(); f.allowedUnits = now.timeIntervalSince(d) >= 86_400 ? [.day, .hour] : [.hour, .minute]; f.unitsStyle = .abbreviated; f.maximumUnitCount = 2
        var c = Calendar.current; c.locale = Localizer.shared.locale; f.calendar = c
        return f.string(from: max(60, now.timeIntervalSince(d))) ?? ""
    }

    /// What the person's own limits say about one more now. Nil: nothing stands in the way.
    static func early(_ m: Med, taken: [Date], now: Date = Date(), cal: Calendar = .current) -> String? {
        if let g = m.gapHours, let last = taken.last(where: { $0 <= now }) {
            let next = last.addingTimeInterval(Double(g) * 3600)
            if next > now { return LF("You set at least %1$d hours between two. That's at %2$@.", g, next.saidTime) }
        }
        if let most = m.maxADay {
            let day = taken.filter { $0 <= now && $0 > now.addingTimeInterval(-86_400) }.count
            if day >= most { return LF("You set at most %1$d in a day, and %2$d were taken in the last 24 hours.", most, day) }
        }
        return nil
    }

    // MARK: the paper

    static func pdf(meds: [Med], log: [DoseLog], days: Int, name: String = "", now: Date = Date(), cal: Calendar = .current, page: CGSize = Invoice.pageSize()) -> Data {
        let m: CGFloat = 46, ink = UIColor(white: 0.08, alpha: 1), grey = UIColor(white: 0.42, alpha: 1), rule = UIColor(white: 0.85, alpha: 1), red = UIColor(red: 0.72, green: 0.15, blue: 0.1, alpha: 1)
        func font(_ s: CGFloat, _ w: UIFont.Weight = .regular) -> UIFont { .systemFont(ofSize: s, weight: w) }
        let from = cal.date(byAdding: .day, value: -(days - 1), to: cal.startOfDay(for: now)) ?? now, start = max(from, first(meds: meds, log: log).map { cal.startOfDay(for: $0) } ?? from)
        return UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: page)).pdfData { c in
            var y: CGFloat = 0, sheet = 0
            func next() {
                c.beginPage(); sheet += 1; y = m
                let foot = L("Marked by hand in Tenzy. Not medical advice.") + "  ·  \(sheet)" as NSString
                foot.draw(at: CGPoint(x: m, y: page.height - m + 12), withAttributes: [.font: font(8.5), .foregroundColor: grey])
            }
            func room(_ h: CGFloat) { if y + h > page.height - m - 6 { next() } }
            @discardableResult func write(_ s: String, _ x: CGFloat, _ width: CGFloat, _ f: UIFont, _ col: UIColor) -> CGFloat {
                let a: [NSAttributedString.Key: Any] = [.font: f, .foregroundColor: col]
                let h = ceil((s as NSString).boundingRect(with: CGSize(width: width, height: 2000), options: .usesLineFragmentOrigin, attributes: a, context: nil).height)
                (s as NSString).draw(with: CGRect(x: x, y: y, width: width, height: h), options: .usesLineFragmentOrigin, attributes: a, context: nil); return h
            }
            let wide = page.width - 2 * m
            next()
            y += write(L("Medicine record"), m, wide, font(24, .bold), ink) + 4
            if !name.isEmpty { y += write(name, m, wide, font(13, .semibold), ink) + 2 }
            y += write("\(start.saidDay) – \(now.saidDay)", m, wide, font(11), grey) + 14
            for x in meds {
                let s = sum(x, log: log, days: days, now: now, cal: cal)
                room(46)
                let count = x.pattern == .asNeeded ? LF("%d taken", s.taken) : LF("%1$d of %2$d taken", s.taken, s.due) + (s.skipped > 0 ? ", " + LF("%d skipped", s.skipped) : "")
                let a = write([x.name, x.dose].filter { !$0.isEmpty }.joined(separator: ", "), m, wide - 170, font(12.5, .semibold), ink)
                write(count, page.width - m - 160, 160, font(12), ink)
                y += a + 1
                y += write(MedSchedule.summary(x), m, wide - 170, font(10), grey) + 7
                rule.setFill(); UIRectFill(CGRect(x: m, y: y - 3, width: wide, height: 0.6)); y += 4
            }
            y += 8; room(40); y += write(L("Day by day"), m, wide, font(15, .bold), ink) + 6
            var d = cal.startOfDay(for: now)
            while d >= start {
                let all = day(d, meds: meds, log: log, now: now, cal: cal).filter { $0.state != .ahead }
                if !all.isEmpty {
                    room(34); y += write(d.formatted(Date.FormatStyle(locale: Localizer.shared.locale).weekday(.wide).day().month(.wide)), m, wide, font(10.5, .semibold), ink) + 2
                    for x in all {
                        room(15)
                        let (said, col): (String, UIColor)
                        switch x.state {
                        case .taken(let t): (said, col) = (abs(t.timeIntervalSince(x.at)) < 300 ? L("taken") : LF("taken at %@", t.saidTime), ink)
                        case .skipped: (said, col) = (L("skipped"), grey)
                        default: (said, col) = (L("not marked"), red)
                        }
                        write(x.at.saidTime, m + 8, 70, font(10), grey); write(said, page.width - m - 160, 160, font(10), col)
                        y += write(x.med.name, m + 80, wide - 250, font(10), ink) + 2
                    }
                    y += 5
                }
                guard let back = cal.date(byAdding: .day, value: -1, to: d) else { break }
                d = back
            }
        }
    }
}

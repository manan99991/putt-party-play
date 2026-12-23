import SwiftUI

/// Business Miles (Business tab): log a drive in a few seconds, see the month and the year at a glance with a rough
/// deduction at the IRS standard rate, and send the year to an accountant as a spreadsheet. Stays on the phone.
struct MileageView: View {
    @ObservedObject private var log = MileageStore.shared
    @State private var from = ""
    @State private var to = ""
    @State private var why = ""
    @State private var miles = ""
    @State private var roundTrip = false
    @State private var purpose: Mileage.Purpose = .business
    @State private var date = Date()
    @State private var justAdded: UUID?
    @State private var showExport = false
    @State private var seeded = false
    @State private var finding = false
    @State private var routeNote: String?
    @State private var waiting = 0

    @State private var year = Calendar.current.component(.year, from: Date())
    @State private var editing: Mileage.Trip?
    @AppStorage("mileage.km") private var km = Mileage.Rule.usual()
    @AppStorage("mileage.rate") private var own = ""
    @AppStorage(InvoiceStore.currencyKey) private var currency = Invoice.localCurrency
    private var rule: Mileage.Rule { .init(km: km, own: Amount.parse(own).flatMap { $0 > 0 ? $0 : nil }, currency: currency) }
    private var thisYear: Int { Calendar.current.component(.year, from: Date()) }
    /// A day in the year being looked at.
    private var inYear: Date { year == thisYear ? Date() : Calendar.current.date(from: DateComponents(year: year, month: 12, day: 31, hour: 12)) ?? Date() }
    private func estimate(_ v: Double) -> String { rule.own == nil ? Invoice.money(v, currency: "USD", locale: Locale(identifier: "en_US")) : Invoice.money(v, currency: currency) }

    var body: some View {
        ToolPage(title: "Business Miles", subtitle: "Log a drive in seconds. See your miles and a rough deduction, and send the year to your accountant.") {
            HowTo("mileage", [
                "Type where you went, why, and how far — or tap one of your usual trips.",
                "Round trip counts the drive both ways.",
                "See this month and this year, with a rough deduction at the IRS standard rate.",
                "Send the year as a spreadsheet (Numbers or Excel) to your accountant.",
            ])
            summary
            if waiting > 0 { noticed }
            form
            if !log.trips.isEmpty { list }
            Text(L("Your log stays on your phone. Places are looked up with Apple Maps, only when you ask.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }
        .sheet(isPresented: $showExport) { NavigationStack { exportSheet } }
        .onAppear { seedForTests(); waiting = SmartRunStore.shared.drives.count }
    }

    // MARK: Summary

    private var summary: some View {
        let month = Mileage.totals(log.trips, in: .month, of: Date(), rule: rule)
        let yr = Mileage.totals(log.trips, in: .year, of: inYear, rule: rule), years = Mileage.years(log.trips)
        let r = Mileage.rate(.business, year: year)
        return VStack(alignment: .leading, spacing: HandySpacing.s8) {
            if years.count > 1 { HandyFlow(spacing: 6) { ForEach(years.prefix(6), id: \.self) { y in HChip(text: String(y), selected: year == y) { year = y }.accessibilityIdentifier("mileage-year-\(y)") } } }
            HStack(spacing: 0) {
                stat(month.total, L(km ? "km this month" : "miles this month"))
                Rectangle().fill(HandyColor.border).frame(width: 1, height: 34)
                stat(yr.total, String(format: L(km ? "km in %d" : "miles in %d"), year))
            }
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(year == thisYear ? L("Rough deduction this year") : String(format: L("Rough deduction for %d"), year)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    Text(km && rule.own == nil ? "—" : estimate(yr.estimate))
                        .font(.nunito(size: 24, weight: .bold)).monospacedDigit().foregroundStyle(HandyColor.textPrimary)
                        .accessibilityIdentifier("mileage-estimate")
                }
                Spacer()
                if !log.trips.isEmpty {
                    Button { showExport = true } label: { Label(L("Send to accountant"), systemImage: "tablecells") }
                        .compactButton().accessibilityIdentifier("mileage-export")
                }
            }
            HStack(spacing: HandySpacing.s8) {
                Segments(L("Units"), selection: $km) { Text(L("miles")).tag(false); Text("km").tag(true) }.frame(width: 130)
                TextField(L(km ? "Your rate per km" : "Your own rate (optional)"), text: $own).keyboardType(.decimalPad).bizField().accessibilityIdentifier("mileage-rate")
            }
            if rule.own != nil {
                Text(String(format: L("At your own rate: %1$@ for each %2$@. An estimate, not tax advice."), estimate(rule.own ?? 0), rule.unit)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            } else if km {
                Text(L("Type the rate your tax office or employer allows for a kilometre to see an estimate.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            } else {
            Text(String(format: L("At the IRS standard rate for %d: %@ a business mile. An estimate, not tax advice — your accountant decides what you can claim."),
                        r.year, String(format: "$%.3f", r.rate)))
                .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            if Mileage.changedMidYear(r.year) {
                Text(L("The rate went up on 1 July; drives before then count at the earlier rate."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
            }
            }
        }
        .cardStyle()
    }

    private func stat(_ v: Double, _ label: String) -> some View {
        VStack(spacing: 1) {
            Text(String(format: "%.1f", v)).font(.nunito(size: 22, weight: .bold)).monospacedDigit().foregroundStyle(HandyColor.textPrimary)
            Text(label).font(.nunito(size: 11, weight: .medium)).foregroundStyle(HandyColor.textSecondary).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    // MARK: Drives the phone noticed

    /// Drives Find my car already saw (when it's on): sorted in a tap each instead of typed.
    private var noticed: some View {
        NavigationLink { SmartDrivesReview() } label: {
            HStack(spacing: HandySpacing.s8) {
                Image(systemName: "car.fill").foregroundStyle(HandyColor.accent).frame(width: 26)
                Text(waiting == 1 ? L("1 drive noticed this week. Was it for work?") : String(format: L("%d drives noticed this week. Which were for work?"), waiting))
                    .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 4)
                Image(systemName: "chevron.right").foregroundStyle(HandyColor.textSecondary)
            }
            .cardStyle()
        }
        .buttonStyle(.plain).accessibilityIdentifier("mileage-noticed")
    }

    // MARK: Add a drive

    private var form: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L(editing == nil ? "Add a drive" : "Change this drive")).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary)
            let usual = Mileage.usual(log.trips)
            if !usual.isEmpty {
                Text(L("Your usual trips — tap to fill in")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
                HandyFlow(spacing: 6) {
                    ForEach(usual) { t in
                        HChip(text: "\(t.to.isEmpty ? t.why : t.to) · \(String(format: "%g", Mileage.round1(t.distance(km: km) / (t.roundTrip ? 2 : 1)))) \(rule.unit)", selected: false) {
                            from = t.from; to = t.to; why = t.why; miles = typed(t); roundTrip = t.roundTrip; purpose = t.purpose
                        }
                    }
                }
            }
            HStack(spacing: HandySpacing.s8) {
                TextField(L("From"), text: $from).bizField().frame(maxWidth: .infinity).accessibilityIdentifier("mileage-from")
                Image(systemName: "arrow.right").foregroundStyle(HandyColor.textSecondary).accessibilityHidden(true)
                TextField(L("To"), text: $to).bizField().frame(maxWidth: .infinity).accessibilityIdentifier("mileage-to")
            }
            if filled(from), filled(to) {
                Button(action: findMiles) {
                    HStack(spacing: 6) {
                        if finding { ProgressView() } else { Image(systemName: "point.topleft.down.to.point.bottomright.curvepath") }
                        Text(L(finding ? "Looking up the road…" : km ? "Work out the kilometres" : "Work out the miles"))
                    }.frame(maxWidth: .infinity)
                }
                .secondaryButton().disabled(finding).accessibilityIdentifier("mileage-find")
            }
            if let routeNote {
                Text(routeNote).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("mileage-route-note")
            }
            TextField(L("Why — e.g. client visit, supplies run"), text: $why).bizField().accessibilityIdentifier("mileage-why")
            HStack(spacing: HandySpacing.s8) {
                TextField(L(km ? "Kilometres" : "Miles"), text: $miles).keyboardType(.decimalPad).bizField().frame(width: 100).accessibilityIdentifier("mileage-miles")
                Toggle(L("Round trip"), isOn: $roundTrip).tint(HandyColor.accent).font(HandyFont.caption).accessibilityIdentifier("mileage-round")
            }
            // Purpose chips wrap, and the date has its own row, so nothing ever pushes the page wider than the screen.
            HandyFlow(spacing: HandySpacing.s8) {
                ForEach(Mileage.Purpose.allCases) { p in HChip(text: L(p.title), selected: purpose == p) { purpose = p } }
            }
            DatePicker(L("When"), selection: $date, in: ...Date(), displayedComponents: .date)
                .font(HandyFont.caption).tint(HandyColor.accent)
            Button(action: add) { Label(L(editing == nil ? "Add drive" : "Save"), systemImage: editing == nil ? "plus.circle.fill" : "checkmark").frame(maxWidth: .infinity) }
                .primaryButton().disabled(number(miles) <= 0).accessibilityIdentifier("mileage-add")
            if editing != nil { Button(L("Cancel")) { clear() }.textButton() }
            if number(miles) <= 0, !km {
                Text(L("Type how many miles the drive was.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
        }
        .cardStyle()
    }

    // MARK: The log

    private var list: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Your drives")).font(HandyFont.cardTitle).foregroundStyle(HandyColor.textPrimary)
            ForEach(log.trips.prefix(30)) { t in
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: t.purpose == .business ? "briefcase.fill" : t.purpose == .medical ? "cross.case.fill" : "heart.fill")
                        .foregroundStyle(HandyColor.accent).frame(width: 26).accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 1) {
                        Text([t.from, t.to].filter { !$0.isEmpty }.joined(separator: " → ").isEmpty ? L(t.purpose.title) : [t.from, t.to].filter { !$0.isEmpty }.joined(separator: " → "))
                            .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(1)
                        Text(t.date.formatted(.dateTime.month(.abbreviated).day()) + (t.why.isEmpty ? "" : " · " + t.why) + (t.roundTrip ? " · " + L("round trip") : ""))
                            .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).lineLimit(1)
                    }
                    Spacer(minLength: 4)
                    Text(String(format: "%.1f \(rule.unit)", t.distance(km: km))).font(HandyFont.bodyStrong).monospacedDigit().foregroundStyle(HandyColor.textPrimary)
                }
                .padding(.vertical, 4)
                .background(justAdded == t.id ? HandyColor.accentSoft : .clear, in: RoundedRectangle(cornerRadius: 8))
                .contentShape(Rectangle()).onTapGesture { change(t) }
                .contextMenu { Button { change(t) } label: { Label(L("Change"), systemImage: "pencil") }; Button(role: .destructive) { log.remove(t.id) } label: { Label(L("Delete"), systemImage: "trash") } }
                .accessibilityElement(children: .combine)
                .accessibilityAction(named: L("Delete")) { log.remove(t.id) }
            }
            if log.trips.count > 30 {
                Text(String(format: L("And %d more in the spreadsheet."), log.trips.count - 30)).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            Text(L("Tap a drive to change it; touch and hold to delete.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
        }
        .cardStyle()
    }

    // MARK: Send the year (previewed first)

    private var exportSheet: some View {
        let rows = log.trips.filter { Calendar.current.component(.year, from: $0.date) == year }.sorted { $0.date < $1.date }
        let t = Mileage.totals(log.trips, in: .year, of: inYear, rule: rule)
        return ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(String(format: L(km ? "%d drives · %@ km · about %@" : "%d drives · %@ miles · about %@"), t.trips, String(format: "%.1f", t.total), estimate(t.estimate)))
                    .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                // The spreadsheet as it will open: the first rows, before it's sent.
                VStack(spacing: 0) {
                    previewRow(["Date", "To", "Why", km ? "km" : "Miles"], head: true)
                    ForEach(rows.prefix(8)) { r in
                        previewRow([r.date.formatted(.dateTime.month(.twoDigits).day(.twoDigits)), r.to, r.why, String(format: "%.1f", r.distance(km: km))])
                    }
                    if rows.count > 8 { previewRow(["…", "", "", ""]) }
                    previewRow(["Total", "", "", String(format: "%.1f", t.total)], head: true)
                }
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(HandyColor.border, lineWidth: 1))
                .accessibilityIdentifier("mileage-preview")
                if let u = log.file(year: year, rule: rule) {
                    ShareLink(item: u, preview: SharePreview(Mileage.fileName(year: year))) {
                        Label(L("Send spreadsheet"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity)
                    }.primaryButton().accessibilityIdentifier("mileage-send")
                }
                Text(L("Opens in Numbers, Excel or Google Sheets. Each drive is a row, with the rate and estimate beside it."))
                    .font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            .padding(HandySpacing.gutter)
        }
        .navigationTitle(String(format: L("Mileage %d"), year)).navigationBarTitleDisplayMode(.inline)
        .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { showExport = false } } }
    }

    private func previewRow(_ cells: [String], head: Bool = false) -> some View {
        HStack(spacing: 6) {
            ForEach(Array(cells.enumerated()), id: \.offset) { i, c in
                Text(i == 0 || i == 3 ? c : L(c)).font(.nunito(size: 12, weight: head ? .semibold : .regular)).lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: i == 3 ? .trailing : .leading)
            }
        }
        .foregroundStyle(HandyColor.textPrimary)
        .padding(.horizontal, 8).padding(.vertical, 6)
        .background(head ? HandyColor.surface : .clear)
    }

    // MARK: Logic

    private func number(_ s: String) -> Double {
        Amount.parse(s) ?? 0
    }

    private func filled(_ s: String) -> Bool { s.trimmingCharacters(in: .whitespaces).count > 1 }

    private func findMiles() {
        let a = from, b = to
        finding = true; routeNote = nil
        Task {
            let r = await MileageRoute.find(from: a, to: b)
            finding = false
            guard a == from, b == to else { return }   // changed meanwhile: the answer is for another drive
            if let r {
                miles = Amount.typed(km ? Mileage.round1(r.miles * Mileage.perMile) : r.miles)
                routeNote = String(format: L("One way, %@ to %@. Not right? Add the town."), r.from, r.to)
                HandyHaptics.success()
            } else { routeNote = L("Couldn't find a road between those two. Add the town, or type the miles.") }
        }
    }

    private func add() {
        let m = number(miles)
        guard m > 0 else { return }
        var t = editing ?? Mileage.Trip(date: date, from: "", to: "", why: "", miles: 0)
        t.date = date; t.from = from.trimmingCharacters(in: .whitespaces); t.to = to.trimmingCharacters(in: .whitespaces); t.why = why.trimmingCharacters(in: .whitespaces)
        t.miles = km ? m / Mileage.perMile : m; t.km = km ? m : nil; t.roundTrip = roundTrip; t.purpose = purpose
        withAnimation { if editing != nil { log.update(t) } else { log.add(t) }; justAdded = t.id }
        HandyHaptics.success(); clear()
    }
    private func clear() { editing = nil; from = ""; to = ""; why = ""; miles = ""; roundTrip = false; date = Date(); routeNote = nil }
    private func change(_ t: Mileage.Trip) {
        editing = t; from = t.from; to = t.to; why = t.why; miles = typed(t); roundTrip = t.roundTrip; purpose = t.purpose; date = t.date; routeNote = nil; HandyHaptics.light()
    }
    /// One way, in the unit on screen.
    private func typed(_ t: Mileage.Trip) -> String { Amount.typed(km ? t.km ?? Mileage.round1(t.miles * Mileage.perMile) : t.km == nil ? t.miles : Mileage.round1(t.miles)) }

    /// UI tests and screenshots (`-sample`): a filled-in drive from a made-up business.
    private func seedForTests() {
        guard !seeded, Launch.args.contains("-sample"), Launch.uitest || Launch.screenshots else { return }
        seeded = true
        from = "Shop"; to = "Jordan Lee, 14 Maple Ave"; why = "Fix kitchen faucet"; miles = "12.4"; roundTrip = true
    }
}

extension View {
    /// A text box on the Business tools: the same look as Invoices & Quotes.
    func bizField() -> some View {
        padding(HandySpacing.s8).frame(minHeight: 44)
            .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(HandyColor.border, lineWidth: 1))
    }
}

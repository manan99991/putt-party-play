import Foundation

extension Date {
    /// "8:00 AM", "20:00": the time as the app's language and the phone's region write it.
    var saidTime: String { formatted(Date.FormatStyle(date: .omitted, time: .shortened, locale: Localizer.shared.locale)) }
    /// "Dec 22, 2026".
    var saidDay: String { formatted(Date.FormatStyle(date: .abbreviated, time: .omitted, locale: Localizer.shared.locale)) }
    var saidLongDay: String { formatted(Date.FormatStyle(date: .long, time: .omitted, locale: Localizer.shared.locale)) }
}

enum AlertWords {
    static var test: String { L("Test") + " · " }

    /// iPhone keeps an alert's words from the moment it was booked. After a change of language they are all booked again.
    @MainActor static func rebook() {
        ToolNotifications.shared.install()        // the buttons on alerts, and the medicines
        PlannerStore.rescheduleMorning(PlannerStore.shared.entries)
        for r in ReceiptStore.saved() { if r.warrantyEnds != nil { WarrantyReminders.schedule(r) }; if r.returnBy != nil { ReturnReminders.schedule(r) } }
        for i in SortedStore.readItems() where !i.done { SortedLetters.schedule(i) }
        let d = UserDefaults.standard
        if d.bool(forKey: "daydiary.remind") { DayDiary.scheduleReminder(hour: d.object(forKey: "daydiary.hour") as? Int ?? 21, minute: d.integer(forKey: "daydiary.minute")) }
        if d.bool(forKey: MonthReviewNotify.onKey) { MonthReviewNotify.schedule(hour: d.object(forKey: MonthReviewNotify.hourKey) as? Int ?? 10, minute: d.integer(forKey: MonthReviewNotify.minuteKey)) }
        ToolSchedules.sync(ChainStore.load())
        Task {
            if RestNight.on { await RestNight.set(on: true, hour: RestNight.hour, minute: RestNight.minute) }
            if ContactBackupReminder.every > 0 { await ContactBackupReminder.set(every: ContactBackupReminder.every) }
            if MedCare.weeklyOn { await MedCare.setWeekly(true, name: MedCare.caregiverName) }
            if BirthdayReminders.on, ContactsEngine.authorized() { let people = await Task.detached { ContactBook.load().people }.value; BirthdayReminders.refresh(people) }
            await NextUpFeed.refresh()
        }
    }
}

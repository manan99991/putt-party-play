import SwiftUI

/// The date of a receipt that couldn't be read: empty, with "Check the date", never another day put there without a word. 23 Dec, from the Android
/// check: a date picker always shows some day, so a missing date looked like today's and was saved as that. Tapping it starts from the day the
/// photo was taken (when that's known), and from then on it's the person's own choice.
struct DateAsk: View {
    let date: Date?
    /// Where the picker starts.
    var start: Date? = nil
    let set: (Date) -> Void
    @State private var picking = false
    var body: some View {
        if date == nil, !picking {
            Button { picking = true; set(min(start ?? Date(), Date())) } label: { Label(L("Check the date"), systemImage: "calendar.badge.exclamationmark").lineLimit(1) }
                .font(HandyFont.caption).foregroundStyle(HandyColor.amber).buttonStyle(.plain).padding(.horizontal, 4).frame(minHeight: 44, alignment: .leading)
                .contentShape(Rectangle()).accessibilityIdentifier("receipt-date-check")
        } else if picking {
            DatePicker(L("Date"), selection: Binding(get: { date ?? start ?? Date() }, set: set), in: ...Date(), displayedComponents: .date)
                .font(HandyFont.caption).tint(HandyColor.accent).padding(.horizontal, 4).accessibilityIdentifier("receipt-date")
        }
    }
}

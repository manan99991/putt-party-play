import SwiftUI

/// The card to hold out to the waiter: large, on white, in their language.
struct WaiterCardPage: View {
    let order: [(name: String, count: Int)]
    let diets: Set<MenuReader.Diet>
    let names: [String]
    @State private var language = ""
    @AppStorage("menu.waiter.extra") private var extra = ""
    @StateObject private var speaker = Speaker()
    @Environment(\.dismiss) private var dismiss
    private var text: String { WaiterCard.text(order: order, diets: diets, extra: extra, language: language) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: HandySpacing.s16) {
                    Text(text).font(.system(size: 26, weight: .semibold)).foregroundStyle(.black).fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(20).background(.white, in: RoundedRectangle(cornerRadius: 16)).accessibilityIdentifier("waiter-card")
                    Picker(L("Their language"), selection: $language) { ForEach(WaiterCard.languages, id: \.self) { Text(Locale.current.localizedString(forLanguageCode: $0) ?? $0).tag($0) } }
                    TextField(L("Something else you can't eat, in their words"), text: $extra).textFieldStyle(.handy)
                    HStack(spacing: HandySpacing.s8) {
                        Button { speaker.speaking ? speaker.stop() : speaker.say(text) } label: { Label(L(speaker.speaking ? "Stop" : "Say it"), systemImage: "speaker.wave.2").frame(maxWidth: .infinity) }.secondaryButton()
                        ShareButton(item: text) { Label(L("Share"), systemImage: "square.and.arrow.up").frame(maxWidth: .infinity) }.secondaryButton()
                    }
                    Text(L("With an allergy, wait for a clear answer before you eat.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                }.padding(HandySpacing.gutter)
            }
            .background(Ground()).navigationTitle(L("For the waiter")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button(L("Done")) { speaker.stop(); dismiss() } } }
        }
        .onAppear { if language.isEmpty { language = WaiterCard.language(for: names) } }
    }
}

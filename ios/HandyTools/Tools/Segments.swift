import SwiftUI

/// Two to seven choices side by side, all in sight — used everywhere in place of the system's segmented control. 20 Dec
/// (Manan: "selected text invisible"): the system control drew the picked choice's dark words on its own dark glass on some
/// pages (Free up space, Reclaim), and its colours can only be set for the whole app at once. This one paints its own:
/// the picked choice is the theme's accent with the text colour made for it, in every theme, on every page.
///
/// Written like a Picker: `Segments("Format", selection: $format) { ForEach(…) { Text(…).tag(…) } }`.
struct Segments<Value: Hashable, Content: View>: View {
    let title: String
    @Binding var selection: Value
    @ViewBuilder let content: () -> Content
    @Environment(\.isEnabled) private var enabled

    init(_ title: String, selection: Binding<Value>, @ViewBuilder content: @escaping () -> Content) {
        self.title = title; _selection = selection; self.content = content
    }

    var body: some View {
        HStack(spacing: 2) {
            Group(subviews: content()) { all in
                ForEach(all) { choice in
                    let value = choice.containerValues.tag(for: Value.self)
                    let on = value == selection
                    Button { if let value { selection = value } } label: {
                        choice.font(.nunito(size: 14, weight: on ? .semibold : .medium))
                            .lineLimit(1).minimumScaleFactor(0.65)
                            .foregroundStyle(on ? HandyColor.onAccent : HandyColor.textPrimary)
                            .padding(.horizontal, 4)
                            .frame(maxWidth: .infinity, minHeight: 34)
                            .background(on ? HandyColor.accent : Color.clear, in: Capsule())
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
                }
            }
        }
        .padding(3)
        .background(HandyColor.surface, in: Capsule())
        .overlay(Capsule().stroke(HandyColor.border, lineWidth: 1))
        .opacity(enabled ? 1 : 0.5)
        .sensoryFeedback(.selection, trigger: selection)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(title)
    }
}

import SwiftUI

/// Ask your stuff: a question in your own words, answered with your own items and nothing else. Every answer shows where it
/// comes from and opens there. Built from what's on the phone; nothing is sent or stored.
struct AskStuffView: View {
    @State private var question = ""
    @State private var everything: [AskStuff.Item]?
    @State private var answer: AskStuff.Answer?
    @State private var asked = ""
    @FocusState private var typing: Bool
    /// A question already asked in Home's box: answered as the page opens.
    @MainActor static var from: String?
    static let tries = ["Receipts from last month", "Unpaid invoices", "How many miles did I drive this year?"]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(L("Ask about anything you keep in Tenzy: receipts, things you own, tasks, invoices, miles, medicines, results and sheets. The Vault and your diary stay closed.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                HStack(spacing: HandySpacing.s8) {
                    Image(systemName: "magnifyingglass").foregroundStyle(HandyColor.textSecondary)
                    TextField(L("What did the drill cost?"), text: $question).font(HandyFont.body).submitLabel(.search).focused($typing).onSubmit { ask() }
                        .accessibilityIdentifier("ask-field")
                    if !question.isEmpty { Button { question = ""; answer = nil } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(HandyColor.textSecondary).frame(width: 44, height: 44) }.accessibilityLabel(L("Clear")) }
                }
                .padding(.horizontal, HandySpacing.s12).frame(minHeight: 52)
                .background(HandyColor.surface, in: RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                if answer == nil {
                    ForEach(Self.tries, id: \.self) { t in Button { question = L(t); ask() } label: { Label(L(t), systemImage: "sparkle.magnifyingglass").frame(maxWidth: .infinity, alignment: .leading) }.textButton() }
                }
                if let a = answer { results(a) }
            }.padding(HandySpacing.gutter)
        }
        .scrollDismissesKeyboard(.immediately)
        .background(Ground())
        .navigationTitle(L("Ask your stuff")).navigationBarTitleDisplayMode(.inline)
        .task { if let f = Self.from { Self.from = nil; question = f; asked = f }; everything = await AskStuff.gather(); if !asked.isEmpty { ask() } }
    }

    @ViewBuilder private func results(_ a: AskStuff.Answer) -> some View {
        if let line = a.line { Text(line).font(HandyFont.title).foregroundStyle(HandyColor.textPrimary).textSelection(.enabled).accessibilityIdentifier("ask-line") }
        if a.items.isEmpty {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(L(everything?.isEmpty == true ? "There's nothing kept in Tenzy yet. Save a receipt or a task and ask again." : "Nothing you keep in Tenzy matches that.")).font(HandyFont.body).foregroundStyle(HandyColor.textPrimary)
                NavigationLink(value: "memory") { Label(L("Look in my photos"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity) }.secondaryButton()
            }.frame(maxWidth: .infinity, alignment: .leading).cardStyle().accessibilityIdentifier("ask-none")
        }
        ForEach(a.items) { i in
            NavigationLink(value: i.source.page) {
                HStack(alignment: .top, spacing: HandySpacing.s12) {
                    Image(systemName: i.source.icon).foregroundStyle(HandyColor.accent).frame(width: 28)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(i.title).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).lineLimit(2)
                        if !i.detail.isEmpty { Text(i.detail).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2) }
                        Text([L(i.source.name), i.date.map { $0.formatted(Date.FormatStyle(date: .abbreviated, time: .omitted).locale(Localizer.shared.locale)) } ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                    }
                    Spacer(minLength: 0)
                    if !i.amount.isEmpty { Text(i.amount).font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary).monospacedDigit() }
                    Image(systemName: "chevron.right").font(.caption).foregroundStyle(HandyColor.textSecondary)
                }.frame(maxWidth: .infinity, alignment: .leading).multilineTextAlignment(.leading).cardStyle(padding: HandySpacing.s12)
            }.buttonStyle(.plain)
        }
    }

    private func ask() {
        asked = question.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !asked.isEmpty, let all = everything else { return }
        typing = false
        let q = asked
        Task {
            let a = await Task.detached(priority: .userInitiated) { AskStuff.answer(q, in: all) }.value
            if q == asked { answer = a }
        }
    }
}

import SwiftUI
import UIKit
import UserNotifications

/// The abandoned-tool nudge (Manan: "if they leave a tool in the middle, remind them — you gave us this information,
/// it's ready, would you like to go forward?").
///
/// A tool that takes real input records a draft while there's unsaved input, and clears it the moment the input is
/// emptied or the job is finished. If a draft is left behind:
///   • Home shows a gentle "You started <tool> — pick up where you left off?" bar (`DraftNudgeBanner`);
///   • if the person has left the app, one opt-in notification says the same, and tapping it reopens *that exact
///     tool* (not Home) with the text restored.
///
/// It's general, not per-tool: a tool adopts it with a single line — `.toolDraft(id:active:summary:text:)` — and the
/// store, the Home bar and the notification all behave the same for every tool. The draft text is restored when the
/// tool reopens via `ToolDraft.shared.text(for:)`.
@MainActor final class ToolDraft: ObservableObject {
    static let shared = ToolDraft()

    struct Draft: Codable, Identifiable, Equatable {
        var id: String          // tool id
        var toolName: String    // human name, for the nudge copy
        var summary: String     // a short "what you had" line
        var text: String        // the input to restore
        var at: Date
    }

    @Published private(set) var drafts: [String: Draft] = [:]

    private let key = "tenzy.tooldrafts.v1"
    private init() { load() }

    /// Record (or refresh) the draft for a tool. Called while the tool has unsaved input.
    func note(_ id: String, summary: String, text: String) {
        let name = TOOLS.first { $0.id == id }?.name ?? id
        drafts[id] = Draft(id: id, toolName: name, summary: summary, text: text, at: Date())
        save()
    }

    /// Forget a tool's draft — on finish, on share, or when the input goes empty. Safe to call when there is none.
    func clear(_ id: String) {
        guard drafts[id] != nil else { return }
        drafts[id] = nil
        save()
    }

    func draft(for id: String) -> Draft? { drafts[id] }
    /// The text to put back when a tool reopens (empty if there's no draft).
    func text(for id: String) -> String { drafts[id]?.text ?? "" }

    /// The most recent unfinished draft, if any — what Home offers to pick up and the leave-notification names.
    var latest: Draft? { drafts.values.max { $0.at < $1.at } }
    var hasAny: Bool { !drafts.isEmpty }

    // MARK: leave-notification

    /// On leaving the app with a draft waiting, post one notification so the person knows it's ready to carry on.
    /// Reuses the tool-notification tap routing (userInfo["open"]) so tapping it reopens that exact tool. Only when
    /// notifications are already allowed — this never raises a prompt on its own.
    func notifyOnLeaveIfPending() {
        guard let d = latest else { return }
        UNUserNotificationCenter.current().getNotificationSettings { s in
            guard s.authorizationStatus == .authorized || s.authorizationStatus == .provisional else { return }
            let c = UNMutableNotificationContent()
            c.title = L("You started") + " " + L(d.toolName)
            c.body = L("It's ready when you are — tap to pick up where you left off.")
            c.threadIdentifier = "tooldraft"
            c.userInfo = ["open": d.id]
            let req = UNNotificationRequest(identifier: "tooldraft-\(d.id)", content: c, trigger: nil)
            UNUserNotificationCenter.current().add(req)
        }
    }

    // MARK: storage

    private func load() {
        guard let data = UserDefaults.standard.data(forKey: key),
              let list = try? JSONDecoder().decode([Draft].self, from: data) else { return }
        drafts = Dictionary(uniqueKeysWithValues: list.map { ($0.id, $0) })
    }

    private func save() {
        let list = Array(drafts.values)
        if let data = try? JSONEncoder().encode(list) { UserDefaults.standard.set(data, forKey: key) }
    }
}

extension View {
    /// One-line adoption for the abandoned-tool nudge. `active` is "there is unsaved input right now"; while it's
    /// true the draft is kept and refreshed with `text`, and the moment it goes false (finished, shared, or emptied)
    /// the draft is cleared, so a finished tool never nags.
    func toolDraft(id: String, active: Bool, summary: String, text: String) -> some View {
        modifier(ToolDraftModifier(id: id, active: active, summary: summary, text: text))
    }
}

private struct ToolDraftModifier: ViewModifier {
    let id: String
    let active: Bool
    let summary: String
    let text: String

    func body(content: Content) -> some View {
        content
            .onChange(of: active) { _, on in
                if on { ToolDraft.shared.note(id, summary: summary, text: text) }
                else { ToolDraft.shared.clear(id) }
            }
            .onChange(of: text) { _, t in
                if active { ToolDraft.shared.note(id, summary: summary, text: t) }
            }
            // Only ever note on appear, never clear here: the tool restores its draft text in its own onAppear, and
            // clearing on appear could race ahead of that restore and wipe the draft before it's read. Clearing
            // happens when `active` goes false during the session (finished, shared or emptied).
            .onAppear { if active { ToolDraft.shared.note(id, summary: summary, text: text) } }
    }
}

/// The app-wide "pick up where you left off" bar, shown over Home when a tool was left mid-way. Mirrors the
/// DeletedBanner pattern: an additive overlay, never part of a tool screen.
struct DraftNudgeBanner: View {
    @ObservedObject private var store = ToolDraft.shared
    @State private var dismissed = false

    var body: some View {
        Group {
            if let d = store.latest, !dismissed {
                let title = L("You started") + " " + L(d.toolName)
                VStack(alignment: .leading, spacing: HandySpacing.s8) {
                    Label(title, systemImage: "arrow.uturn.forward.circle.fill")
                        .font(HandyFont.bodyStrong).foregroundStyle(HandyColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                    if !d.summary.isEmpty {
                        Text(d.summary).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).lineLimit(2)
                    }
                    HStack {
                        Button(L("Not now")) { withAnimation { dismissed = true } }
                            .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(minHeight: 44)
                            .accessibilityIdentifier("draft-dismiss")
                        Spacer(minLength: 8)
                        Button(L("Continue")) {
                            let id = d.id
                            withAnimation { dismissed = true }
                            NotificationCenter.default.post(name: .openTool, object: id)
                        }
                        .font(HandyFont.bodyStrong).frame(minWidth: 44, minHeight: 44)
                        .accessibilityIdentifier("draft-continue")
                    }
                }
                .padding(HandySpacing.s12)
                .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
                .padding(.horizontal, HandySpacing.gutter).padding(.bottom, 90)
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .accessibilityIdentifier("draft-banner")
            }
        }
        // A fresh draft (or a tool just reopened) un-dismisses the bar for next time.
        .onChange(of: store.latest?.at) { _, _ in dismissed = false }
    }
}

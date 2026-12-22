import SwiftUI

/// What "This isn't right" can offer on the result being shown: another try, and what ran (for a message to the maker).
struct NotRightOffer {
    var retry: (() -> Void)? = nil
    var steps: String = ""
}
private struct NotRightKey: EnvironmentKey { static let defaultValue: NotRightOffer? = nil }
extension EnvironmentValues { var notRight: NotRightOffer? { get { self[NotRightKey.self] } set { self[NotRightKey.self] = newValue } } }

/// Under every result: "This isn't right". Try it another way where there is one, or tell the maker. Nothing is sent by
/// itself: it opens an email the person reads and sends, and their file is never in it.
struct NotRight: View {
    var tool: String = ""
    @Environment(\.notRight) private var offer
    @State private var asking = false
    @State private var noMail = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button { asking = true } label: { Text(L("This isn't right")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).frame(minHeight: 32) }
                .buttonStyle(.plain).accessibilityIdentifier("not-right")
            if noMail {
                Text("\(L("There's no email app set up on this phone. Write to")) \(SUPPORT_EMAIL)").font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary).textSelection(.enabled)
            }
        }
        .confirmationDialog(L("What would help?"), isPresented: $asking, titleVisibility: .visible) {
            if let retry = offer?.retry { Button(L("Try it another way")) { retry() } }
            Button(L("Tell the maker what went wrong")) {
                guard let u = Self.mail(tool: tool.isEmpty ? Diagnostics.shared.currentTool : tool, steps: offer?.steps ?? "") else { return }
                UIApplication.shared.open(u) { ok in noMail = !ok }
            }
            Button(L("Cancel"), role: .cancel) {}
        } message: { Text(L("The message opens in your email for you to read first. Your file isn't in it.")) }
    }

    static func mail(tool: String, steps: String, version: String = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "?") -> URL? {
        var c = URLComponents(); c.scheme = "mailto"; c.path = SUPPORT_EMAIL
        let lines = ["What was wrong with the result:", "", "", "Tool: \(tool)", steps.isEmpty ? nil : "Steps: \(steps)", "Tenzy \(version), iOS \(ProcessInfo.processInfo.operatingSystemVersionString)"].compactMap { $0 }
        c.queryItems = [URLQueryItem(name: "subject", value: "Tenzy: a result wasn't right"), URLQueryItem(name: "body", value: lines.joined(separator: "\n"))]
        return c.url
    }
}

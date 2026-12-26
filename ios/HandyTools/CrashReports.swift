import Foundation
import SwiftUI
import MetricKit

/// Crashes and freezes, summed up on the phone (25 Dec, Manan: bug reports should reach the developer without him asking).
/// iOS's own MetricKit hands Tenzy a report of each crash and hang, usually the next day. Tenzy keeps a short summary on the
/// phone only. Nothing leaves it unless the person taps "Send to developer", which opens an email they can read first, so
/// the privacy label stays "Data Not Collected".
final class CrashReports: NSObject, MXMetricManagerSubscriber, @unchecked Sendable {
    static let shared = CrashReports()

    struct Entry: Codable, Equatable, Identifiable {
        var id: String { "\(kind)-\(when.timeIntervalSince1970)-\(detail)" }
        let kind: String      // "crash" or "hang"
        let when: Date
        let detail: String    // what iOS said: the signal and exception, or how long it froze
        let version: String
    }

    static func start() { MXMetricManager.shared.add(shared) }

    func didReceive(_ payloads: [MXDiagnosticPayload]) {
        var add: [Entry] = []
        for p in payloads {
            let v = p.crashDiagnostics?.first?.metaData.applicationBuildVersion ?? Self.version
            for c in p.crashDiagnostics ?? [] { add.append(Entry(kind: "crash", when: p.timeStampEnd, detail: Self.crashLine(signal: c.signal?.intValue, exceptionType: c.exceptionType?.intValue, reason: c.terminationReason), version: v)) }
            for h in p.hangDiagnostics ?? [] { add.append(Entry(kind: "hang", when: p.timeStampEnd, detail: Self.hangLine(seconds: h.hangDuration.converted(to: .seconds).value), version: v)) }
        }
        guard !add.isEmpty else { return }
        Self.store(Self.merge(Self.load(), add))
    }

    // MARK: Pure, unit-tested

    static func crashLine(signal: Int?, exceptionType: Int?, reason: String?) -> String {
        let names = [6: "SIGABRT", 9: "SIGKILL", 10: "SIGBUS", 11: "SIGSEGV", 5: "SIGTRAP", 4: "SIGILL"]
        var parts: [String] = []
        if let s = signal { parts.append(names[s] ?? "signal \(s)") }
        if let e = exceptionType { parts.append("exception \(e)") }
        if let r = reason, !r.isEmpty { parts.append(String(r.prefix(120))) }
        return parts.isEmpty ? "crash" : parts.joined(separator: " · ")
    }
    static func hangLine(seconds: Double) -> String { String(format: "froze for %.1f s", seconds) }

    /// Newest first, no doubles, at most 50.
    static func merge(_ old: [Entry], _ new: [Entry]) -> [Entry] {
        var seen = Set<String>(), out: [Entry] = []
        for e in (new + old).sorted(by: { $0.when > $1.when }) where !seen.contains(e.id) { seen.insert(e.id); out.append(e) }
        return Array(out.prefix(50))
    }

    /// The counts in a person's words.
    static func summary(_ list: [Entry]) -> String {
        let c = list.filter { $0.kind == "crash" }.count, h = list.filter { $0.kind == "hang" }.count
        if c == 0 && h == 0 { return L("No crashes or freezes reported. All good.") }
        return String(format: L("%d crashes and %d freezes in the last reports."), c, h)
    }

    /// The email's text: device, version, and each entry. Nothing personal: no files, names or places.
    static func emailBody(_ list: [Entry], device: String, os: String, version: String) -> String {
        let f = ISO8601DateFormatter()
        var lines = ["Tenzy \(version) · \(device) · iOS \(os)", ""]
        lines += list.map { "\(f.string(from: $0.when))  \($0.kind)  \($0.version)  \($0.detail)" }
        return lines.joined(separator: "\n")
    }

    // MARK: On the phone

    static var version: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "" }
    private static var url: URL {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d.appendingPathComponent("crash-reports.json")
    }
    static func load() -> [Entry] { (try? Data(contentsOf: url)).flatMap { try? JSONDecoder().decode([Entry].self, from: $0) } ?? [] }
    static func store(_ l: [Entry]) { if let d = try? JSONEncoder().encode(l) { try? d.write(to: url, options: .atomic) } }
}

/// Settings › Help › Crashes and freezes.
struct CrashReportsView: View {
    @State private var list: [CrashReports.Entry] = []
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                Text(CrashReports.summary(list)).font(HandyFont.title).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("crash-summary")
                Text(L("iPhone tells Tenzy about a crash or freeze, usually a day later. It stays on this phone. Send it to the developer and it gets fixed in the next update."))
                    .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                ForEach(list) { e in
                    HStack(alignment: .top, spacing: HandySpacing.s8) {
                        Image(systemName: e.kind == "crash" ? "exclamationmark.triangle.fill" : "hourglass").foregroundStyle(HandyColor.amber)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(e.when.formatted(date: .abbreviated, time: .shortened)).font(HandyFont.bodyStrong)
                            Text("\(L(e.kind == "crash" ? "Crash" : "Freeze")) · \(e.detail)").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                        }
                    }
                }
                Button { send() } label: { Label(L("Send to developer"), systemImage: "envelope.fill").frame(maxWidth: .infinity) }
                    .primaryButton().accessibilityIdentifier("crash-send")
            }
            .padding(HandySpacing.gutter)
        }
        .background(Ground())
        .navigationTitle(L("Crashes and freezes"))
        .onAppear { list = CrashReports.load() }
    }
    private func send() {
        let body = CrashReports.emailBody(list, device: UIDevice.current.model, os: UIDevice.current.systemVersion, version: CrashReports.version)
        var c = URLComponents(); c.scheme = "mailto"; c.path = SUPPORT_EMAIL
        c.queryItems = [URLQueryItem(name: "subject", value: "Tenzy iOS \(CrashReports.version) crashes and freezes"), URLQueryItem(name: "body", value: body)]
        if let u = c.url { UIApplication.shared.open(u) }
    }
}

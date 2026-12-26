import SwiftUI

/// The result card for "What is this?" — an honest read of the best guess with how sure it is, any writing
/// or barcode found on the thing, and one-tap next steps tuned to what it is (a plant's care, where to buy a
/// product, a landmark in Maps). Every next step is a web search you choose to open; nothing leaves the phone
/// until you tap. When the picture is really a group of people, it says so instead of naming an object.
struct IdentifyResult: View {
    let text: String
    var photo: UIImage? = nil
    @Environment(\.openURL) private var openURL

    var body: some View {
        if let paper = Paper.decode(text) {
            PaperCard(read: paper, photo: photo)
        } else {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if let photo {
                    Image(uiImage: photo).resizable().scaledToFit().frame(maxHeight: 200).frame(maxWidth: .infinity)
                        .clipShape(RoundedRectangle(cornerRadius: HandyRadius.input, style: .continuous))
                }
                if isScene { scene } else if topLine == nil && barcode == nil { unsure } else { answer }
                CopyButton(text: text)
            }
        }
    }

    // MARK: - The honest answer

    private var answer: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            VStack(alignment: .leading, spacing: HandySpacing.s4) {
                if sure {
                    Text(label ?? "").font(HandyFont.title)
                    if let c = confidence {
                        Text(L("\(c)% sure")).font(HandyFont.caption)
                            .foregroundStyle(c >= 70 ? HandyColor.accent : HandyColor.amber)
                    }
                } else {
                    Text(L("Not sure — closest guesses")).font(HandyFont.body).foregroundStyle(HandyColor.amber)
                    if let label { Text(label).font(HandyFont.title) }
                }
                if let also { Text(L("Also: \(also)")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            }
            if let ocr { Label(L("Reads: \(ocr)"), systemImage: "text.viewfinder").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }
            if let barcode { Label(barcode, systemImage: "barcode").font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary) }

            // Next steps — web hand-offs, so nothing leaves the phone until you tap one.
            VStack(spacing: HandySpacing.s8) {
                if sure {
                    if let first = actions.first {
                        Button { openURL(first.url) } label: { Label(L(first.title), systemImage: first.icon).frame(maxWidth: .infinity) }.primaryButton()
                    }
                    ForEach(actions.dropFirst()) { a in
                        Button { openURL(a.url) } label: { Label(L(a.title), systemImage: a.icon).frame(maxWidth: .infinity) }.secondaryButton()
                    }
                    if let url = confirmURL {
                        Button { openURL(url) } label: { Label(L("Confirm on the web"), systemImage: "magnifyingglass").frame(maxWidth: .infinity) }.secondaryButton()
                    }
                } else {
                    if let url = confirmURL {
                        Button { openURL(url) } label: { Label(L("Search the web"), systemImage: "magnifyingglass").frame(maxWidth: .infinity) }.primaryButton()
                    }
                    ForEach(actions) { a in
                        Button { openURL(a.url) } label: { Label(L(a.title), systemImage: a.icon).frame(maxWidth: .infinity) }.secondaryButton()
                    }
                }
            }
        }
        .cardStyle(padding: HandySpacing.s16)
    }

    private var unsure: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L("No confident guess"), systemImage: "questionmark.circle").font(HandyFont.body)
            Text(L("No confident guess. Try filling the frame with the subject, in good light, against a plain background.")).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s16)
    }

    // MARK: - A people / scene, not an object

    private var scene: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Label(L(text.hasPrefix("A person") ? "A person" : "A photo of people"), systemImage: text.hasPrefix("A person") ? "person.fill" : "person.2").font(HandyFont.body)
            Text(text).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .cardStyle(padding: HandySpacing.s16)
    }

    // MARK: - Parsing the formatted result text

    private var lines: [String] { text.components(separatedBy: "\n") }
    private func value(_ prefix: String) -> String? {
        guard let line = lines.first(where: { $0.hasPrefix(prefix) }) else { return nil }
        return String(line.dropFirst(prefix.count)).trimmingCharacters(in: .whitespaces)
    }
    private var topLine: String? { value("Most likely:") }
    private var label: String? { topLine?.components(separatedBy: " — ").first?.trimmingCharacters(in: .whitespaces) }
    private var confidence: Int? {
        guard let tail = topLine?.components(separatedBy: " — ").last else { return nil }
        return Int(tail.filter { $0.isNumber })
    }
    private var also: String? { value("Also:") }
    private var ocr: String? { value("Text:") }
    private var barcode: String? { value("Barcode:") }
    /// Only the honest people notes are a scene; an empty answer is "not sure", never "a photo of people" (26 Dec: a
    /// tree with no guess was shown as people).
    private var isScene: Bool { topLine == nil && barcode == nil && (text.hasPrefix("A person") || text.hasPrefix("This looks like a photo of people")) }
    private var sure: Bool { (confidence ?? 0) >= 45 }

    private var confirmURL: URL? {
        let q = [label, ocr].compactMap { $0 }.joined(separator: " ")
        return q.isEmpty ? nil : search(q)
    }

    /// The card's own decision about what the thing is drives the buttons, never the label text alone.
    private var kind: Identifier.Category? { value("Kind:").flatMap(Identifier.Category.init(rawValue:)) }
    private var actions: [Identifier.Step] { label.map { Identifier.steps($0, text: ocr, barcode: barcode?.components(separatedBy: " ").first, category: kind) } ?? [] }

    private func search(_ q: String) -> URL? {
        guard let s = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else { return nil }
        return URL(string: "https://www.google.com/search?q=\(s)")
    }
}

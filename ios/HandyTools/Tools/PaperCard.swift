import SwiftUI

/// The answer when "What is this?" is pointed at writing: what kind of thing it is in plain words, what it says in
/// one line, the photo it came from, and then the right reader working in place — the schedule's names by day
/// ready for Calendar or a spreadsheet, the receipt's total ready to keep, the poster's event ready for Calendar,
/// the card's numbers ready for Contacts. No "Document 71%", no web search for the words on the page.
struct PaperCard: View {
    let read: Paper.Read
    let photo: UIImage?
    @State private var zoom = false
    @State private var papers: [PaperPart] = []
    @State private var paper = 0
    /// The words being shown: the picked one of several papers in the photo, or all of it.
    private var words: String { papers.indices.contains(paper) ? papers[paper].text : read.text }
    private var picture: UIImage? { papers.indices.contains(paper) ? papers[paper].picture : photo }

    var body: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s12) {
            HStack(alignment: .top, spacing: HandySpacing.s12) {
                if let photo {
                    Button { zoom = true } label: {
                        Image(uiImage: photo).resizable().scaledToFill().frame(width: 76, height: 76)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous)).contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityLabel(L("See the photo"))
                }
                VStack(alignment: .leading, spacing: 4) {
                    Label(L("What this is"), systemImage: icon).font(HandyFont.micro).foregroundStyle(HandyColor.accent)
                    Text(L(read.name)).font(HandyFont.title).fixedSize(horizontal: false, vertical: true)
                    if !read.gist.isEmpty {
                        Text(L(read.gist)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true)
                    }
                }
                Spacer(minLength: 0)
            }
            .cardStyle(padding: HandySpacing.s16)

            PaperChips(papers: papers, kind: read.kind == .card ? .card : .receipt, at: $paper)
            reader
        }
        .task {
            guard read.kind == .receipt || read.kind == .card, papers.isEmpty, let photo else { return }
            papers = await OffPool.run { PaperPart.several(in: photo) }
        }
        .sheet(isPresented: $zoom) { if let photo { ZoomPhoto(image: photo) } }
    }

    private var icon: String {
        switch read.kind {
        case .schedule: return "person.3.sequence"
        case .calendar: return "calendar"
        case .receipt: return "receipt"
        case .menu: return "fork.knife"
        case .label: return "pills"
        case .card: return "person.text.rectangle"
        case .poster: return "megaphone"
        case .bill: return "envelope.open"
        case .lists: return "checklist"
        case .page: return "doc.text"
        }
    }

    @ViewBuilder private var reader: some View {
        switch read.kind {
        case .schedule, .calendar, .lists:
            if let photo { BoardReview(photo: photo) } else { textBox }
        case .receipt:
            ReceiptResult(receipt: DataGrab.receipt(words), photo: picture, refineFrom: words).id(paper + papers.count)
        case .poster:
            let e = DataGrab.event(read.text, heights: DataGrab.heights(for: read.text))
            EventCard(event: ICSParse.Event(title: e.title, start: e.start, end: e.end, location: e.location, notes: e.notes, url: e.url.isEmpty ? nil : e.url), primary: true)
            textBox
        case .card, .bill:
            PullDetailsResult(text: words).id(paper + papers.count)
            textBox
        case .label:
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                ForEach(LabelFirst.parts(read.text), id: \.title) { p in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L(p.title)).font(HandyFont.bodyStrong)
                        ForEach(p.lines, id: \.self) { Text($0).font(HandyFont.body).textSelection(.enabled) }
                    }
                }
                Text(L("The label's own words. If anything is unclear, ask a pharmacist.")).font(HandyFont.micro).foregroundStyle(HandyColor.textSecondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading).cardStyle(padding: HandySpacing.s12)
        case .menu:
            if let photo {
                Button {
                    ToolHandoff.shared.put(.image(photo), for: "menu")
                    NotificationCenter.default.post(name: .openTool, object: "menu")
                } label: { Label(L("Read it in Menu Assistant"), systemImage: "fork.knife").frame(maxWidth: .infinity) }.primaryButton()
            }
            textBox
        case .page:
            textBox
        }
    }

    /// Everything read, in order — selectable, and one tap to copy.
    private var textBox: some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Text(L("Everything it says")).font(HandyFont.bodyStrong)
            ScrollView {
                Text(words).font(HandyFont.body).textSelection(.enabled).frame(maxWidth: .infinity, alignment: .leading)
            }.frame(maxHeight: 220).scrollBounceBehavior(.basedOnSize)
            CopyButton(text: words)
        }
        .cardStyle(padding: HandySpacing.s12)
    }
}

/// One of several papers found in one photo.
struct PaperPart: @unchecked Sendable {
    let picture: UIImage, text: String
    /// Empty when the photo holds one paper.
    static func several(in img: UIImage) -> [PaperPart] {
        let (page, ocr) = ChainText.readPage(img)
        for kind in [PaperSplit.Of.receipt, .card] {
            let p = PaperSplit.several(in: img, page: page, ocr: ocr, of: kind)
            if p.count > 1 { return p.map { PaperPart(picture: $0, text: ChainText.documentText(DocEngine.recognize($0))) }.filter { !$0.text.isEmpty } }
        }
        return []
    }
}

/// "Receipt 1 · Receipt 2" above the reading, when a photo held more than one.
struct PaperChips: View {
    let papers: [PaperPart]
    let kind: DataGrab.Kind
    @Binding var at: Int
    var body: some View {
        if papers.count > 1 {
            VStack(alignment: .leading, spacing: HandySpacing.s8) {
                Text(String(format: L(kind == .card ? "%d business cards in this photo" : "%d receipts in this photo"), papers.count)).font(HandyFont.bodyStrong)
                HandyFlow(spacing: HandySpacing.s8) {
                    ForEach(papers.indices, id: \.self) { i in
                        HChip(text: String(format: L(kind == .card ? "Card %d" : "Receipt %d"), i + 1), selected: at == i) { at = i }.accessibilityIdentifier("paper-\(i + 1)")
                    }
                }
            }
        }
    }
}

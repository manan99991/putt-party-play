import SwiftUI
import UIKit

/// What a Share button can send: words, a web link, or a file. A file is made (and copied to its steady place) only after the
/// tap and off the main thread, so building a spreadsheet or a PDF never holds the screen.
enum ShareThing {
    case words(String), link(URL), file(@Sendable () -> URL?)
}
protocol Shareable { var shareThing: ShareThing { get } }
extension String: Shareable { var shareThing: ShareThing { .words(self) } }
extension URL: Shareable { var shareThing: ShareThing { let u = self; return isFileURL ? .file { u } : .link(u) } }
/// Bytes with a name and a kind: a real, named file by the time another app sees it.
protocol ShareableFile: Shareable, Sendable { func shareFile() -> URL? }
extension ShareableFile { var shareThing: ShareThing { .file { shareFile() } } }

extension PNGFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "png") } }
extension GIFFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "gif") } }
extension JPEGFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "jpg") } }
extension HEICFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "heic") } }
extension PDFFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "pdf") } }
extension VCardFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "vcf") } }
extension CSVFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "csv") } }
extension ICSFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "ics") } }
extension TextFile: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: name, ext: "txt") } }
extension XLSXFile: ShareableFile { func shareFile() -> URL? { let d = data; return d.isEmpty ? nil : ShareTemp.write(d, name: fileName, ext: "xlsx") } }
extension TextFileOrData: ShareableFile { func shareFile() -> URL? { ShareTemp.write(data, name: "Tenzy", ext: ext) } }
struct PictureFile: ShareableFile, @unchecked Sendable {
    let image: UIImage; var name = "Picture"
    func shareFile() -> URL? { image.jpegData(compressionQuality: 0.95).flatMap { ShareTemp.write($0, name: name, ext: "jpg") } }
}

/// The one Share button in Tenzy (a check on the code fails on any other). It answers the finger at once, is never smaller
/// than a fingertip, shows it's working if the file takes a moment, and opens one Share sheet however often it's tapped.
struct ShareButton<Label: View>: View {
    private let things: () -> [ShareThing]
    private let label: Label
    @State private var frame: CGRect = .zero
    @State private var preparing = false

    init<T: Shareable>(item: @autoclosure @escaping () -> T, subject: Text? = nil, @ViewBuilder label: () -> Label) {
        things = { [item().shareThing] }; self.label = label()
    }
    init<S: Sequence>(items: @autoclosure @escaping () -> S, @ViewBuilder label: () -> Label) where S.Element: Shareable {
        things = { items().map(\.shareThing) }; self.label = label()
    }

    var body: some View {
        Button {
            HandyHaptics.light()
            SharePresenter.send(things(), from: frame == .zero ? nil : frame) { preparing = $0 }
        } label: {
            label.opacity(preparing ? 0.35 : 1).overlay { if preparing { ProgressView().accessibilityLabel(L("Getting it ready…")) } }
        }
        .background(GeometryReader { g in Color.clear.onAppear { frame = g.frame(in: .global) }
            .onChange(of: g.frame(in: .global)) { _, f in frame = f } })
    }
}

/// For a Share button without a frame of its own (an icon or a word in a row): a fingertip's size, and it dims when pressed.
struct ShareTargetStyle: ButtonStyle {
    var tinted = true
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(tinted ? AnyShapeStyle(HandyColor.accent) : AnyShapeStyle(.foreground))
            .frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
            .opacity(configuration.isPressed ? 0.45 : 1)
    }
}
extension View { func shareTarget(tinted: Bool = true) -> some View { buttonStyle(ShareTargetStyle(tinted: tinted)) } }

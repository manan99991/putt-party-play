import SwiftUI
import ContactsUI
import PDFKit
import CoreLocation
import AVFoundation
import Photos
import PhotosUI

/// More ways to hand something to a tool besides typing or picking a photo: what you say, a contact, a PDF.

enum InputText {
    /// Adds new words under what is already in the box, without piling up blank lines.
    static func joined(_ existing: String, _ adding: String) -> String {
        let a = existing.trimmingCharacters(in: .whitespacesAndNewlines), b = adding.trimmingCharacters(in: .whitespacesAndNewlines)
        if a.isEmpty { return b }
        if b.isEmpty { return a }
        return a + "\n" + b
    }

    /// A contact as plain lines (name, company, each phone, each email), which is what the text steps read.
    static func contact(name: String, company: String, phones: [String], emails: [String]) -> String {
        ([name, company] + phones + emails).map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }.joined(separator: "\n")
    }
}

enum PDFInput {
    private static func open(_ url: URL) -> PDFDocument? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url) else { return nil }
        return Guarded.pdf(data: data)
    }

    /// The words in a PDF, scanned pages too. nil if it can't be opened.
    static func text(from url: URL) -> String? {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url), Guarded.pdf(data: data) != nil else { return nil }
        return DocEngine.pdfText(data)
    }

    /// Every page as a picture sharp enough to read (long side about 2000 px), each drawn when it's asked for: the first twenty were all there was (24 Dec).
    static func pages(from url: URL) -> Pages? { open(url).flatMap { $0.pageCount > 0 ? Pages(doc: $0) : nil } }
    final class Pages: @unchecked Sendable {
        private let doc: PDFDocument, lock = NSLock()
        init(doc: PDFDocument) { self.doc = doc }
        var count: Int { doc.pageCount }
        func image(_ i: Int) -> UIImage? {
            lock.lock(); defer { lock.unlock() }
            guard let page = doc.page(at: i) else { return nil }
            let b = page.bounds(for: .mediaBox)
            let longSide = max(b.width, b.height, 1)
            let scale = min(3, 2000 / longSide)
            let size = CGSize(width: b.width * scale, height: b.height * scale)
            let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
            return autoreleasepool { UIGraphicsImageRenderer(size: size, format: f).image { c in
                UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: size))
                c.cgContext.translateBy(x: 0, y: size.height)
                c.cgContext.scaleBy(x: scale, y: -scale)
                c.cgContext.translateBy(x: -b.minX, y: -b.minY)
                page.draw(with: .mediaBox, to: c.cgContext)
            } }
        }
    }
}

/// Apple's contact picker. It needs no permission: Tenzy only receives the one contact the person taps.
struct ContactPickerSheet: UIViewControllerRepresentable {
    /// The picked contact as plain lines, or nil if the picker was closed.
    var onDone: (String?) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onDone: onDone) }
    // The picker is shown from a small host screen: placed directly inside a SwiftUI sheet it can come up blank.
    func makeUIViewController(context: Context) -> Host {
        let host = Host()
        host.picker.delegate = context.coordinator
        return host
    }
    func updateUIViewController(_ vc: Host, context: Context) {}

    final class Host: UIViewController {
        let picker = CNContactPickerViewController()
        private var shown = false
        override func viewDidAppear(_ animated: Bool) {
            super.viewDidAppear(animated)
            if !shown { shown = true; present(picker, animated: false) }
        }
    }

    final class Coordinator: NSObject, CNContactPickerDelegate {
        let onDone: (String?) -> Void
        init(onDone: @escaping (String?) -> Void) { self.onDone = onDone }

        func contactPicker(_ picker: CNContactPickerViewController, didSelect contact: CNContact) {
            let name = CNContactFormatter.string(from: contact, style: .fullName) ?? ""
            onDone(InputText.contact(name: name, company: contact.organizationName,
                                     phones: contact.phoneNumbers.map { $0.value.stringValue },
                                     emails: contact.emailAddresses.map { $0.value as String }))
        }
        func contactPickerDidCancel(_ picker: CNContactPickerViewController) { onDone(nil) }
    }
}

/// "Location": where the phone is right now, as an address and a map link, for a tool that sends or saves it.
/// Asked for once, only when the button is tapped. Nothing is sent anywhere unless the person sends the result.
@MainActor final class WhereAmI: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published var looking = false
    private let manager = CLLocationManager()
    private var done: ((String?) -> Void)?
    private var asked = false

    /// Calls back with the text to put in the box, or nil when the phone can't or may not say where it is.
    func find(_ done: @escaping (String?) -> Void) {
        self.done = done
        looking = true; asked = false
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
        switch manager.authorizationStatus {
        case .notDetermined: manager.requestWhenInUseAuthorization()
        case .denied, .restricted: finish(nil)
        default: ask()
        }
        // A phone indoors with no signal must not leave the button spinning.
        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 20_000_000_000)
            self?.finish(nil)
        }
    }

    private func ask() {
        guard !asked, done != nil else { return }
        asked = true
        manager.requestLocation()
    }

    private func finish(_ text: String?) {
        guard let d = done else { return }
        done = nil; looking = false
        d(text)
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let s = manager.authorizationStatus
        Task { @MainActor in
            if s == .authorizedWhenInUse || s == .authorizedAlways { self.ask() } else if s == .denied || s == .restricted { self.finish(nil) }
        }
    }
    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let c = locations.last?.coordinate else { return }
        let lat = c.latitude, lon = c.longitude
        Task { @MainActor in
            guard self.done != nil else { return }
            // The address is a nicety; with no connection the map link alone is still enough.
            let marks = await Deadline.wait(for: .network, 6) { try? await CLGeocoder().reverseGeocodeLocation(CLLocation(latitude: lat, longitude: lon)) } ?? nil
            let p = marks?.first
            let address = [p?.name, p?.locality, p?.administrativeArea].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", ")
            self.finish(ChainText.locationText(latitude: lat, longitude: lon, address: address))
        }
    }
    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor in self.finish(nil) }
    }
}

/// "Record": a quick recording made right on the run screen, for a tool that starts with a recording.
@MainActor final class QuickRecorder: ObservableObject {
    @Published var running = false
    /// When the microphone opened, for the clock on screen.
    @Published private(set) var startedAt: Date?
    /// A call (or another app) took the microphone mid-recording; what was said before it is kept.
    @Published var interrupted = false
    /// Nothing at all is coming in: said on screen while it goes on.
    @Published private(set) var silent = false
    private var hush = MicCheck.Hush(), meter: Timer?
    private var recorder: AVAudioRecorder?
    private var file: URL?
    private var watch: NSObjectProtocol?
    private var closing: NSObjectProtocol?
    /// Every recording is kept in My stuff › Results the moment it stops, however it stops (23 Dec: Back threw it away). The diary keeps
    /// its own, behind its PIN, so it turns this off.
    var keeps = true
    /// Where the safety copy belongs if Tenzy is closed in the middle (RecordingSafety).
    var tag = "sound"
    private var safety: AVAudioRecorder?

    /// Starts recording once the microphone is allowed and free. `failed` says why it couldn't:
    /// not allowed, or a call or another app holding the microphone.
    func start(failed: @escaping (MicCheck.Problem) -> Void) {
        interrupted = false
        if let p = MicCheck.blocked() { failed(p); return }
        Permission.microphone { ok in
            Task { @MainActor in
                guard ok else { failed(.denied); return }
                guard await self.begin() else { failed(MicCheck.diagnose()); return }
                self.watch = MicCheck.watchInterruptions { [weak self] in
                    guard let self, self.running else { return }
                    self.meter?.invalidate(); self.meter = nil; self.silent = false; self.recorder?.stop(); self.keep(); RecordingSafety.end(self.safety); self.safety = nil; self.running = false; self.startedAt = nil; self.interrupted = true
                }
            }
        }
    }

    /// 26 Dec: the audio session and the recorder start off the main thread (they can take seconds while another app lets go).
    private func begin() async -> Bool {
        guard await OffPool.run({ MicCheck.open(options: [.defaultToSpeaker]) }) else { return false }
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("tenzy-recording-\(UUID().uuidString).m4a")
        let settings: [String: Any] = [AVFormatIDKey: Int(kAudioFormatMPEG4AAC), AVSampleRateKey: 44100, AVNumberOfChannelsKey: 1, AVEncoderAudioQualityKey: AVAudioQuality.high.rawValue]
        let made = await OffPool.run { () -> Carried<AVAudioRecorder?> in
            guard let r = try? AVAudioRecorder(url: url, settings: settings), r.record() else { return Carried(v: nil) }
            return Carried(v: r)
        }
        guard let r = made.v else { return false }
        recorder = r; file = url; running = true; startedAt = Date(); kept = false
        safety = RecordingSafety.begin(tag: tag)
        r.isMeteringEnabled = true; hush = MicCheck.Hush(); silent = false
        meter = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in MainActor.assumeIsolated { guard let self, let r = self.recorder, self.running else { return }; r.updateMeters(); self.heard(r.peakPower(forChannel: 0)) } }
        // Tenzy closed while recording: the file is finished and kept first.
        closing = NotificationCenter.default.addObserver(forName: UIApplication.willTerminateNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { guard let self, self.running else { return }; self.recorder?.stop(); self.keep(); if self.keeps { RecordingSafety.end(self.safety) } }      // the diary's is picked up when Tenzy opens again
        }
        return true
    }

    /// The level just now: never records nothing without saying so.
    func heard(_ dB: Float, at now: Date = Date()) {
        if hush.hears(dB, at: now) { silent = true } else if silent, dB > MicCheck.Hush.floor { silent = false }
    }

    private var kept = false
    private func keep() {
        guard keeps, !kept, let file, let from = startedAt, Date().timeIntervalSince(from) > 1 else { return }
        kept = true
        RunHistory.add(Outbox(files: [file]), tool: L("Recording"))
    }

    /// Stops and hands back the recording.
    func stop() -> URL? {
        if let watch { NotificationCenter.default.removeObserver(watch) }; watch = nil
        if let closing { NotificationCenter.default.removeObserver(closing) }; closing = nil
        meter?.invalidate(); meter = nil; silent = false
        recorder?.stop(); recorder = nil; keep(); RecordingSafety.end(safety); safety = nil; running = false; startedAt = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        return file
    }
}

/// A Live Photo is a still plus a short video. Video tools can start from that video.
enum LivePhotoVideo {
    /// The short video inside a picked Live Photo, copied to a temporary file. nil when the pick isn't a Live Photo.
    static func movie(from item: PhotosPickerItem) async -> URL? {
        guard let live = await Deadline.wait(for: .icloud, 60, { try? await item.loadTransferable(type: PHLivePhoto.self) }) ?? nil,
              let film = PHAssetResource.assetResources(for: live).first(where: { $0.type == .pairedVideo }) else { return nil }
        let url = VideoEngine.tempURL("mov")
        let done = Once<Bool>()
        PHAssetResourceManager.default().writeData(for: film, toFile: url, options: nil) { error in done.finish(error == nil) }
        return await Deadline.wait(for: .icloud, 60, { await done.value(ifStopped: false) }) == true ? url : nil
    }
}

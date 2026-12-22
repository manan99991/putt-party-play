import SwiftUI
import AVFoundation

/// Home's camera (Manan, 28 Nov): one button for a picture OR a video, opening straight into the Pro camera — it sets
/// itself up for the scene, photos at full quality, video in HD with sound. Whatever was taken is handed back, and Home
/// shows what Tenzy can do with a photo, or with a video.
struct HomeCameraView: View {
    let done: (CameraTake?) -> Void
    @StateObject private var cam = ProCameraController()
    @State private var holder = MetalViewHolder()
    @State private var busy = false
    @State private var zoom: CGFloat = 1
    @State private var flash = false

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VStack(spacing: 0) {
                topBar
                ZStack {
                    ProcessedFrameView(image: cam.latest, holder: holder, fit: false)
                        // No camera on the simulator: the sample receipt stands in as what the lens sees. An overlay, so
                        // the picture's own size never pushes the top bar off the screen (28 Nov test: Close at y -103).
                        .overlay {
                            if Self.fake {
                                Image(uiImage: SampleAssets.receipt()).resizable().scaledToFill()
                                    .frame(maxWidth: .infinity, maxHeight: .infinity).clipped().contentShape(Rectangle()).allowsHitTesting(false)
                            }
                        }
                        .clipped()
                    thirds
                    if !cam.authorized && !Self.fake {
                        PermissionOffCard(icon: "camera.fill", line: L("Camera access is off"),
                                          sub: L("Tenzy needs the camera for this. Turn it on in Settings, then come back."))
                            .padding(HandySpacing.s16)
                    }
                    if flash { Color.white.opacity(0.7).allowsHitTesting(false) }
                    VStack {
                        Spacer()
                        if recordingNow {
                            Label(VideoFacts.clock(cam.recordSeconds), systemImage: "record.circle")
                                .font(.nunito(size: 15, weight: .bold).monospacedDigit()).foregroundStyle(.white)
                                .padding(.horizontal, 12).padding(.vertical, 6)
                                .background(Color.red.opacity(0.85), in: Capsule())
                                .accessibilityIdentifier("homecam-recording")
                        }
                        zoomRow.padding(.bottom, 10)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                modeRow.padding(.vertical, 10)
                shutterRow.padding(.bottom, 14)
                Text(L(videoMode ? "Tap to start, tap again to stop" : "Tap for a photo · swipe to Video to film"))
                    .font(.nunito(size: 12, weight: .medium)).foregroundStyle(.white.opacity(0.75)).padding(.bottom, 8)
            }
        }
        .statusBarHidden()
        .onAppear { if Launch.startHardware { cam.start() } }
        .onDisappear {
            if cam.recording { Task { _ = await cam.stopRecording() } }
            cam.stop()
        }
        .accessibilityElement(children: .contain).accessibilityIdentifier("homecam")   // contain: an id on the stack alone renamed every button in it
    }

    private var topBar: some View {
        HStack {
            Button { close() } label: {
                Image(systemName: "xmark").font(.nunito(size: 17, weight: .bold)).foregroundStyle(.white)
                    .frame(width: 44, height: 44).background(.white.opacity(0.15), in: Circle())
            }
            .accessibilityLabel(L("Close")).accessibilityIdentifier("homecam-close")
            Spacer()
            Text("PRO").font(.nunito(size: 12, weight: .heavy)).foregroundStyle(.black)
                .padding(.horizontal, 10).padding(.vertical, 5).background(Color.yellow, in: Capsule())
                .accessibilityLabel(L("Pro camera"))
            Spacer()
            Text(videoMode ? "HD · \(cam.videoScene.fps)" : "HEIF").font(.nunito(size: 12, weight: .bold)).foregroundStyle(.white)
                .frame(width: 64, height: 30).background(.white.opacity(0.15), in: Capsule())
        }
        .padding(.horizontal, HandySpacing.s16).padding(.vertical, 6)
    }

    private var thirds: some View {
        GeometryReader { g in
            Path { p in
                for i in 1...2 {
                    p.move(to: CGPoint(x: g.size.width * CGFloat(i) / 3, y: 0)); p.addLine(to: CGPoint(x: g.size.width * CGFloat(i) / 3, y: g.size.height))
                    p.move(to: CGPoint(x: 0, y: g.size.height * CGFloat(i) / 3)); p.addLine(to: CGPoint(x: g.size.width, y: g.size.height * CGFloat(i) / 3))
                }
            }.stroke(.white.opacity(0.25), lineWidth: 0.5)
        }
        .allowsHitTesting(false)
    }

    private var zoomRow: some View {
        HStack(spacing: 10) {
            ForEach([1.0, 2.0], id: \.self) { (z: CGFloat) in
                Button { zoom = z; cam.zoom(z) } label: {
                    Text(z == 1 ? "1×" : "2×").font(.nunito(size: 13, weight: .bold))
                        .foregroundStyle(zoom == z ? Color.yellow : .white)
                        .frame(width: 40, height: 40).background(.black.opacity(0.45), in: Circle())
                }
                .accessibilityLabel(z == 1 ? L("Normal zoom") : L("Zoom in two times"))
            }
        }
    }

    private var modeRow: some View {
        HStack(spacing: 28) {
            ForEach([false, true], id: \.self) { video in
                Button { if !recordingNow { setMode(video) } } label: {
                    Text(L(video ? "VIDEO" : "PHOTO")).font(.nunito(size: 14, weight: .bold)).tracking(1)
                        .foregroundStyle(videoMode == video ? Color.yellow : .white.opacity(0.75))
                        .frame(minWidth: 70, minHeight: 36)
                }
                .disabled(recordingNow || busy)
                .accessibilityIdentifier(video ? "homecam-video" : "homecam-photo")
                .accessibilityAddTraits(videoMode == video ? .isSelected : [])
            }
        }
        .gesture(DragGesture(minimumDistance: 30).onEnded { v in
            guard !recordingNow, !busy else { return }
            if v.translation.width < -30 { setMode(true) } else if v.translation.width > 30 { setMode(false) }
        })
    }

    private var shutterRow: some View {
        Button { shutter() } label: {
            ZStack {
                Circle().stroke(.white, lineWidth: 4).frame(width: 78, height: 78)
                if videoMode {
                    RoundedRectangle(cornerRadius: recordingNow ? 6 : 31, style: .continuous).fill(Color.red)
                        .frame(width: recordingNow ? 30 : 62, height: recordingNow ? 30 : 62)
                } else {
                    Circle().fill(.white).frame(width: 64, height: 64)
                }
                if busy { ProgressView().tint(.black) }
            }
            .animation(.easeOut(duration: HandyMotion.fast), value: recordingNow)
        }
        .disabled(busy || (!cam.authorized && !Self.fake))
        .accessibilityLabel(L(videoMode ? (recordingNow ? "Stop recording" : "Start recording") : "Take a photo"))
        .accessibilityIdentifier("homecam-shutter")
    }

    /// UI tests (-homecam): the simulator has no camera, so the shutter hands back a sample photo or a sample clip —
    /// the screen, the photo/video switch and what Home does next are what's checked.
    private static var fake: Bool { Launch.uitest && Launch.args.contains("-homecam") }
    @State private var fakeRecording = false
    @State private var fakeVideo = false
    /// Photo or video. In UI tests the switch is kept here: the real one asks for the microphone, and that question
    /// sat over the shutter on the simulator (28 Nov: "no video options after filming").
    private var videoMode: Bool { Self.fake ? fakeVideo : cam.videoMode }
    private var recordingNow: Bool { Self.fake ? fakeRecording : cam.recording }
    private func setMode(_ video: Bool) { if Self.fake { if !fakeRecording { fakeVideo = video } } else { cam.setVideoMode(video) } }

    private func shutter() {
        if Self.fake {
            if fakeVideo {
                if fakeRecording { Task { if let u = await SampleAssets.movie(withSound: true) { finish(.video(u)) } } }
                fakeRecording.toggle()
            } else { finish(.photo(SampleAssets.receipt())) }
            return
        }
        if cam.videoMode {
            if cam.recording {
                busy = true
                Task {
                    let u = await cam.stopRecording()
                    busy = false
                    if let u { finish(.video(u)) } else { CopyToast.shared.flash(L("Nothing was filmed. Try again.")) }
                }
            } else {
                cam.startRecording()
            }
            return
        }
        busy = true
        withAnimation(.easeOut(duration: 0.08)) { flash = true }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { withAnimation { flash = false } }
        Task {
            let (data, _) = await cam.capture(raw: false)
            busy = false
            if let d = data, let img = UIImage(data: d) { finish(.photo(img.normalizedUp())) } else { CopyToast.shared.flash(L("The photo didn't work. Tap again.")) }
        }
    }

    private func finish(_ t: CameraTake) { cam.stop(); done(t) }

    private func close() {
        if cam.recording {
            Task { if let u = await cam.stopRecording() { finish(.video(u)) } else { cam.stop(); done(nil) } }
        } else { cam.stop(); done(nil) }
    }

    /// No camera here (the simulator): the old picker, which opens the photo library instead.
    static var available: Bool { fake || AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back) != nil }
}

import AVFoundation
import CoreImage
import Photos
import UIKit

/// Post it — a video made right for where it's going (TikTok, Instagram Reels, Stories and posts, YouTube Shorts and
/// YouTube, Facebook Reels and posts, Snapchat, WhatsApp Status, X, Threads, LinkedIn, Pinterest): the right shape (tall with soft blurred sides, nothing cut
/// off), the best part when it's longer than the platform takes, small enough when there's a size limit. Then it's
/// saved to Photos, the caption (with that platform's tags) is copied, and the app opens on it — Instagram straight
/// to the new post with the video picked. The apps don't let anyone publish for you without signing in to them, so
/// the last tap — Post — is theirs. Deciding what to do is pure, so it's unit-tested.
enum SocialPost {
    enum Shape: Equatable { case tall, wide, any }

    struct Platform: Identifiable, Equatable {
        let id: String
        let name: String
        let icon: String
        let tint: UInt32
        let shape: Shape
        /// Longest it takes, in seconds (nil = no practical limit). Kept a little under the platform's own, so it never refuses.
        let maxSeconds: Double?
        let maxBytes: Int?
        let tags: [String]
        /// The app's own link, and where to get it if it isn't installed.
        let app: String
        let store: String
        /// A longer clip becomes several pieces in order (Stories, Status), instead of keeping one part.
        var splits = false
        /// The canvas a video made for it uses, when it isn't simply tall (9:16) or wide (16:9) — feed posts are 4:5.
        var canvas: CGSize? = nil

        /// The exact size a video made for this platform is drawn at.
        var canvasSize: CGSize { canvas ?? (shape == .wide ? CGSize(width: 1920, height: 1080) : CGSize(width: 1080, height: 1920)) }
        /// "9:16", "4:5", "16:9" or "1:1".
        var ratio: String {
            let s = canvasSize
            if abs(s.width - s.height) < 1 { return "1:1" }
            if s.width > s.height { return "16:9" }
            return s.height / s.width > 1.5 ? "9:16" : "4:5"
        }
    }

    static let platforms: [Platform] = [
        Platform(id: "tiktok", name: "TikTok", icon: "music.note", tint: 0x111111, shape: .tall, maxSeconds: 595, maxBytes: 270_000_000,
                 tags: ["#fyp", "#foryou"], app: "tiktok://", store: "https://apps.apple.com/app/id835599320"),
        Platform(id: "reels", name: "Instagram Reels", icon: "play.rectangle.on.rectangle", tint: 0xE1306C, shape: .tall, maxSeconds: 178, maxBytes: nil,
                 tags: ["#reels"], app: "instagram://", store: "https://apps.apple.com/app/id389801252"),
        Platform(id: "stories", name: "Instagram Stories", icon: "circle.dashed", tint: 0xF77737, shape: .tall, maxSeconds: 59, maxBytes: nil,
                 tags: [], app: "instagram://story-camera", store: "https://apps.apple.com/app/id389801252", splits: true),
        Platform(id: "igpost", name: "Instagram post", icon: "square.grid.3x3.fill", tint: 0xC13584, shape: .any, maxSeconds: 895, maxBytes: nil,
                 tags: [], app: "instagram://", store: "https://apps.apple.com/app/id389801252", canvas: CGSize(width: 1080, height: 1350)),
        Platform(id: "shorts", name: "YouTube Shorts", icon: "bolt.fill", tint: 0xFF0000, shape: .tall, maxSeconds: 178, maxBytes: nil,
                 tags: ["#shorts"], app: "youtube://", store: "https://apps.apple.com/app/id544007664"),
        Platform(id: "youtube", name: "YouTube", icon: "play.rectangle.fill", tint: 0xCC0000, shape: .wide, maxSeconds: nil, maxBytes: nil,
                 tags: [], app: "youtube://", store: "https://apps.apple.com/app/id544007664"),
        Platform(id: "facebook", name: "Facebook Reels", icon: "f.square.fill", tint: 0x1877F2, shape: .tall, maxSeconds: 88, maxBytes: nil,
                 tags: ["#reels"], app: "fb://", store: "https://apps.apple.com/app/id284882215"),
        Platform(id: "fbpost", name: "Facebook post", icon: "f.square", tint: 0x1877F2, shape: .any, maxSeconds: nil, maxBytes: nil,
                 tags: [], app: "fb://", store: "https://apps.apple.com/app/id284882215", canvas: CGSize(width: 1080, height: 1350)),
        Platform(id: "snapchat", name: "Snapchat", icon: "camera.fill", tint: 0xFFC800, shape: .tall, maxSeconds: 59, maxBytes: nil,
                 tags: [], app: "snapchat://", store: "https://apps.apple.com/app/id447188370", splits: true),
        Platform(id: "x", name: "X", icon: "xmark", tint: 0x000000, shape: .any, maxSeconds: 138, maxBytes: 500_000_000,
                 tags: [], app: "twitter://", store: "https://apps.apple.com/app/id333903271", canvas: CGSize(width: 1080, height: 1350)),
        Platform(id: "whatsapp", name: "WhatsApp Status", icon: "circle.circle.fill", tint: 0x25D366, shape: .tall, maxSeconds: 59, maxBytes: 16_000_000,
                 tags: [], app: "whatsapp://", store: "https://apps.apple.com/app/id310633997", splits: true),
        Platform(id: "threads", name: "Threads", icon: "at", tint: 0x101010, shape: .any, maxSeconds: 295, maxBytes: nil,
                 tags: [], app: "barcelona://", store: "https://apps.apple.com/app/id6446901002", canvas: CGSize(width: 1080, height: 1350)),
        Platform(id: "linkedin", name: "LinkedIn", icon: "briefcase.fill", tint: 0x0A66C2, shape: .any, maxSeconds: 595, maxBytes: nil,
                 tags: [], app: "linkedin://", store: "https://apps.apple.com/app/id288429040", canvas: CGSize(width: 1080, height: 1350)),
        Platform(id: "pinterest", name: "Pinterest", icon: "pin.fill", tint: 0xE60023, shape: .tall, maxSeconds: 895, maxBytes: nil,
                 tags: [], app: "pinterest://", store: "https://apps.apple.com/app/id429047995"),
    ]
    static func platform(_ id: String) -> Platform? { platforms.first { $0.id == id } }

    /// What getting a video ready for a platform involves.
    struct Plan: Equatable {
        var makeTall = false
        /// Keep this many seconds (the liveliest part) when it's longer than the platform takes.
        var keepSeconds: Double?
        /// Or: the whole clip in pieces, in order.
        var parts: [ClosedRange<Double>]?
        var underBytes: Int?
        /// Each step, in plain words, for the checklist.
        var steps: [String] = []
        var nothingToChange: Bool { !makeTall && keepSeconds == nil && parts == nil && underBytes == nil }
    }

    static func plan(_ p: Platform, seconds: Double, bytes: Int, size: CGSize) -> Plan {
        var plan = Plan()
        let tall = size.height > size.width * 1.5
        if p.shape == .tall, !tall, size != .zero {
            plan.makeTall = true
            plan.steps.append(L("Made tall (9:16) — soft blurred sides, nothing cut off"))
        }
        if let m = p.maxSeconds, seconds > m + 0.5 {
            if p.splits {
                let n = Int((seconds / m).rounded(.up)), each = seconds / Double(n)
                plan.parts = (0..<n).map { Double($0) * each...min(seconds, Double($0 + 1) * each) }
                plan.steps.append("\(L("Split into")) \(n) \(L("parts of")) \(clock(each)), \(L("in order — post them one after another")) (\(L(p.name)) \(L("takes up to")) \(clock(m)))")
            } else {
                plan.keepSeconds = m
                plan.steps.append("\(L("Keeps the liveliest")) \(clock(m)) · \(L("it's")) \(clock(seconds)), \(L(p.name)) \(L("takes up to")) \(clock(m))")
            }
        }
        if let b = p.maxBytes {
            // Shortening shrinks it about in proportion; only shrink when a piece would still be over.
            let longest = plan.parts.map { $0.map { $0.upperBound - $0.lowerBound }.max() ?? seconds } ?? plan.keepSeconds ?? seconds
            let after = Double(bytes) * longest / max(1, seconds)
            if after > Double(b) * 0.97 {
                plan.underBytes = Int(Double(b) * 0.95)
                plan.steps.append("\(L("Made small enough for")) \(L(p.name))")
            }
        }
        if plan.nothingToChange { plan.steps.append("\(L("Already the right shape, length and size for")) \(L(p.name))") }
        return plan
    }

    static func clock(_ s: Double) -> String { let t = Int(s.rounded()); return t < 60 ? "\(t) s" : String(format: "%d:%02d", t / 60, t % 60) }

    /// The words to paste: the person's caption, then the platform's tags that aren't already in it.
    static func caption(_ text: String, for p: Platform) -> String {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        let have = Set(t.lowercased().split(whereSeparator: { $0 == " " || $0 == "\n" }).map(String.init))
        let tags = p.tags.filter { !have.contains($0.lowercased()) }
        return ([t] + (tags.isEmpty ? [] : [tags.joined(separator: " ")])).filter { !$0.isEmpty }.joined(separator: "\n\n")
    }

    /// 1 Dec (Manan: "TikTok only opens the platform — the video is not displayed"): Instagram has a link that lands on its
    /// new-post screen with the video picked. The other apps have no such link — their own links open the home feed — so
    /// they take the video the way the phone intends: through the Share sheet, straight into the app's upload screen.
    static func landsOnComposer(_ p: Platform) -> Bool { p.id == "reels" || p.id == "igpost" }

    /// Is the platform's app on this phone? (Only answerable for the schemes listed in Info.plist.) TikTok answers to
    /// either of its two schemes depending on the version.
    @MainActor static func installed(_ p: Platform) -> Bool {
        let schemes = p.id == "tiktok" ? ["tiktok://", "snssdk1233://"] : [p.app]
        return schemes.contains { URL(string: $0).map { UIApplication.shared.canOpenURL($0) } ?? false }
    }

    /// Where to send the person: Instagram opens on the saved video, ready to post; the rest open the app.
    static func openURL(_ p: Platform, assetID: String?) -> URL? {
        if p.id == "reels" || p.id == "igpost", let id = assetID?.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            return URL(string: "instagram://library?LocalIdentifier=\(id)")
        }
        return URL(string: p.app)
    }

    // MARK: - Making it

    /// The video ready for `p` — one file, or the pieces in order for Stories and Status. Empty if it couldn't be made.
    /// The person's own wishes for the shape: fill the tall frame instead of soft sides, and "2/3" written on each part.
    struct Wishes: Equatable { var fill = false, numbers = false }
    static func prepare(_ url: URL, for p: Platform, wishes: Wishes = Wishes(), progress: ((String) -> Void)? = nil) async -> [URL] {
        guard let f = await VideoFacts.read(url) else { return [] }
        let plan = plan(p, seconds: f.seconds, bytes: f.bytes, size: f.size)
        var pieces: [URL] = []
        if let parts = plan.parts {
            for (i, r) in parts.enumerated() {
                progress?("\(L("Making part")) \(i + 1) / \(parts.count)…")
                guard let t = await VideoEngine.trim(url, start: r.lowerBound, end: r.upperBound, strict: true) else { return [] }
                pieces.append(t)
            }
        } else if let keep = plan.keepSeconds {
            progress?(L("Finding the liveliest part…"))
            let start = await VideoJoin.busiestMoment(url, length: keep)?.lowerBound ?? 0
            guard let t = await VideoEngine.trim(url, start: start, end: min(f.seconds, start + keep), strict: true) else { return [] }
            pieces = [t]
        } else {
            pieces = [url]
        }
        var out: [URL] = []
        for (i, cur0) in pieces.enumerated() {
            if Task.isCancelled { return [] }
            var cur = cur0
            if plan.makeTall {
                progress?(L("Making it tall…"))
                guard let t = wishes.fill ? await Reframe.tall(cur) : await tall(cur) else { return [] }
                cur = t
            }
            if wishes.numbers, pieces.count > 1, let n = await Reframe.number(cur, i + 1, of: pieces.count) { cur = n }
            if let b = plan.underBytes, (SizeTarget.fileSize(cur) ?? 0) > b {
                progress?(L("Making it small enough…"))
                guard let s = await SizeTarget.video(url: cur, targetBytes: b) else { return [] }
                cur = s
            }
            out.append(cur)
        }
        return out
    }

    /// Where the picture sits in a tall frame: as wide as the frame, in the middle; behind it, the same picture
    /// filling the frame, blurred and a little darker. Pure.
    static func tallLayout(_ src: CGSize) -> (out: CGSize, fit: CGRect, fill: CGRect) {
        func even(_ v: CGFloat) -> CGFloat { max(2, (v / 2).rounded() * 2) }
        let w = even(min(1080, src.width))
        let h = even(w * 16 / 9)
        let k = w / max(1, src.width)
        let fit = CGRect(x: 0, y: (h - src.height * k) / 2, width: w, height: src.height * k)
        let c = max(w / max(1, src.width), h / max(1, src.height))
        let fill = CGRect(x: (w - src.width * c) / 2, y: (h - src.height * c) / 2, width: src.width * c, height: src.height * c)
        return (CGSize(width: w, height: h), fit, fill)
    }

    /// A sideways or square video made tall, nothing cut off: the soft blurred fill behind, the whole picture in front.
    static func tall(_ url: URL) async -> URL? {
        let asset = AVURLAsset(url: url)
        guard let f = await VideoFacts.read(url), f.size.width > 0 else { return nil }
        let lay = tallLayout(f.size)
        let tr = (try? await asset.loadTracks(withMediaType: .video).first?.load(.preferredTransform)) ?? .identity
        let orient: CGImagePropertyOrientation = {
            switch (tr.a, tr.b, tr.c, tr.d) {
            case (0, 1, -1, 0): return .right
            case (0, -1, 1, 0): return .left
            case (-1, 0, 0, -1): return .down
            default: return .up
            }
        }()
        guard let comp = try? await AVMutableVideoComposition.videoComposition(with: asset, applyingCIFiltersWithHandler: { request in
            var src = request.sourceImage
            if abs(src.extent.width - f.size.width) > 2 || abs(src.extent.height - f.size.height) > 2, orient != .up { src = src.oriented(orient) }
            src = src.transformed(by: CGAffineTransform(translationX: -src.extent.minX, y: -src.extent.minY))
            let s = src.extent.size
            func place(_ r: CGRect) -> CGAffineTransform {
                CGAffineTransform(scaleX: r.width / s.width, y: r.height / s.height).concatenating(CGAffineTransform(translationX: r.minX, y: r.minY))
            }
            let out = CGRect(origin: .zero, size: lay.out)
            // 7 Dec: a ~50 px blur over a full 1080×1920 frame, every frame, starved the phone (and failed the test run).
            // The background is a soft blur anyway, so it's blurred at a quarter size and scaled back up: same look,
            // about a sixteenth of the work.
            let q: CGFloat = 0.25
            let back = src.clampedToExtent().transformed(by: place(lay.fill).concatenating(CGAffineTransform(scaleX: q, y: q)))
                .applyingGaussianBlur(sigma: Double(lay.out.width * q) * 0.045)
                .transformed(by: CGAffineTransform(scaleX: 1 / q, y: 1 / q))
                .applyingFilter("CIColorControls", parameters: [kCIInputBrightnessKey: -0.12, kCIInputSaturationKey: 1.1])
                .cropped(to: out)
            let front = src.transformed(by: place(lay.fit))
            request.finish(with: front.composited(over: back).cropped(to: out), context: nil)
        }) else { return nil }
        comp.renderSize = lay.out; comp.inStandardColor()
        guard let s = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality) else { return nil }
        let out = VideoEngine.tempURL("mp4")
        s.outputURL = out; s.outputFileType = .mp4; s.videoComposition = comp; s.metadata = []
        return await VideoEngine.run(s, seconds: f.seconds) ? out : nil
    }

    // MARK: - Several apps at once (6 Dec: Post a Video and Make a social video became one tool)

    /// What actually gets done to the video for an app — two apps with the same work share one file.
    struct Work: Hashable {
        let makeTall: Bool, keepSeconds: Double?, parts: [Double]?, underBytes: Int?
        init(_ p: Plan) { makeTall = p.makeTall; keepSeconds = p.keepSeconds; parts = p.parts?.flatMap { [$0.lowerBound, $0.upperBound] }; underBytes = p.underBytes }
    }

    /// The chosen apps grouped by the work their version needs, in the order they were chosen. A short tall clip for
    /// TikTok, Reels and Shorts is made once, not three times. Pure.
    static func groups(_ ps: [Platform], seconds: Double, bytes: Int, size: CGSize) -> [[Platform]] {
        var order: [Work] = [], by: [Work: [Platform]] = [:]
        for p in ps {
            let w = Work(plan(p, seconds: seconds, bytes: bytes, size: size))
            if by[w] == nil { order.append(w) }
            by[w, default: []].append(p)
        }
        return order.map { by[$0]! }
    }

    /// The order the chosen app ids are kept in ("tiktok,reels"): known ids only, no repeats, never empty. Pure.
    static func chosen(_ stored: String) -> [Platform] {
        var seen = Set<String>()
        let ps = stored.split(separator: ",").map(String.init).filter { seen.insert($0).inserted }.compactMap(platform)
        return ps.isEmpty ? [platforms[0]] : ps
    }

    /// The video with a still cover shown first for half a second (most apps use the opening frame as the cover).
    /// The picture fills the frame, centred. nil when this phone's encoder can't make it.
    static func withCover(_ url: URL, cover: UIImage) async -> URL? {
        guard let f = await VideoFacts.read(url), f.size.width > 0, let cg = cover.cgImage else { return nil }
        let size = Animate.evenSize(f.size)
        let fill = max(size.width / CGFloat(cg.width), size.height / CGFloat(cg.height))
        let w = CGFloat(cg.width) * fill, h = CGFloat(cg.height) * fill
        let rect = CGRect(x: (size.width - w) / 2, y: (size.height - h) / 2, width: w, height: h)
        guard let still = await Animate.encode(size: size, fps: 30, frameCount: 15, bitRate: 8_000_000, progress: nil, draw: { _, ctx in
            ctx.setFillColor(UIColor.black.cgColor); ctx.fill(CGRect(origin: .zero, size: size))
            ctx.draw(cg, in: rect)
        }) else { return nil }
        defer { try? FileManager.default.removeItem(at: still) }
        return await VideoJoin.join([still, url])
    }

    /// Into Photos (the apps pick from there); returns the new item's id, for Instagram.
    static func saveToPhotos(_ url: URL) async -> (ok: Bool, id: String?) {
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else { return (false, nil) }
        var id: String?
        do {
            try await PHPhotoLibrary.shared().performChanges {
                let r = PHAssetCreationRequest.forAsset()
                r.addResource(with: .video, fileURL: url, options: nil)
                id = r.placeholderForCreatedAsset?.localIdentifier
            }
            return (true, id)
        } catch { return (false, nil) }
    }
}

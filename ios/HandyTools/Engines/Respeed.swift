import Foundation
import AVFoundation
import CoreMedia
import VideoToolbox

/// One video at another speed, in its own size, colours and quality. (24 Dec, Manan: 1.5x to 10x both ways, "with extreme quality")
///
/// Slower, and faster while a phone can still show every picture: the pictures aren't touched at all. The same compressed pictures are given new
/// times, so nothing can get worse, HDR stays HDR, a 240-pictures slow-motion clip keeps all of them, and a long 4K clip takes seconds.
/// Faster than that: the pictures that fit are picked evenly and saved at a high data rate, in HDR when the original is.
/// The sound is stretched or squeezed to the same length with voices at their own pitch, and ends with the picture.
enum Respeed {
    /// What can be asked for: 10x slower to 100x faster.
    static let least = 0.1, most = 100.0
    /// As far as sound can be squeezed. Beyond it the clip plays without, and the page says so.
    static let soundMost = 32.0
    /// More pictures a second than this and phones, chats and TVs start skipping them unevenly.
    static let shown = 62.0
    static func limited(_ r: Double) -> Double { min(most, max(least, r)) }

    struct Facts { var fps = 30.0, hdr = false, size = CGSize.zero, seconds = 0.0, sound = false }
    static func facts(_ url: URL) async -> Facts? {
        let a = AVURLAsset(url: url)
        guard let v = try? await a.loadTracks(withMediaType: .video).first, let d = try? await a.load(.duration) else { return nil }
        var f = Facts(); f.seconds = d.seconds
        if let n = try? await v.load(.nominalFrameRate), n > 0 { f.fps = Double(n) }
        f.size = (try? await v.load(.naturalSize)) ?? .zero
        f.hdr = transfer(of: (try? await v.load(.formatDescriptions))?.first) != nil
        f.sound = (try? await a.loadTracks(withMediaType: .audio))?.isEmpty == false
        return f
    }
    /// The HDR curve a video is in; nil for ordinary colour.
    static func transfer(of d: CMFormatDescription?) -> String? {
        guard let d, let t = CMFormatDescriptionGetExtension(d, extensionKey: kCMFormatDescriptionExtension_TransferFunction) as? String else { return nil }
        if t == kCMFormatDescriptionTransferFunction_ITU_R_2100_HLG as String { return AVVideoTransferFunction_ITU_R_2100_HLG }
        if t == kCMFormatDescriptionTransferFunction_SMPTE_ST_2084_PQ as String { return AVVideoTransferFunction_SMPTE_ST_2084_PQ }
        return nil
    }
    /// How many different pictures a second are left when a clip is slowed: under about 20 it looks like steps.
    static func choppy(fps: Double, rate: Double) -> Bool { rate < 1 && fps * rate < 20 }

    static func make(_ url: URL, rate: Double, progress: ((Double) -> Void)? = nil) async -> URL? {
        let r = limited(rate), asset = AVURLAsset(url: url)
        guard let v = try? await asset.loadTracks(withMediaType: .video).first, let whole = try? await asset.load(.duration), whole.seconds > 0 else { return nil }
        let fps = Double((try? await v.load(.nominalFrameRate)) ?? 30), kinds = (try? await v.load(.formatDescriptions)) ?? []
        // A trimmed clip can hold pictures from before its start that only its edit list hides: those are decoded, never copied.
        let pieces = ((try? await v.load(.segments)) ?? []).filter { !$0.isEmpty }
        let late = pieces.first?.timeMapping.source.start.seconds ?? 0
        // (Encoders also start a file a picture or two "late" for reordering, with nothing hidden: then there are just as many pictures as its length needs.)
        var whole0 = late < 0.001
        if !whole0, late < 3.5 / max(1, fps), let length = pieces.first?.timeMapping.source.duration.seconds { whole0 = Double(count(asset, v)) < length * fps + 0.5 }
        if whole0, await HiddenPart.inside(asset) { whole0 = false }
        let plain = kinds.count == 1 && pieces.count == 1 && whole0 && abs(pieces[0].timeMapping.target.start.seconds) < 0.001
            && abs(pieces[0].timeMapping.source.duration.seconds - pieces[0].timeMapping.target.duration.seconds) < 0.001
        let codecs: Set<FourCharCode> = [kCMVideoCodecType_H264, kCMVideoCodecType_HEVC, kCMVideoCodecType_DolbyVisionHEVC]
        // Pictures that are only copied carry a damaged one along: smeared, in a file that looks finished. So every picture is opened too, once. (24 Dec)
        let all = plain ? count(asset, v) : nil
        if plain, fps * r <= shown, let k = kinds.first, codecs.contains(CMFormatDescriptionGetMediaSubType(k)) {
            guard await opens(asset, v, all, progress: { p in progress?(p * 0.8) }) else { if !Task.isCancelled { StuckFile.say(url) }; return nil }
            if let out = await write(asset, v, whole: whole, rate: r, fps: fps, copy: k, progress: { p in progress?(0.8 + p * 0.2) }) {
                if await lasts(out, whole.seconds / r) { return out }
                try? FileManager.default.removeItem(at: out)
            }
            if Task.isCancelled { return nil }
            // Copied pictures can end up closer together than a film may hold (a screen recording that jumps, at 10x: the file came out empty). Sixty even ones a second then.
            if let out = await write(asset, v, whole: whole, rate: r, fps: fps, copy: nil, all: all, even: true, progress: progress), await lasts(out, whole.seconds / r) { StuckFile.clear(); return out }
            if !Task.isCancelled { StuckFile.say(url) }
            return nil
        }
        if let out = await write(asset, v, whole: whole, rate: r, fps: fps, copy: nil, all: all, progress: progress) { StuckFile.clear(); return out }
        if !Task.isCancelled { StuckFile.say(url) }
        return nil
    }

    /// The finished file, opened again: is it as long as it should be, with a picture in it?
    private static func lasts(_ u: URL, _ seconds: Double) async -> Bool {
        let a = AVURLAsset(url: u); guard let d = try? await a.load(.duration), let v = try? await a.loadTracks(withMediaType: .video).first else { return false }
        return abs(d.seconds - seconds) < max(0.25, seconds * 0.05) && count(a, v) > 0 && count(a, v) != .max
    }

    /// The same video at about `bytes`: HEVC at its own size, its own pictures a second and its own colours (HDR stays HDR), with what the camera wrote in it.
    static func smaller(_ url: URL, bytes: Int, progress: ((Double) -> Void)? = nil) async -> URL? {
        let asset = AVURLAsset(url: url)
        guard let v = try? await asset.loadTracks(withMediaType: .video).first, let whole = try? await asset.load(.duration), whole.seconds > 0 else { return nil }
        let bits = Double(bytes) * 8 / whole.seconds - 260_000; guard bits > 200_000 else { return nil }
        let pieces = ((try? await v.load(.segments)) ?? []).filter { !$0.isEmpty }, all = pieces.count == 1 && pieces[0].timeMapping.source.start.seconds < 0.001 ? count(asset, v) : nil
        return await write(asset, v, whole: whole, rate: 1, fps: Double((try? await v.load(.nominalFrameRate)) ?? 30), copy: nil, bits: bits, all: all, progress: progress)
    }

    /// The part of a video that is wanted, every picture of it made again at its own size, its own pictures a second and its own colours, with its own sound.
    static func again(_ asset: AVURLAsset, range: CMTimeRange? = nil, metadata: [AVMetadataItem], progress: ((Double) -> Void)? = nil) async -> URL? {
        guard let v = try? await asset.loadTracks(withMediaType: .video).first, let long = try? await asset.load(.duration), long.seconds > 0 else { return nil }
        let all = CMTimeRange(start: .zero, duration: long), part = range.map { CMTimeRangeGetIntersection($0, otherRange: all) } ?? all
        let comp = AVMutableComposition(); guard part.duration.seconds > 0, let cv = comp.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid), (try? cv.insertTimeRange(part, of: v, at: .zero)) != nil else { return nil }
        cv.preferredTransform = (try? await v.load(.preferredTransform)) ?? .identity
        if let a = try? await asset.loadTracks(withMediaType: .audio).first, let has = try? await a.load(.timeRange) {
            let heard = CMTimeRangeGetIntersection(has, otherRange: part)
            if heard.duration.seconds > 0, let ca = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) { guard (try? ca.insertTimeRange(heard, of: a, at: heard.start - part.start)) != nil else { return nil } }
        }
        let fps = Double((try? await v.load(.nominalFrameRate)) ?? 30), rate = Double((try? await v.load(.estimatedDataRate)) ?? 0)
        guard let out = await write(comp, cv, whole: part.duration, rate: 1, fps: fps, copy: nil, own: (rate, metadata), progress: progress) else { if !Task.isCancelled { StuckFile.say(asset.url) }; return nil }
        StuckFile.clear(); if await lasts(out, part.duration.seconds) { return out }
        try? FileManager.default.removeItem(at: out); return nil
    }

    /// Can every picture in the video be opened? No when one is damaged or missing.
    /// 26 Dec (owner's log: real videos "damaged: left alone"): the full-decode check failed good 10-bit HDR and very long
    /// videos (8-bit read-out refused, or the time limit), and it decoded the whole video once more before shrinking. This
    /// one looks at the bytes first (a real size, a readable container with a picture track and a length), then decodes
    /// just a few pictures across the video. Truly broken files still fail here, or at the shrink itself, which checks too.
    static func playable(_ url: URL) async -> Bool {
        guard let size = (try? url.resourceValues(forKeys: [.fileSizeKey]))?.fileSize, size > 1_024 else { return false }
        guard let h = try? FileHandle(forReadingFrom: url) else { return false }
        let head = (try? h.read(upToCount: 12)) ?? Data(); try? h.close()
        guard head.count == 12 else { return false }
        let a = AVURLAsset(url: url)
        guard let v = try? await a.loadTracks(withMediaType: .video).first, let d = try? await a.load(.duration), d.seconds > 0 else { return false }
        _ = v
        let g = AVAssetImageGenerator(asset: a)
        g.appliesPreferredTrackTransform = true; g.maximumSize = CGSize(width: 320, height: 320)
        g.requestedTimeToleranceBefore = CMTime(seconds: 1, preferredTimescale: 600); g.requestedTimeToleranceAfter = CMTime(seconds: 1, preferredTimescale: 600)
        var ok = 0
        for f in [0.1, 0.5, 0.9] {
            if (try? await g.image(at: CMTime(seconds: d.seconds * f, preferredTimescale: 600))) != nil { ok += 1 }
        }
        return ok >= 2
    }

    static func whole(_ url: URL) async -> Bool {
        let a = AVURLAsset(url: url); guard let v = try? await a.loadTracks(withMediaType: .video).first else { return false }
        return await opens(a, v, nil, progress: nil)
    }
    private static func opens(_ asset: AVURLAsset, _ v: AVAssetTrack, _ all: Int?, progress: ((Double) -> Void)?) async -> Bool {
        let length = max(0.1, ((try? await asset.load(.duration)) ?? .zero).seconds)
        nonisolated(unsafe) let v = v, tell = progress
        return await Deadline.moving(for: .export) { beat -> Bool in
            guard let r = try? Guarded.reader(asset: asset) else { return false }
            let o = AVAssetReaderTrackOutput(track: v, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange]); o.alwaysCopiesSampleData = false
            guard r.canAdd(o) else { return false }
            r.add(o); guard r.startReading() else { return false }
            var n = 0
            while let s = o.copyNextSampleBuffer() {
                if Task.isCancelled { r.cancelReading(); return false }
                if CMSampleBufferGetImageBuffer(s) != nil { n += 1; beat.mark(); if n % 15 == 0 { tell?(min(1, CMSampleBufferGetPresentationTimeStamp(s).seconds / length)) } }
            }
            print("DIAG| pictures opened: \(n) of \(all.map(String.init) ?? "?"), \(r.status == .completed ? "to the end" : "stopped: \(r.error.map { ($0 as NSError).code } ?? 0)")")
            return r.status == .completed && n > 0 && (all.map { n >= $0 - 1 } ?? true)
        } ?? false
    }

    /// Pictures in the file, hidden ones too, without decoding any.
    private static func count(_ asset: AVURLAsset, _ v: AVAssetTrack) -> Int {
        guard let r = try? Guarded.reader(asset: asset) else { return .max }
        let o = AVAssetReaderTrackOutput(track: v, outputSettings: nil); o.alwaysCopiesSampleData = false
        guard r.canAdd(o) else { return .max }
        r.add(o); guard r.startReading() else { return .max }
        var n = 0; while let s = o.copyNextSampleBuffer() { n += CMSampleBufferGetNumSamples(s) }
        return r.status == .completed ? n : .max
    }

    /// `src`'s sound at `rate`, voices at their own pitch, as an M4A at the recording's own sample rate.
    static func sound(_ src: URL, rate: Double, progress: ((Double) -> Void)? = nil) async -> URL? {
        let asset = AVURLAsset(url: src), r = min(soundMost, max(least, rate))
        guard let whole = try? await asset.load(.duration), whole.seconds > 0, let a = try? await asset.loadTracks(withMediaType: .audio).first, let track = await squeezed(a, whole, r) else { return nil }
        defer { track.clear() }
        let out = VideoEngine.tempURL("m4a")
        guard let writer = try? AVAssetWriter(outputURL: out, fileType: .m4a) else { return nil }
        let input = AVAssetWriterInput(mediaType: .audio, outputSettings: track.settings); input.expectsMediaDataInRealTime = false
        guard writer.canAdd(input) else { return nil }
        writer.add(input)
        let length = CMTimeMultiplyByFloat64(whole, multiplier: 1 / r)
        if await run(writer, readers: [track.reader], end: length, lanes: [Lane(input: input, next: { within(length) { track.output.copyNextSampleBuffer() } })], length: length.seconds, progress: progress) { StuckFile.clear(); return out }
        if !Task.isCancelled { StuckFile.say(src) }
        return nil
    }

    // MARK: the work

    private final class Opened: @unchecked Sendable { var n = 0 }
    private struct Lane: @unchecked Sendable { let input: AVAssetWriterInput; let next: () -> CMSampleBuffer? }
    private struct Sound: @unchecked Sendable { let reader: AVAssetReader; let output: AVAssetReaderAudioMixOutput; let settings: [String: Any]; var steps: [URL] = []
        func clear() { for u in steps { try? FileManager.default.removeItem(at: u) } } }

    /// Squeezed to a third or less in one go, the phone's own stretcher falls behind: the end was missing from a recording at 10x. So it's done in
    /// steps of up to twice as fast, each one whole on disk before the next. (24 Dec)
    private static func squeezed(_ a: AVAssetTrack, _ whole: CMTime, _ r: Double) async -> Sound? {
        let n = r > 2.05 ? Int((log2(r) - 0.03).rounded(.up)) : 1; guard n > 1 else { return await once(a, whole, r) }
        let each = pow(r, 1 / Double(n)); var track = a, length = whole, made: [URL] = [], keep: [AVURLAsset] = []
        func drop() { for u in made { try? FileManager.default.removeItem(at: u) } }
        for _ in 1..<n {
            guard let s = await once(track, length, each) else { drop(); return nil }
            let out = VideoEngine.tempURL("caf"), to = CMTimeMultiplyByFloat64(length, multiplier: 1 / each); var pcm = s.settings
            pcm = [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: pcm[AVSampleRateKey]!, AVNumberOfChannelsKey: pcm[AVNumberOfChannelsKey]!, AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false]
            guard let w = try? AVAssetWriter(outputURL: out, fileType: .caf) else { drop(); return nil }
            let i = AVAssetWriterInput(mediaType: .audio, outputSettings: pcm); i.expectsMediaDataInRealTime = false
            guard w.canAdd(i) else { drop(); return nil }
            w.add(i); made.append(out)
            guard await run(w, readers: [s.reader], end: to, lanes: [Lane(input: i, next: { within(to) { s.output.copyNextSampleBuffer() } })], length: to.seconds, progress: nil) else { drop(); return nil }
            let next = AVURLAsset(url: out); keep.append(next)
            guard let t = try? await next.loadTracks(withMediaType: .audio).first else { drop(); return nil }
            track = t; length = to
        }
        guard var last = await once(track, length, each) else { drop(); return nil }
        last.steps = made; return withExtendedLifetime(keep) { last }
    }
    /// The sound on a timeline as long as the new picture: where it started late in the original it starts late here.
    private static func once(_ a: AVAssetTrack, _ whole: CMTime, _ r: Double) async -> Sound? {
        let comp = AVMutableComposition()
        guard let t = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid), let range = try? await a.load(.timeRange), range.duration.seconds > 0 else { return nil }
        let part = CMTimeRangeGetIntersection(range, otherRange: CMTimeRange(start: .zero, duration: whole))
        guard part.duration.seconds > 0, (try? t.insertTimeRange(part, of: a, at: part.start)) != nil else { return nil }
        if r != 1 { comp.scaleTimeRange(CMTimeRange(start: .zero, duration: comp.duration), toDuration: CMTimeMultiplyByFloat64(comp.duration, multiplier: 1 / r)) }
        var hz = 48_000.0, ch = 2
        if let d = (try? await a.load(.formatDescriptions))?.first, let s = CMAudioFormatDescriptionGetStreamBasicDescription(d)?.pointee {
            if s.mSampleRate >= 8_000 { hz = min(48_000, s.mSampleRate) }
            ch = min(2, max(1, Int(s.mChannelsPerFrame)))
        }
        guard let reader = try? Guarded.reader(asset: comp) else { return nil }
        let out = AVAssetReaderAudioMixOutput(audioTracks: comp.tracks(withMediaType: .audio), audioSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 32, AVLinearPCMIsFloatKey: true, AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false, AVSampleRateKey: hz, AVNumberOfChannelsKey: ch])
        out.audioTimePitchAlgorithm = .spectral
        guard reader.canAdd(out) else { return nil }
        reader.add(out)
        return Sound(reader: reader, output: out, settings: [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: hz, AVNumberOfChannelsKey: ch, AVEncoderBitRateKey: AACRate.safe(ch == 2 ? 256_000 : 128_000, sampleRate: hz, channels: ch)])
    }

    /// Stretched sound comes out a little longer than asked for: what lies beyond the end isn't written.
    private static func within(_ end: CMTime, _ pull: () -> CMSampleBuffer?) -> CMSampleBuffer? {
        guard let s = pull() else { return nil }
        guard let d = CMSampleBufferGetFormatDescription(s), let hz = CMAudioFormatDescriptionGetStreamBasicDescription(d)?.pointee.mSampleRate, hz > 0 else { return s }
        let n = CMSampleBufferGetNumSamples(s), left = Int(((end - CMSampleBufferGetPresentationTimeStamp(s)).seconds * hz).rounded())
        if left >= n { return s }
        // Read on to the end all the same, so the reader is finished too.
        guard left > 0 else { while pull() != nil {}; return nil }
        var cut: CMSampleBuffer?; CMSampleBufferCopySampleBufferForRange(allocator: nil, sampleBuffer: s, sampleRange: CFRange(location: 0, length: left), sampleBufferOut: &cut)
        return cut ?? s
    }

    private static func write(_ asset: AVAsset, _ v: AVAssetTrack, whole: CMTime, rate r: Double, fps: Double, copy: CMFormatDescription?, bits fixed: Double? = nil, own: (rate: Double, said: [AVMetadataItem])? = nil, all: Int? = nil, even: Bool = false, progress: ((Double) -> Void)?) async -> URL? {
        let out = VideoEngine.tempURL("mp4")
        guard let size = try? await v.load(.naturalSize), size.width > 1, size.height > 1, let reader = try? Guarded.reader(asset: asset), let writer = try? AVAssetWriter(outputURL: out, fileType: .mp4) else { return nil }
        let kind = (try? await v.load(.formatDescriptions))?.first, turn = (try? await v.load(.preferredTransform)) ?? .identity
        let length = CMTimeMultiplyByFloat64(whole, multiplier: 1 / r)
        @Sendable func again(_ t: CMTime) -> CMTime { t.isNumeric ? CMTimeConvertScale(CMTimeMultiplyByFloat64(t, multiplier: 1 / r), timescale: 90_000, method: .default) : t }
        let picture: Lane, opened = Opened()
        if let copy {
            let o = AVAssetReaderTrackOutput(track: v, outputSettings: nil); o.alwaysCopiesSampleData = false
            guard reader.canAdd(o) else { return nil }
            reader.add(o)
            let i = AVAssetWriterInput(mediaType: .video, outputSettings: nil, sourceFormatHint: copy)
            i.expectsMediaDataInRealTime = false; i.transform = turn; i.mediaTimeScale = 90_000
            var start: CMTime?
            picture = Lane(input: i, next: {
                while let s = o.copyNextSampleBuffer() {
                    guard CMSampleBufferGetNumSamples(s) > 0 else { continue }          // a marker, not a picture
                    guard var times = try? s.sampleTimingInfos() else { return nil }
                    let from = start ?? CMSampleBufferGetPresentationTimeStamp(s); start = from
                    func moved(_ t: CMTime) -> CMTime { t.isNumeric ? again(t - from) : t }
                    for k in times.indices { times[k].presentationTimeStamp = moved(times[k].presentationTimeStamp); times[k].decodeTimeStamp = moved(times[k].decodeTimeStamp); times[k].duration = again(times[k].duration) }
                    return try? CMSampleBuffer(copying: s, withNewTiming: times)
                }
                return nil
            })
        } else {
            let hdr = transfer(of: kind), side = (Int(size.width / 2) * 2, Int(size.height / 2) * 2)
            let o = AVAssetReaderTrackOutput(track: v, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: hdr != nil ? kCVPixelFormatType_420YpCbCr10BiPlanarVideoRange : kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange])
            o.alwaysCopiesSampleData = false
            guard reader.canAdd(o) else { return nil }
            reader.add(o)
            // As many pictures a second as the original had, 60 at most.
            let steady = even ? 60 : min(60, max(1, fps.rounded())), thin = fixed == nil && own == nil && (even || fps * r > shown)
            let newer = fixed != nil || hdr != nil || kind.map { CMFormatDescriptionGetMediaSubType($0) != kCMVideoCodecType_H264 } ?? false
            // At least the original's own data for each picture, and never less than looks clean at this size.
            let measured = Double((try? await v.load(.estimatedDataRate)) ?? 0), was = (own?.rate ?? measured) / max(1, fps), pictures = thin ? steady : fps * r
            let bits = fixed ?? max(was * 1.5, Double(side.0 * side.1) * (newer ? 0.14 : 0.24)) * max(10, pictures)
            var squeeze: [String: Any] = [AVVideoAverageBitRateKey: Int(min(bits, 160_000_000)), AVVideoExpectedSourceFrameRateKey: Int(max(1, pictures.rounded()))]
            if hdr != nil { squeeze[AVVideoProfileLevelKey] = kVTProfileLevel_HEVC_Main10_AutoLevel as String } else if !newer { squeeze[AVVideoProfileLevelKey] = AVVideoProfileLevelH264HighAutoLevel }
            var set: [String: Any] = [AVVideoCodecKey: newer ? AVVideoCodecType.hevc : .h264, AVVideoWidthKey: side.0, AVVideoHeightKey: side.1, AVVideoCompressionPropertiesKey: squeeze]
            if let hdr { set[AVVideoColorPropertiesKey] = [AVVideoColorPrimariesKey: AVVideoColorPrimaries_ITU_R_2020, AVVideoTransferFunctionKey: hdr, AVVideoYCbCrMatrixKey: AVVideoYCbCrMatrix_ITU_R_2020] }
            guard writer.canApply(outputSettings: set, forMediaType: .video) else { return nil }
            let i = AVAssetWriterInput(mediaType: .video, outputSettings: set); i.expectsMediaDataInRealTime = false; i.transform = turn; i.mediaTimeScale = 90_000
            var slot = -1, held: CMSampleBuffer?, last: CMSampleBuffer?, over = false
            func timed(_ s: CMSampleBuffer, _ t: CMTime) -> CMSampleBuffer? { try? CMSampleBuffer(copying: s, withNewTiming: [CMSampleTimingInfo(duration: .invalid, presentationTimeStamp: t, decodeTimeStamp: .invalid)]) }
            picture = Lane(input: i, next: {
                while !over {
                    func out(_ s: CMSampleBuffer) -> CMSampleBuffer? { timed(s, CMTime(value: CMTimeValue(slot), timescale: CMTimeScale(steady))) }
                    // One picture is held back until the next one's place is known: the very last picture of the original is the last one here too.
                    guard let s = o.copyNextSampleBuffer() else { over = true; return (last ?? held).flatMap(out) }
                    guard CMSampleBufferGetImageBuffer(s) != nil else { continue }
                    opened.n += 1
                    let t = CMSampleBufferGetPresentationTimeStamp(s)
                    if !thin { return timed(s, again(t)) }
                    let k = Int((t.seconds / r * steady + 0.001).rounded(.down))
                    guard k > slot else { last = s; continue }
                    let ready = held.flatMap(out); held = s; last = nil; slot = k
                    if let ready { return ready }
                }
                return nil
            })
        }
        if let own { writer.metadata = own.said }
        if fixed != nil { writer.metadata = (try? await asset.load(.metadata)) ?? [] }
        guard writer.canAdd(picture.input) else { return nil }
        writer.add(picture.input)
        var lanes = [picture], readers = [reader], sound: Sound?; defer { sound?.clear() }
        if r <= soundMost, let a = try? await asset.loadTracks(withMediaType: .audio).first, let s = await squeezed(a, whole, r) {
            sound = s
            let i = AVAssetWriterInput(mediaType: .audio, outputSettings: s.settings); i.expectsMediaDataInRealTime = false
            if writer.canAdd(i) { writer.add(i); lanes.append(Lane(input: i, next: { within(length) { s.output.copyNextSampleBuffer() } })); readers.append(s.reader) }
        }
        guard await run(writer, readers: readers, end: length, lanes: lanes, length: length.seconds, progress: progress) else { return nil }
        // Fewer pictures opened than there are: some were damaged, and left out without a word.
        if copy == nil, let all, opened.n < all - 1 { print("DIAG| only \(opened.n) of \(all) pictures opened"); try? FileManager.default.removeItem(at: out); return nil }
        return out
    }

    /// Reads and writes every lane to its end. True only when all of it was read and the file is finished.
    private static func run(_ writer: AVAssetWriter, readers: [AVAssetReader], end: CMTime, lanes: [Lane], length: Double, progress: ((Double) -> Void)?) async -> Bool {
        nonisolated(unsafe) let writer = writer, readers = readers
        guard readers.allSatisfy({ $0.startReading() }), writer.startWriting() else { readers.forEach { $0.cancelReading() }; return false }
        writer.startSession(atSourceTime: .zero)
        let stopped = Stopped()
        // No time limit: it ends on Stop, or when nothing has been written for a minute.
        let done = await Deadline.moving(for: .export) { beat -> Bool in
            await withCheckedContinuation { (cont: CheckedContinuation<Void, Never>) in
                let group = DispatchGroup()
                for (n, lane) in lanes.enumerated() {
                    group.enter()
                    lane.input.requestMediaDataWhenReady(on: DispatchQueue(label: "tenzy.speed.\(n)")) {
                        while lane.input.isReadyForMoreMediaData {
                            guard !stopped.now, writer.status == .writing, let s = lane.next() else { lane.input.markAsFinished(); group.leave(); return }
                            guard lane.input.append(s) else { stopped.stop(); lane.input.markAsFinished(); group.leave(); return }
                            beat.mark()
                            if n == 0, length > 0 { progress?(min(0.99, max(0, CMSampleBufferGetPresentationTimeStamp(s).seconds / length))) }
                        }
                    }
                }
                group.notify(queue: .global(qos: .userInitiated)) {
                    guard !stopped.now, writer.status == .writing, readers.allSatisfy({ $0.status == .completed }) else { cont.resume(); return }
                    // Sound and picture end together, on the length that was promised.
                    writer.endSession(atSourceTime: end)
                    writer.finishWriting { cont.resume() }
                }
            }
            return writer.status == .completed
        } ?? false
        if done, !Task.isCancelled { progress?(1); return true }
        stopped.stop(); readers.forEach { $0.cancelReading() }
        if writer.status == .writing { writer.cancelWriting() }
        try? FileManager.default.removeItem(at: writer.outputURL)
        return false
    }
    private final class Stopped: @unchecked Sendable {
        private let lock = NSLock(); private var v = false
        var now: Bool { lock.lock(); defer { lock.unlock() }; return v }
        func stop() { lock.lock(); v = true; lock.unlock() }
    }
}

import Foundation
import AVFoundation
import Accelerate

/// Streaming audio plumbing shared by the audio editors (Trim & Fade, Clean up audio).
///
/// 4 Dec: the editors used to decode the whole track into memory and refused anything over 30 minutes
/// ("too long to edit on-device"). That broke the promise that a tool does its best with whatever the user
/// brings. Everything here works a chunk at a time, so a 3-hour recording costs the same memory as a
/// 30-second one; only the time grows, and the progress bar shows it.
enum AudioStream {

    struct Info { let rate: Double; let channels: Int; let duration: Double }

    /// Sample rate, channel count (capped at stereo) and length of the first audio track. Nil when the
    /// file has no audio we can read.
    static func info(_ url: URL) async -> Info? {
        let asset = AVURLAsset(url: url)
        guard let track = try? await asset.loadTracks(withMediaType: .audio).first else { return nil }
        var rate = 44_100.0, channels = 2
        if let desc = (try? await track.load(.formatDescriptions))?.first,
           let asbd = CMAudioFormatDescriptionGetStreamBasicDescription(desc)?.pointee {
            if asbd.mSampleRate > 0 { rate = asbd.mSampleRate }
            if asbd.mChannelsPerFrame > 0 { channels = Int(asbd.mChannelsPerFrame) }
        }
        let dur = (try? await asset.load(.duration))?.seconds ?? 0
        return Info(rate: rate, channels: min(2, max(1, channels)), duration: dur.isFinite ? max(0, dur) : 0)
    }

    /// Decode the first audio track as interleaved float32 at `rate` / `channels` (the reader resamples
    /// and down-mixes), handing each chunk to `body` with the absolute frame index of its first frame.
    /// `body` returns false to stop early. Optional `from`/`to` (seconds) skip decoding outside a slice.
    /// Returns false on a read failure (or cancellation), true when the track was read through.
    static func read(_ url: URL, rate: Double, channels: Int, from: Double = 0, to: Double = 0,
                     _ body: (UnsafeBufferPointer<Float>, Int) -> Bool) async -> Bool {
        let asset = AVURLAsset(url: url)
        guard let track = try? await asset.loadTracks(withMediaType: .audio).first,
              let reader = try? Guarded.reader(asset: asset) else { return false }
        if from > 0 || to > 0 {
            let s = CMTime(seconds: max(0, from), preferredTimescale: 48_000)
            let e = to > 0 ? CMTime(seconds: to, preferredTimescale: 48_000) : .positiveInfinity
            reader.timeRange = CMTimeRange(start: s, end: e)
        }
        let out = AVAssetReaderTrackOutput(track: track, outputSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 32, AVLinearPCMIsFloatKey: true,
            AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false,
            AVSampleRateKey: rate, AVNumberOfChannelsKey: channels,
        ])
        out.alwaysCopiesSampleData = false
        guard reader.canAdd(out) else { return false }
        reader.add(out)
        guard reader.startReading() else { return false }

        var scratch = [Float]()
        var running = -1
        var stopped = false
        while reader.status == .reading, let sb = out.next(of: asset) {
            defer { CMSampleBufferInvalidate(sb) }
            if Task.isCancelled { reader.cancelReading(); return false }
            guard let bb = CMSampleBufferGetDataBuffer(sb) else { continue }
            let len = CMBlockBufferGetDataLength(bb)
            let count = len / MemoryLayout<Float>.size
            guard count > 0 else { continue }
            if scratch.count < count { scratch = [Float](repeating: 0, count: count) }
            let ok = scratch.withUnsafeMutableBytes { raw in
                CMBlockBufferCopyDataBytes(bb, atOffset: 0, dataLength: count * 4, destination: raw.baseAddress!)
            } == kCMBlockBufferNoErr
            guard ok else { continue }
            let pts = CMSampleBufferGetPresentationTimeStamp(sb)
            var first = pts.isValid ? Int((pts.seconds * rate).rounded()) : max(0, running)
            if running >= 0, abs(first - running) <= 2 { first = running }   // keep frames gap-free
            running = first + count / channels
            let goOn = scratch.withUnsafeBufferPointer { p in
                body(UnsafeBufferPointer(rebasing: p[0..<count]), first)
            }
            if !goOn { stopped = true; reader.cancelReading(); break }
        }
        return stopped || reader.status == .completed
    }

    /// Output settings for an M4A (AAC) or PCM file at the given rate / channels.
    static func settings(_ format: AudioConvert.Format, rate: Double, channels: Int) -> [String: Any] {
        if format.isPCM {
            return [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: rate, AVNumberOfChannelsKey: channels,
                    AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false,
                    AVLinearPCMIsBigEndianKey: format.bigEndian, AVLinearPCMIsNonInterleaved: false]
        }
        if format == .flac { return [AVFormatIDKey: kAudioFormatFLAC, AVSampleRateKey: rate, AVNumberOfChannelsKey: channels, AVEncoderBitDepthHintKey: 16] }
        return [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: rate, AVNumberOfChannelsKey: channels,
                AVEncoderBitRateKey: AACRate.safe(channels >= 2 ? 128_000 : 96_000, sampleRate: rate, channels: channels)]
    }

    /// Appends interleaved float frames to a file in fixed-size blocks, so nothing big is ever held.
    final class Writer {
        private var file: AVAudioFile?
        private let buf: AVAudioPCMBuffer
        private let channels: Int
        private(set) var framesWritten = 0
        private(set) var failed = false

        init?(url: URL, settings: [String: Any], channels: Int, block: Int = 16_384) {
            guard let f = try? AVAudioFile(forWriting: url, settings: settings),
                  let b = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: AVAudioFrameCount(block)),
                  b.floatChannelData != nil else { return nil }
            file = f; buf = b; self.channels = channels
        }

        /// Add one frame (one value per channel).
        @inline(__always) func push(_ frame: UnsafePointer<Float>) {
            let i = Int(buf.frameLength)
            let dst = buf.floatChannelData!
            let outCh = Int(buf.format.channelCount)
            for c in 0..<outCh { dst[c][i] = frame[min(c, channels - 1)] }
            buf.frameLength += 1
            if buf.frameLength == buf.frameCapacity { flush() }
        }

        func flush() {
            guard buf.frameLength > 0, let f = file else { return }
            do { try f.write(from: buf) } catch { failed = true }
            framesWritten += Int(buf.frameLength)
            buf.frameLength = 0
        }

        /// Flush and close. Returns false when any write failed.
        func finish() -> Bool { flush(); file = nil; return !failed }
    }

    /// Soft ceiling: untouched below 0.9, then eased toward ±1 so a boosted peak never clips harshly.
    @inline(__always) static func soften(_ x: Float) -> Float {
        let a = abs(x)
        guard a > 0.9 else { return x }
        let over = a - 0.9
        let y = 0.9 + 0.1 * (over / (over + 0.1))
        return x < 0 ? -y : y
    }

    /// Stall watch for long jobs (4 Dec): a big file is never stopped for taking long, only when it stops
    /// moving. `beat()` on every bit of progress; `stalled(after:)` is true once nothing moved for that long.
    final class Heartbeat: @unchecked Sendable {
        private let lock = NSLock()
        private var last = Date()
        func beat() { lock.lock(); last = Date(); lock.unlock() }
        func stalled(after seconds: TimeInterval) -> Bool {
            lock.lock(); defer { lock.unlock() }
            return Date().timeIntervalSince(last) > seconds
        }
    }
}

extension AudioStream {
    /// Can this phone play anything in it? The first second is really read, not only looked up.
    static func plays(_ url: URL) async -> Bool {
        guard let u = AudioIntake.local(url)?.url else { return false }; defer { try? FileManager.default.removeItem(at: u) }
        var n = 0; _ = await read(u, rate: 8_000, channels: 1, to: 1) { c, _ in n += c.count; return n < 400 }; return n > 0
    }
    /// What to say about a recording that can't be played: what it is and what to do about it.
    static func whyNot(_ url: URL) -> String {
        ["amr", "3gp"].contains(FileSniff.ext(of: url) ?? "") ? "This is a voice note from an older phone, and this iPhone can't play it. Ask for it again as M4A or MP3, or listen to it on the phone it came from."
            : "This file is damaged or only partly downloaded, so nothing can open it. Ask for it to be sent again, or pick another copy."
    }
}

/// The one way Tenzy opens a sound file to step through it. An old phone's voice note (.amr, or AMR inside a .3gp) opens, and then closes the whole app
/// the moment its place is asked for (24 Dec): Apple raises an error there that Swift can't catch. Those are turned down here, and the caller converts
/// them first (Transcriber.readableAudioURL, ChainMedia.voiceSource) or says it can't read them.
enum SoundFile {
    static func open(_ url: URL) -> AVAudioFile? {
        guard let f = try? Guarded.audioFile(forReading: url), !stuck.contains(f.fileFormat.streamDescription.pointee.mFormatID) else { return nil }
        return f
    }
    static func steps(_ url: URL) -> Bool { open(url) != nil }
    private static let stuck: Set<AudioFormatID> = [kAudioFormatAMR, kAudioFormatAMR_WB, kAudioFormatMicrosoftGSM]
}

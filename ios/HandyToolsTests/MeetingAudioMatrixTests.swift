import XCTest
import AVFoundation
@testable import HandyTools

/// 25 Dec: Tenzy crashed on Manan's iPhone running Notes from a meeting on an audio file. Every kind of recording a person
/// brings goes through the meeting-notes path (staged as the app stages it, opened, made readable, read through, then
/// transcribed); any crash fails the run. Whatever can't be read must come back as a plain answer, never a crash.
final class MeetingAudioMatrixTests: XCTestCase {
    private func fixture(_ name: String) throws -> URL {
        let b = Bundle(for: Self.self), parts = name.split(separator: ".", maxSplits: 1).map(String.init)
        return try XCTUnwrap(b.url(forResource: parts[0], withExtension: parts[1]) ?? b.url(forResource: parts[0], withExtension: parts[1], subdirectory: "Sounds/meeting")
            ?? b.url(forResource: parts[0], withExtension: parts[1], subdirectory: "Sounds") ?? b.url(forResource: parts[0], withExtension: parts[1], subdirectory: "meeting"), name)
    }
    private func run(_ src: URL, label: String) async {
        let t = Date()
        let staged = FileLanding.stage(src) ?? src
        let opens = await Transcriber.opens(staged), plays = await AudioStream.plays(staged)
        let readable = await Transcriber.readableAudioURL(for: staged)
        var frames: AVAudioFramePosition = 0
        if let f = SoundFile.open(readable) {
            let cap: AVAudioFrameCount = 16000
            while f.framePosition < f.length, let buf = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: cap) {
                do { try f.read(into: buf, frameCount: cap) } catch { break }
                if buf.frameLength == 0 { break }
                frames += AVAudioFramePosition(buf.frameLength)
            }
        }
        // The whole transcription with a time limit: on a simulator without speech permission it answers "denied".
        let r = await Deadline.run(120) { await MeetingNotes.transcribe(staged) { _ in } }
        let said: String
        switch r { case .some(.success(let x)): said = "text \(x.text.count) chars, \(x.words.count) words"; case .some(.failure(let p)): said = "problem \(p)"; case .none: said = "still working after 120 s" }
        print("AUDIT| meeting \(label): staged as .\(staged.pathExtension), opens \(opens), plays \(plays), readable .\(readable.pathExtension), \(frames) frames, \(said), \(Int(Date().timeIntervalSince(t))) s")
        if readable != staged { try? FileManager.default.removeItem(at: readable) }
    }
    func testEveryKindOfRecording() async throws {
        for n in ["door-memo.m4a", "meet-mp3-called.m4a", "meet.wav", "meet.aac", "meet.flac", "door-phone.amr", "door-nokia.3gp", "meet-vorbis.ogg", "meet-opus.ogg", "meet-whatsapp.opus", "meet-opus-called.mp3"] {
            let u = try fixture(n)
            // Each from a copy, as the app gets it from Files, WhatsApp or Voice Memos.
            let copy = FileManager.default.temporaryDirectory.appendingPathComponent("meet-\(UUID().uuidString.prefix(6))-" + n)
            try? FileManager.default.removeItem(at: copy); try FileManager.default.copyItem(at: u, to: copy)
            await run(copy, label: n)
        }
    }
    func testATwoHourRecording() async throws { await run(try fixture("meet-2h.m4a"), label: "2 hours") }
    func testAVeryLargeRecording() async throws {
        // 22 minutes of stereo 44.1 kHz WAV, about 230 MB, written here so it isn't kept in the repo.
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("meet-large-\(UUID().uuidString.prefix(6)).wav")
        let fmt = AVAudioFormat(standardFormatWithSampleRate: 44100, channels: 2)!
        do {
            let f = try AVAudioFile(forWriting: u, settings: [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 44100, AVNumberOfChannelsKey: 2, AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false])
            let buf = AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: 44100)!; buf.frameLength = 44100
            for i in 0..<Int(buf.frameLength) { let v = Float(sin(Double(i) * 2 * .pi * 220 / 44100) * 0.2); buf.floatChannelData![0][i] = v; buf.floatChannelData![1][i] = v }
            for _ in 0..<(22 * 60) { try f.write(from: buf) }
        }
        defer { try? FileManager.default.removeItem(at: u) }
        let size = (try? u.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0
        XCTAssertGreaterThan(size, 200_000_000, "the large file isn't large")
        await run(u, label: "large WAV \(size / 1_000_000) MB")
    }
}

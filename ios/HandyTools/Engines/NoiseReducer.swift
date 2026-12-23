import Foundation
import Accelerate

/// Takes steady noise (a fan, traffic, hiss, an air conditioner) out from UNDER a voice, not only from the gaps between words.
///
/// 22 Dec: Audio Cleanup only turned the quiet moments down, so the hiss came back with every word. This looks at the sound in short
/// overlapping slices, learns from the recording's own quietest moments what the noise sounds like at every pitch, and turns down each
/// pitch by how much of it is noise. Any length: it keeps a few thousand samples at a time. Nothing leaves the phone.
final class NoiseSpectrum {
    let size: Int, hop: Int, channels: Int
    let window: [Float]
    private let setup: FFTSetup, log2n: vDSP_Length
    private var re: [[Float]], im: [[Float]], work: [Float]
    var half: Int { size / 2 }

    init?(rate: Double, channels: Int) {
        size = rate >= 32_000 ? 2048 : rate >= 16_000 ? 1024 : 512
        hop = size / 4; self.channels = max(1, channels); log2n = vDSP_Length(log2(Double(size)).rounded())
        guard let s = vDSP_create_fftsetup(log2n, FFTRadix(kFFTRadix2)) else { return nil }
        setup = s
        let n = size
        window = (0..<n).map { Float((0.5 - 0.5 * cos(2 * Double.pi * Double($0) / Double(n))).squareRoot()) }
        re = Array(repeating: [Float](repeating: 0, count: n / 2), count: self.channels); im = re
        work = [Float](repeating: 0, count: n)
    }
    deinit { vDSP_destroy_fftsetup(setup) }

    /// One slice of one channel into pitches.
    func forward(_ x: [Float], _ c: Int) {
        vDSP_vmul(x, 1, window, 1, &work, 1, vDSP_Length(size))
        re[c].withUnsafeMutableBufferPointer { r in im[c].withUnsafeMutableBufferPointer { i in
            var z = DSPSplitComplex(realp: r.baseAddress!, imagp: i.baseAddress!)
            work.withUnsafeBytes { vDSP_ctoz($0.bindMemory(to: DSPComplex.self).baseAddress!, 2, &z, 1, vDSP_Length(half)) }
            vDSP_fft_zrip(setup, &z, 1, log2n, FFTDirection(FFT_FORWARD))
        } }
    }
    /// How strong each pitch is, over all channels.
    func power(_ p: inout [Float]) {
        for k in 0...half { p[k] = 0 }
        for c in 0..<channels {
            p[0] += re[c][0] * re[c][0]; p[half] += im[c][0] * im[c][0]
            for k in 1..<half { p[k] += re[c][k] * re[c][k] + im[c][k] * im[c][k] }
        }
    }
    /// The slice back as sound, each pitch turned down by `g`, added into `out`.
    func back(_ g: [Float], _ c: Int, into out: inout [Float]) {
        re[c][0] *= g[0]; im[c][0] *= g[half]
        for k in 1..<half { re[c][k] *= g[k]; im[c][k] *= g[k] }
        re[c].withUnsafeMutableBufferPointer { r in im[c].withUnsafeMutableBufferPointer { i in
            var z = DSPSplitComplex(realp: r.baseAddress!, imagp: i.baseAddress!)
            vDSP_fft_zrip(setup, &z, 1, log2n, FFTDirection(FFT_INVERSE))
            work.withUnsafeMutableBytes { vDSP_ztoc(&z, 1, $0.bindMemory(to: DSPComplex.self).baseAddress!, 2, vDSP_Length(half)) }
        } }
        var scale = Float(1) / Float(2 * size) / 2          // the FFT's own factor, and two for the four overlapping windows
        vDSP_vsmul(work, 1, &scale, &work, 1, vDSP_Length(size))
        for k in 0..<size { out[k] += work[k] * window[k] }
    }
}

/// What the noise sounds like, learnt from the recording's quietest moments.
final class NoiseMeter {
    struct Noise { let power: [Float]; /// How far the loud parts stand above it, in dB. A steady song has almost none, and then nothing may be taken out.
        let above: Double }
    private let s: NoiseSpectrum
    private var buf: [[Float]], fill = 0, p: [Float], block: [Float], inBlock = 0
    private var quiet: [(e: Float, p: [Float])] = [], energies: [Float] = []

    init?(rate: Double, channels: Int) {
        guard let s = NoiseSpectrum(rate: rate, channels: channels) else { return nil }
        self.s = s; buf = Array(repeating: [Float](repeating: 0, count: s.size), count: s.channels)
        p = [Float](repeating: 0, count: s.half + 1); block = p
    }
    /// One moment of sound, a value per channel.
    @inline(__always) func push(_ frame: UnsafePointer<Float>) {
        for c in 0..<s.channels { buf[c][fill] = frame[c] }
        fill += 1
        guard fill == s.size else { return }
        for c in 0..<s.channels { s.forward(buf[c], c); buf[c].withUnsafeMutableBufferPointer { b in memmove(b.baseAddress!, b.baseAddress! + s.hop, (s.size - s.hop) * 4) } }
        fill = s.size - s.hop
        s.power(&p); vDSP_vadd(block, 1, p, 1, &block, 1, vDSP_Length(p.count)); inBlock += 1
        guard inBlock == 8 else { return }
        var e: Float = 0, k = Float(1) / 8
        vDSP_vsmul(block, 1, &k, &block, 1, vDSP_Length(block.count)); vDSP_sve(block, 1, &e, vDSP_Length(block.count))
        energies.append(e)
        // The quietest 64 stretches are enough; real silence (a paused recording) teaches nothing.
        if e > 1e-6, quiet.count < 64 || e < quiet[quiet.count - 1].e {
            let at = quiet.firstIndex { $0.e > e } ?? quiet.count
            quiet.insert((e, block), at: at); if quiet.count > 64 { quiet.removeLast() }
        }
        for i in 0..<block.count { block[i] = 0 }; inBlock = 0
    }
    var noise: Noise? {
        let heard = energies.filter { $0 > 1e-6 }.sorted()
        guard heard.count >= 3 else { return nil }
        let use = quiet.prefix(max(3, min(64, heard.count / 10)))
        var sum = [Float](repeating: 0, count: s.half + 1)
        for q in use { vDSP_vadd(sum, 1, q.p, 1, &sum, 1, vDSP_Length(sum.count)) }
        var k = Float(1) / Float(max(1, use.count)); vDSP_vsmul(sum, 1, &k, &sum, 1, vDSP_Length(sum.count))
        let total = sum.reduce(0, +), loud = heard[min(heard.count - 1, heard.count * 8 / 10)]
        guard total > 0 else { return nil }
        return Noise(power: sum, above: 10 * log10(Double(loud / total)))
    }
}

/// Takes that noise out, moment by moment.
final class NoiseReducer {
    private let s: NoiseSpectrum, floor: Float
    private var limit: [Float]
    private var buf: [[Float]], ola: [[Float]], p: [Float], g: [Float], last: [Float]
    private var fill: Int, skip: Int, taken = 0, given = 0
    private var frame: [Float]

    /// nil when there is no steady noise to take out: the sound is left as it is.
    init?(rate: Double, channels: Int, noise: NoiseMeter.Noise, strength: Double) {
        let how = min(1, max(0, strength)) * min(1, max(0, (noise.above - 3) / 6))
        guard how > 0.02, let s = NoiseSpectrum(rate: rate, channels: channels), noise.power.count == s.half + 1 else { return nil }
        self.s = s
        limit = noise.power.map { $0 * Float(1 + 1.5 * how) + 1e-12 }
        floor = Float(pow(10, -(6 + 18 * how) / 20))
        buf = Array(repeating: [Float](repeating: 0, count: s.size), count: s.channels); ola = buf
        p = [Float](repeating: 0, count: s.half + 1); g = p; last = p
        fill = s.size - s.hop; skip = s.size - s.hop; frame = [Float](repeating: 0, count: s.channels)
    }
    /// One moment in; `out` gets finished moments, a little later.
    @inline(__always) func push(_ x: UnsafePointer<Float>, _ out: (UnsafeMutablePointer<Float>) -> Void) {
        taken += 1; add(x, out)
    }
    /// The last moments, once everything is in.
    func finish(_ out: (UnsafeMutablePointer<Float>) -> Void) {
        let none = [Float](repeating: 0, count: s.channels)
        while given < taken { none.withUnsafeBufferPointer { add($0.baseAddress!, out) } }
    }
    @inline(__always) private func add(_ x: UnsafePointer<Float>, _ out: (UnsafeMutablePointer<Float>) -> Void) {
        for c in 0..<s.channels { buf[c][fill] = x[c] }
        fill += 1
        if fill == s.size { turn(out) }
    }
    private func turn(_ out: (UnsafeMutablePointer<Float>) -> Void) {
        for c in 0..<s.channels { s.forward(buf[c], c) }
        s.power(&p)
        // How much of each pitch is more than noise, carried over from the slice before: without that, what's left sparkles.
        for k in 0..<p.count {
            let over = p[k] / limit[k], xi = 0.94 * last[k] + 0.06 * max(over - 1, 0), v = max(xi / (1 + xi), floor)
            g[k] = v; last[k] = v * v * over
        }
        for c in 0..<s.channels {
            s.back(g, c, into: &ola[c])
            buf[c].withUnsafeMutableBufferPointer { b in memmove(b.baseAddress!, b.baseAddress! + s.hop, (s.size - s.hop) * 4) }
        }
        for i in 0..<s.hop {
            if skip > 0 { skip -= 1; continue }
            guard given < taken else { break }
            for c in 0..<s.channels { frame[c] = ola[c][i] }
            frame.withUnsafeMutableBufferPointer { out($0.baseAddress!) }
            given += 1
        }
        for c in 0..<s.channels {
            ola[c].withUnsafeMutableBufferPointer { b in memmove(b.baseAddress!, b.baseAddress! + s.hop, (s.size - s.hop) * 4) }
            for k in (s.size - s.hop)..<s.size { ola[c][k] = 0 }
        }
        fill = s.size - s.hop
    }
}

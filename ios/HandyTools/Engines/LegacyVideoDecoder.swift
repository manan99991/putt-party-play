import Foundation
import AVFoundation
import CoreMedia
import CoreVideo
import AetherLibavformat
import AetherLibavcodec
import AetherLibavutil
import AetherLibswscale
import AetherLibswresample
import AetherLibavfilter

/// Streams an old video (DVD VOB, MPEG-2, WMV, Flash, RealVideo, DivX, camcorder) frame by frame so it can PLAY straight
/// away — no full-file transcode first (18 Dec, Manan's .vob that sat on "converting…"). FFmpeg (LGPL, the same libraries
/// LegacyVideo.swift uses for saving) decodes on the phone; this hands back ready-to-show `CMSampleBuffer`s — pictures as
/// BGRA image buffers with a presentation time, sound as 48 kHz stereo — which an `AVSampleBufferRenderSynchronizer` plays
/// in step. Interlaced DVD/camcorder video is deinterlaced (bwdif). Nothing leaves the phone.
///
/// It is the read half of the proven `LegacyVideo.convert` decode loop, pulled one sample at a time instead of written to a
/// file. Saving a standard MP4 is still `LegacyVideo.convert`, run only when the person saves or shares.
final class LegacyVideoDecoder {
    enum Sample { case video(CMSampleBuffer), audio(CMSampleBuffer), end }
    enum Failure: Error { case open, noVideo, decoder }

    let outW: Int
    let outH: Int
    let hasAudio: Bool
    /// The file's length in seconds (0 when unknown).
    let duration: Double

    private var fmt: UnsafeMutablePointer<AVFormatContext>?
    private var vCtx: UnsafeMutablePointer<AVCodecContext>?
    private var aCtx: UnsafeMutablePointer<AVCodecContext>?
    private let vIndex: Int32
    private let aIndex: Int32
    private let vTB: AVRational
    private var aTB = AVRational(num: 1, den: 48_000)
    private let startSeconds: Double
    private let sar: AVRational

    private var sws: UnsafeMutablePointer<SwsContext>?
    private var swr: OpaquePointer?
    private var outLayout = AVChannelLayout()
    private var pool: CVPixelBufferPool?
    private var videoFormat: CMVideoFormatDescription?

    // Deinterlacer, built on the first interlaced picture.
    private var graph: UnsafeMutablePointer<AVFilterGraph>?
    private var bufSrc: UnsafeMutablePointer<AVFilterContext>?
    private var bufSink: UnsafeMutablePointer<AVFilterContext>?
    private var graphTried = false

    private var pkt: UnsafeMutablePointer<AVPacket>?
    private var frame: UnsafeMutablePointer<AVFrame>?
    private var filtered: UnsafeMutablePointer<AVFrame>?

    private var lastVideoTime = -1.0
    private var audioSamples: Int64 = 0
    private var audioStartSeconds: Double?
    private var finished = false

    // The pull state machine (mirrors the Android reader): 0 reading packets, 1 flush picture, 2 flush filter, 3 flush
    // sound, 4 done; `cur` is the decoder that may still hold frames (0 none, 1 picture, 2 sound).
    private var stage = 0
    private var cur = 0

    init(url: URL) throws {
        var f: UnsafeMutablePointer<AVFormatContext>? = nil
        guard avformat_open_input(&f, url.path, nil, nil) >= 0, let fc = f else { throw Failure.open }
        guard avformat_find_stream_info(fc, nil) >= 0 else { avformat_close_input(&f); throw Failure.open }
        fmt = f

        let vi = av_find_best_stream(fc, AVMEDIA_TYPE_VIDEO, -1, -1, nil, 0)
        guard vi >= 0, let vStream = fc.pointee.streams[Int(vi)] else { throw Failure.noVideo }
        vIndex = vi
        guard let vPar = vStream.pointee.codecpar else { throw Failure.decoder }
        guard let vDec = avcodec_find_decoder(vPar.pointee.codec_id) else { throw Failure.decoder }
        var vc = avcodec_alloc_context3(vDec)
        guard let v = vc, avcodec_parameters_to_context(v, vPar) >= 0 else { avcodec_free_context(&vc); throw Failure.decoder }
        v.pointee.thread_count = 0
        guard avcodec_open2(v, vDec, nil) >= 0 else { avcodec_free_context(&vc); throw Failure.decoder }
        vCtx = v
        let srcW = Int(vPar.pointee.width), srcH = Int(vPar.pointee.height)
        guard srcW > 0, srcH > 0 else { throw Failure.decoder }
        var s = vPar.pointee.sample_aspect_ratio
        if s.num <= 0 || s.den <= 0 { s = vStream.pointee.sample_aspect_ratio }
        sar = s
        var w = srcW
        if s.num > 0, s.den > 0 { w = Int((Double(srcW) * Double(s.num) / Double(s.den)).rounded()) }
        outW = max(2, w / 2 * 2)
        outH = max(2, srcH / 2 * 2)
        vTB = vStream.pointee.time_base

        let ai = av_find_best_stream(fc, AVMEDIA_TYPE_AUDIO, -1, vi, nil, 0)
        var foundAudio = false
        if ai >= 0, let aStream = fc.pointee.streams[Int(ai)], let aDec = avcodec_find_decoder(aStream.pointee.codecpar.pointee.codec_id) {
            var ac = avcodec_alloc_context3(aDec)
            if let a = ac, avcodec_parameters_to_context(a, aStream.pointee.codecpar) >= 0, avcodec_open2(a, aDec, nil) >= 0 {
                aCtx = a; aTB = aStream.pointee.time_base; foundAudio = true
            } else { avcodec_free_context(&ac) }
        }
        aIndex = foundAudio ? ai : -1
        hasAudio = foundAudio

        startSeconds = fc.pointee.start_time != Int64.min ? Double(fc.pointee.start_time) / Double(AV_TIME_BASE) : 0
        duration = fc.pointee.duration > 0 ? Double(fc.pointee.duration) / Double(AV_TIME_BASE) : 0

        av_channel_layout_default(&outLayout, 2)
        pkt = av_packet_alloc()
        frame = av_frame_alloc()
        filtered = av_frame_alloc()

        let attrs: [String: Any] = [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: outW, kCVPixelBufferHeightKey as String: outH,
            kCVPixelBufferIOSurfacePropertiesKey as String: [:],
        ]
        var p: CVPixelBufferPool?
        CVPixelBufferPoolCreate(nil, nil, attrs as CFDictionary, &p)
        pool = p
    }

    deinit {
        avfilter_graph_free(&graph)
        sws_freeContext(sws)
        swr_free(&swr)
        av_channel_layout_uninit(&outLayout)
        av_packet_free(&pkt)
        av_frame_free(&frame)
        av_frame_free(&filtered)
        avcodec_free_context(&vCtx)
        avcodec_free_context(&aCtx)
        avformat_close_input(&fmt)
    }

    /// The next picture or stretch of sound, decoded on demand. `.end` once the file is done. Call off the main thread.
    func next() -> Sample {
        guard !finished, let fc = fmt, let vc = vCtx, let p = pkt, let fr = frame, let ff = filtered else { return .end }
        while true {
            // Pictures waiting in the deinterlacer.
            if let sink = bufSink {
                if av_buffersink_get_frame(sink, ff) >= 0 {
                    let made = makeVideo(ff, tb: av_buffersink_get_time_base(sink))
                    av_frame_unref(ff)
                    if let s = made { return .video(s) }
                    continue
                }
            }
            // Frames waiting in a decoder.
            if cur == 1 {
                if avcodec_receive_frame(vc, fr) >= 0 {
                    let interlaced = (fr.pointee.flags & AV_FRAME_FLAG_INTERLACED) != 0
                    if (interlaced || bufSrc != nil), ensureGraph(fr) {
                        av_buffersrc_add_frame(bufSrc, fr); av_frame_unref(fr); continue
                    }
                    let made = makeVideo(fr, tb: vTB)
                    av_frame_unref(fr)
                    if let s = made { return .video(s) }
                    continue
                }
                cur = 0
            } else if cur == 2, let ac = aCtx {
                if avcodec_receive_frame(ac, fr) >= 0 {
                    let made = makeAudio(fr)
                    av_frame_unref(fr)
                    if let s = made { return .audio(s) }
                    continue
                }
                cur = 0
            }
            switch stage {
            case 0:
                if av_read_frame(fc, p) < 0 { stage = 1; avcodec_send_packet(vc, nil); cur = 1; continue }
                if p.pointee.stream_index == vIndex { if avcodec_send_packet(vc, p) >= 0 { cur = 1 } }
                else if p.pointee.stream_index == aIndex, let ac = aCtx { if avcodec_send_packet(ac, p) >= 0 { cur = 2 } }
                av_packet_unref(p)
                continue
            case 1:
                stage = 2
                if bufSrc != nil { av_buffersrc_add_frame(bufSrc, nil) }
                continue
            case 2:
                stage = 3
                if let ac = aCtx { avcodec_send_packet(ac, nil); cur = 2 }
                continue
            default:
                finished = true
                return .end
            }
        }
    }

    /// Carries on from `seconds`: the reader jumps to the nearest whole picture before it and drops what comes earlier, so the
    /// first picture out is the one asked for. Call where `next()` is called.
    func seek(to seconds: Double) {
        guard let fc = fmt, let vc = vCtx else { return }
        let want = max(0, duration > 0 ? min(seconds, max(0, duration - 0.2)) : seconds)
        // These files have no index: the reader stops at any piece near the moment, often after the last whole picture, and
        // the next one can be half a second on. So it starts a little earlier (or from the top) and reads up to the moment.
        let ts = Int64((want - 1.5 + startSeconds) * Double(AV_TIME_BASE))
        let went = want < 1.5 ? av_seek_frame(fc, -1, 0, AVSEEK_FLAG_BYTE) : av_seek_frame(fc, -1, ts, AVSEEK_FLAG_BACKWARD)
        guard went >= 0 else { return }
        avcodec_flush_buffers(vc)
        if let ac = aCtx { avcodec_flush_buffers(ac) }
        avfilter_graph_free(&graph); bufSrc = nil; bufSink = nil; graphTried = false
        swr_free(&swr)
        stage = 0; cur = 0; finished = false
        lastVideoTime = -1; audioStartSeconds = nil; audioSamples = 0
        skipTo = want
        progress = duration > 0 ? want / duration : 0
    }
    /// After a jump: pictures and sound before this moment are read (later ones are built from them) but not handed out.
    private var skipTo = 0.0

    /// How far through the file the reader has pulled (0…1), from the last packet's time.
    private(set) var progress: Double = 0

    private func ensureGraph(_ f: UnsafeMutablePointer<AVFrame>) -> Bool {
        if graphTried { return bufSrc != nil }
        graphTried = true
        graph = avfilter_graph_alloc()
        let args = "video_size=\(f.pointee.width)x\(f.pointee.height):pix_fmt=\(f.pointee.format):time_base=\(vTB.num)/\(max(vTB.den, 1)):pixel_aspect=\(max(sar.num, 1))/\(max(sar.den, 1))"
        var bw: UnsafeMutablePointer<AVFilterContext>? = nil
        if let g = graph,
           avfilter_graph_create_filter(&bufSrc, avfilter_get_by_name("buffer"), "in", args, nil, g) >= 0,
           avfilter_graph_create_filter(&bw, avfilter_get_by_name("bwdif"), "deint", "mode=send_frame:deint=interlaced", nil, g) >= 0,
           avfilter_graph_create_filter(&bufSink, avfilter_get_by_name("buffersink"), "out", nil, nil, g) >= 0,
           avfilter_link(bufSrc, 0, bw, 0) >= 0, avfilter_link(bw, 0, bufSink, 0) >= 0,
           avfilter_graph_config(g, nil) >= 0 {
            return true
        }
        avfilter_graph_free(&graph); bufSrc = nil; bufSink = nil
        return false
    }

    private func makeVideo(_ frm: UnsafeMutablePointer<AVFrame>, tb: AVRational) -> CMSampleBuffer? {
        var pts = frm.pointee.best_effort_timestamp
        if pts == Int64.min { pts = frm.pointee.pts }
        var t = pts == Int64.min ? max(lastVideoTime, skipTo) + 1.0 / 30 : Double(pts) * av_q2d(tb) - startSeconds
        if t <= lastVideoTime { t = lastVideoTime + 0.001 }
        if t < 0 { t = 0 }
        if t <= lastVideoTime { return nil }
        if t < skipTo - 0.02 { return nil }
        if duration > 0 { progress = min(0.99, max(progress, t / duration)) }
        guard let pool else { return nil }
        var pbOut: CVPixelBuffer?
        guard CVPixelBufferPoolCreatePixelBuffer(nil, pool, &pbOut) == kCVReturnSuccess, let pb = pbOut else { return nil }
        let fmtIn = AVPixelFormat(rawValue: frm.pointee.format)
        guard let ctx = sws_getCachedContext(sws, frm.pointee.width, frm.pointee.height, fmtIn,
                                              Int32(outW), Int32(outH), AV_PIX_FMT_BGRA, 4 /* SWS_BICUBIC */, nil, nil, nil) else { return nil }
        sws = ctx
        CVPixelBufferLockBaseAddress(pb, [])
        var data = frm.pointee.data
        var lines = frm.pointee.linesize
        let srcPlanes: [UnsafePointer<UInt8>?] = withUnsafeBytes(of: &data) { Array($0.bindMemory(to: UnsafePointer<UInt8>?.self)) }
        let srcLines: [Int32] = withUnsafeBytes(of: &lines) { Array($0.bindMemory(to: Int32.self)) }
        let dstPlanes: [UnsafeMutablePointer<UInt8>?] = [CVPixelBufferGetBaseAddress(pb)?.assumingMemoryBound(to: UInt8.self), nil, nil, nil]
        let dstLines: [Int32] = [Int32(CVPixelBufferGetBytesPerRow(pb)), 0, 0, 0]
        sws_scale(ctx, srcPlanes, srcLines, 0, frm.pointee.height, dstPlanes, dstLines)
        CVPixelBufferUnlockBaseAddress(pb, [])
        lastVideoTime = t

        if videoFormat == nil {
            var fd: CMVideoFormatDescription?
            CMVideoFormatDescriptionCreateForImageBuffer(allocator: nil, imageBuffer: pb, formatDescriptionOut: &fd)
            videoFormat = fd
        }
        guard let fd = videoFormat else { return nil }
        var timing = CMSampleTimingInfo(duration: CMTime(value: 1, timescale: 30),
                                        presentationTimeStamp: CMTime(seconds: t, preferredTimescale: 90_000),
                                        decodeTimeStamp: .invalid)
        var sb: CMSampleBuffer?
        guard CMSampleBufferCreateForImageBuffer(allocator: nil, imageBuffer: pb, dataReady: true,
                                                 makeDataReadyCallback: nil, refcon: nil, formatDescription: fd,
                                                 sampleTiming: &timing, sampleBufferOut: &sb) == noErr else { return nil }
        return sb
    }

    private func makeAudio(_ frm: UnsafeMutablePointer<AVFrame>) -> CMSampleBuffer? {
        if swr == nil {
            var s: OpaquePointer? = nil
            guard swr_alloc_set_opts2(&s, &outLayout, AV_SAMPLE_FMT_S16, 48_000, &frm.pointee.ch_layout,
                                      AVSampleFormat(rawValue: frm.pointee.format), frm.pointee.sample_rate, 0, nil) >= 0,
                  swr_init(s) >= 0 else { swr_free(&s); return nil }
            swr = s
        }
        if audioStartSeconds == nil {
            let pts = frm.pointee.best_effort_timestamp
            let at = max(0, pts == Int64.min ? skipTo : Double(pts) * av_q2d(aTB) - startSeconds)
            if at < skipTo - 0.02 { return nil }
            audioStartSeconds = at
        }
        let maxOut = Int(swr_get_out_samples(swr, frm.pointee.nb_samples))
        guard maxOut > 0 else { return nil }
        var buf = [UInt8](repeating: 0, count: maxOut * 4)
        let inPlanes = UnsafeRawPointer(frm.pointee.extended_data).assumingMemoryBound(to: UnsafePointer<UInt8>?.self)
        let got: Int32 = buf.withUnsafeMutableBufferPointer { b in
            var out: UnsafeMutablePointer<UInt8>? = b.baseAddress
            return swr_convert(swr, &out, Int32(maxOut), inPlanes, frm.pointee.nb_samples)
        }
        guard got > 0 else { return nil }
        let bytes = Int(got) * 4
        var asbd = AudioStreamBasicDescription(mSampleRate: 48_000, mFormatID: kAudioFormatLinearPCM,
                                               mFormatFlags: kLinearPCMFormatFlagIsSignedInteger | kLinearPCMFormatFlagIsPacked,
                                               mBytesPerPacket: 4, mFramesPerPacket: 1, mBytesPerFrame: 4, mChannelsPerFrame: 2,
                                               mBitsPerChannel: 16, mReserved: 0)
        var desc: CMAudioFormatDescription?
        guard CMAudioFormatDescriptionCreate(allocator: nil, asbd: &asbd, layoutSize: 0, layout: nil, magicCookieSize: 0,
                                             magicCookie: nil, extensions: nil, formatDescriptionOut: &desc) == noErr, let desc else { return nil }
        var block: CMBlockBuffer?
        guard CMBlockBufferCreateWithMemoryBlock(allocator: nil, memoryBlock: nil, blockLength: bytes, blockAllocator: nil,
                                                 customBlockSource: nil, offsetToData: 0, dataLength: bytes, flags: 0,
                                                 blockBufferOut: &block) == noErr, let block else { return nil }
        guard bytes > 0, buf.count >= bytes else { return nil }
        buf.withUnsafeBytes { raw in guard let base = raw.baseAddress else { return }; _ = CMBlockBufferReplaceDataBytes(with: base, blockBuffer: block, offsetIntoDestination: 0, dataLength: bytes) }
        let at = CMTimeAdd(CMTime(seconds: audioStartSeconds ?? 0, preferredTimescale: 48_000), CMTime(value: audioSamples, timescale: 48_000))
        var sample: CMSampleBuffer?
        guard CMAudioSampleBufferCreateReadyWithPacketDescriptions(allocator: nil, dataBuffer: block, formatDescription: desc,
                                                                   sampleCount: CMItemCount(got), presentationTimeStamp: at,
                                                                   packetDescriptions: nil, sampleBufferOut: &sample) == noErr,
              let sample else { return nil }
        audioSamples += Int64(got)
        return sample
    }
}

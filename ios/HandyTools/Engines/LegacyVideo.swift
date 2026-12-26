import Foundation
import AVFoundation
import CoreVideo
import AetherLibavformat
import AetherLibavcodec
import AetherLibavutil
import AetherLibswscale
import AetherLibswresample
import AetherLibavfilter

/// Old video iPhone can't decode (12 Dec, Manan's .vob from Files): DVD VOB and MPEG-2, Windows Media, Flash, RealVideo,
/// DivX and camcorder files. FFmpeg (LGPL, FFmpegBuild — no network code) reads and decodes them on the phone; Apple's
/// own encoder writes an ordinary H.264/AAC MP4 that plays, saves and shares anywhere. Interlaced DVD and camcorder
/// video is deinterlaced (bwdif) so moving edges don't comb. Nothing leaves the phone.
enum LegacyVideo {
    enum Failure: Error { case open, noVideo, decoder, writer, cancelled }

    private static let errEOF: Int32 = -0x2046_4F45      // AVERROR_EOF  = FFERRTAG('E','O','F',' ')
    private static let errAgain: Int32 = -EAGAIN          // AVERROR(EAGAIN)

    /// Whether FFmpeg can read the file and has a decoder for its picture (cheap: opens the header only).
    static func canConvert(_ url: URL) -> Bool {
        var fmt: UnsafeMutablePointer<AVFormatContext>? = nil
        guard avformat_open_input(&fmt, url.path, nil, nil) >= 0, let f = fmt else { return false }
        defer { avformat_close_input(&fmt) }
        guard avformat_find_stream_info(f, nil) >= 0 else { return false }
        let v = av_find_best_stream(f, AVMEDIA_TYPE_VIDEO, -1, -1, nil, 0)
        guard v >= 0, let s = f.pointee.streams[Int(v)] else { return false }
        return avcodec_find_decoder(s.pointee.codecpar.pointee.codec_id) != nil
    }

    /// The finished MP4 for `src`, cached so opening the same file twice converts once.
    static func cachedOutput(for src: URL) -> URL {
        let size = (try? src.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("converted", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let base = src.deletingPathExtension().lastPathComponent
        return dir.appendingPathComponent("\(base)-\(size).mp4")
    }

    /// Converts `src` to an MP4 at `dst`. `progress` gets 0…1; `cancelled` is polled between packets.
    static func convert(_ src: URL, to dst: URL, progress: @escaping (Double) -> Void, cancelled: @escaping () -> Bool) throws {
        try? FileManager.default.removeItem(at: dst)
        var fmt: UnsafeMutablePointer<AVFormatContext>? = nil
        guard avformat_open_input(&fmt, src.path, nil, nil) >= 0, let f = fmt else { throw Failure.open }
        defer { avformat_close_input(&fmt) }
        guard avformat_find_stream_info(f, nil) >= 0 else { throw Failure.open }

        // Picture
        let vIndex = av_find_best_stream(f, AVMEDIA_TYPE_VIDEO, -1, -1, nil, 0)
        guard vIndex >= 0, let vStream = f.pointee.streams[Int(vIndex)] else { throw Failure.noVideo }
        guard let vPar = vStream.pointee.codecpar else { throw Failure.decoder }
        guard let vDec = avcodec_find_decoder(vPar.pointee.codec_id) else { throw Failure.decoder }
        var vCtx = avcodec_alloc_context3(vDec)
        defer { avcodec_free_context(&vCtx) }
        guard let vc = vCtx, avcodec_parameters_to_context(vc, vPar) >= 0, avcodec_open2(vc, vDec, nil) >= 0 else { throw Failure.decoder }
        let srcW = Int(vPar.pointee.width), srcH = Int(vPar.pointee.height)
        guard srcW > 0, srcH > 0 else { throw Failure.decoder }
        // DVD pixels aren't square (720×480 shown at 4:3 or 16:9): size the MP4 as the picture is meant to look.
        let sar = vPar.pointee.sample_aspect_ratio
        var outW = srcW
        if sar.num > 0, sar.den > 0 { outW = Int((Double(srcW) * Double(sar.num) / Double(sar.den)).rounded()) }
        outW = max(2, outW / 2 * 2)
        let outH = max(2, srcH / 2 * 2)
        let vTB = vStream.pointee.time_base

        // Sound (optional)
        let aIndex = av_find_best_stream(f, AVMEDIA_TYPE_AUDIO, -1, vIndex, nil, 0)
        var aCtx: UnsafeMutablePointer<AVCodecContext>? = nil
        defer { avcodec_free_context(&aCtx) }
        var aTB = AVRational(num: 1, den: 48_000)
        if aIndex >= 0, let aStream = f.pointee.streams[Int(aIndex)], let aDec = avcodec_find_decoder(aStream.pointee.codecpar.pointee.codec_id) {
            aCtx = avcodec_alloc_context3(aDec)
            if let ac = aCtx, avcodec_parameters_to_context(ac, aStream.pointee.codecpar) >= 0, avcodec_open2(ac, aDec, nil) >= 0 {
                aTB = aStream.pointee.time_base
            } else { avcodec_free_context(&aCtx) }
        }

        // Writer: H.264 (hardware) + AAC, the bitrate scaled to the picture.
        let writer: AVAssetWriter
        do { writer = try AVAssetWriter(outputURL: dst, fileType: .mp4) } catch { throw Failure.writer }
        writer.shouldOptimizeForNetworkUse = true
        let bitrate = max(1_500_000, min(10_000_000, outW * outH * 6))
        let vIn = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: outW, AVVideoHeightKey: outH,
            AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: bitrate, AVVideoProfileLevelKey: AVVideoProfileLevelH264HighAutoLevel],
        ])
        vIn.expectsMediaDataInRealTime = false
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: vIn, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: outW, kCVPixelBufferHeightKey as String: outH,
        ])
        guard writer.canAdd(vIn) else { throw Failure.writer }
        writer.add(vIn)
        var aIn: AVAssetWriterInput?
        if aCtx != nil {
            let i = AVAssetWriterInput(mediaType: .audio, outputSettings: [
                AVFormatIDKey: kAudioFormatMPEG4AAC, AVNumberOfChannelsKey: 2, AVSampleRateKey: 48_000, AVEncoderBitRateKey: 192_000,
            ])
            i.expectsMediaDataInRealTime = false
            if writer.canAdd(i) { writer.add(i); aIn = i }
        }
        guard writer.startWriting() else { throw Failure.writer }
        writer.startSession(atSourceTime: .zero)

        // Where the file's clock starts, so the MP4 begins at zero.
        let startSeconds: Double = f.pointee.start_time != Int64.min ? Double(f.pointee.start_time) / Double(AV_TIME_BASE) : 0
        let duration: Double = f.pointee.duration > 0 ? Double(f.pointee.duration) / Double(AV_TIME_BASE) : 0

        // Deinterlacing graph (built on the first interlaced frame; skipped for progressive video or if it can't be built).
        var graph: UnsafeMutablePointer<AVFilterGraph>? = nil
        var bufSrc: UnsafeMutablePointer<AVFilterContext>? = nil
        var bufSink: UnsafeMutablePointer<AVFilterContext>? = nil
        var graphTried = false
        defer { avfilter_graph_free(&graph) }

        var sws: UnsafeMutablePointer<SwsContext>? = nil
        defer { sws_freeContext(sws) }
        var swr: OpaquePointer? = nil
        defer { swr_free(&swr) }
        var outLayout = AVChannelLayout()
        av_channel_layout_default(&outLayout, 2)
        defer { av_channel_layout_uninit(&outLayout) }

        var pkt = av_packet_alloc()
        defer { av_packet_free(&pkt) }
        var frame = av_frame_alloc()
        defer { av_frame_free(&frame) }
        var filtered = av_frame_alloc()
        defer { av_frame_free(&filtered) }
        guard let p = pkt, let fr = frame, let ff = filtered else { throw Failure.writer }

        var lastVideoTime = -1.0
        var audioSamples: Int64 = 0
        var audioStartSeconds: Double?
        var failed: Failure?

        func wait(_ input: AVAssetWriterInput) {
            var n = 0      // an encoder that takes nothing for a minute has stopped: ended, so the caller hears it failed
            while !input.isReadyForMoreMediaData && writer.status == .writing { usleep(2_000); n += 1; if n > 30_000 { writer.cancelWriting(); return } }
        }

        func writeVideo(_ frm: UnsafeMutablePointer<AVFrame>) {
            var pts = frm.pointee.best_effort_timestamp
            if pts == Int64.min { pts = frm.pointee.pts }
            var t = pts == Int64.min ? lastVideoTime + 1.0 / 30 : Double(pts) * av_q2d(vTB) - startSeconds
            if t <= lastVideoTime { t = lastVideoTime + 0.001 }          // never go back in time
            if t < 0 { t = 0 }
            if t <= lastVideoTime { return }
            guard let pool = adaptor.pixelBufferPool else { failed = .writer; return }
            var pbOut: CVPixelBuffer?
            guard CVPixelBufferPoolCreatePixelBuffer(nil, pool, &pbOut) == kCVReturnSuccess, let pb = pbOut else { failed = .writer; return }
            let fmtIn = AVPixelFormat(rawValue: frm.pointee.format)
            let ctx = sws_getCachedContext(sws, frm.pointee.width, frm.pointee.height, fmtIn,
                                           Int32(outW), Int32(outH), AV_PIX_FMT_BGRA, 4 /* SWS_BICUBIC */, nil, nil, nil)
            guard let ctx else { failed = .decoder; return }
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
            wait(vIn)
            if !adaptor.append(pb, withPresentationTime: CMTime(seconds: t, preferredTimescale: 90_000)) { failed = .writer; return }
            lastVideoTime = t
        }

        func video(_ frm: UnsafeMutablePointer<AVFrame>) {
            let interlaced = (frm.pointee.flags & AV_FRAME_FLAG_INTERLACED) != 0
            if interlaced, !graphTried {
                graphTried = true
                graph = avfilter_graph_alloc()
                let args = "video_size=\(frm.pointee.width)x\(frm.pointee.height):pix_fmt=\(frm.pointee.format):time_base=\(vTB.num)/\(max(vTB.den, 1)):pixel_aspect=\(max(sar.num, 1))/\(max(sar.den, 1))"
                var bw: UnsafeMutablePointer<AVFilterContext>? = nil
                if let g = graph,
                   avfilter_graph_create_filter(&bufSrc, avfilter_get_by_name("buffer"), "in", args, nil, g) >= 0,
                   avfilter_graph_create_filter(&bw, avfilter_get_by_name("bwdif"), "deint", "mode=send_frame:deint=interlaced", nil, g) >= 0,
                   avfilter_graph_create_filter(&bufSink, avfilter_get_by_name("buffersink"), "out", nil, nil, g) >= 0,
                   avfilter_link(bufSrc, 0, bw, 0) >= 0, avfilter_link(bw, 0, bufSink, 0) >= 0,
                   avfilter_graph_config(g, nil) >= 0 {
                } else { avfilter_graph_free(&graph); bufSrc = nil; bufSink = nil }
            }
            guard let src = bufSrc, let sink = bufSink else { writeVideo(frm); return }
            guard av_buffersrc_add_frame(src, frm) >= 0 else { writeVideo(frm); return }
            while av_buffersink_get_frame(sink, ff) >= 0 { writeVideo(ff); av_frame_unref(ff); if failed != nil { return } }
        }

        func audio(_ frm: UnsafeMutablePointer<AVFrame>, _ ac: UnsafeMutablePointer<AVCodecContext>) {
            guard let aIn else { return }
            if swr == nil {
                var s: OpaquePointer? = nil
                guard swr_alloc_set_opts2(&s, &outLayout, AV_SAMPLE_FMT_S16, 48_000, &frm.pointee.ch_layout,
                                          AVSampleFormat(rawValue: frm.pointee.format), frm.pointee.sample_rate, 0, nil) >= 0,
                      swr_init(s) >= 0 else { swr_free(&s); return }
                swr = s
            }
            if audioStartSeconds == nil {
                let pts = frm.pointee.best_effort_timestamp
                audioStartSeconds = max(0, pts == Int64.min ? 0 : Double(pts) * av_q2d(aTB) - startSeconds)
            }
            let maxOut = Int(swr_get_out_samples(swr, frm.pointee.nb_samples))
            guard maxOut > 0 else { return }
            var buf = [UInt8](repeating: 0, count: maxOut * 4)
            let inPlanes = UnsafeRawPointer(frm.pointee.extended_data).assumingMemoryBound(to: UnsafePointer<UInt8>?.self)
            let got: Int32 = buf.withUnsafeMutableBufferPointer { b in
                var out: UnsafeMutablePointer<UInt8>? = b.baseAddress
                return swr_convert(swr, &out, Int32(maxOut), inPlanes, frm.pointee.nb_samples)
            }
            guard got > 0 else { return }
            let bytes = Int(got) * 4
            var asbd = AudioStreamBasicDescription(mSampleRate: 48_000, mFormatID: kAudioFormatLinearPCM,
                                                   mFormatFlags: kLinearPCMFormatFlagIsSignedInteger | kLinearPCMFormatFlagIsPacked,
                                                   mBytesPerPacket: 4, mFramesPerPacket: 1, mBytesPerFrame: 4, mChannelsPerFrame: 2,
                                                   mBitsPerChannel: 16, mReserved: 0)
            var desc: CMAudioFormatDescription?
            guard CMAudioFormatDescriptionCreate(allocator: nil, asbd: &asbd, layoutSize: 0, layout: nil, magicCookieSize: 0, magicCookie: nil,
                                                 extensions: nil, formatDescriptionOut: &desc) == noErr, let desc else { return }
            var block: CMBlockBuffer?
            guard CMBlockBufferCreateWithMemoryBlock(allocator: nil, memoryBlock: nil, blockLength: bytes, blockAllocator: nil, customBlockSource: nil,
                                                     offsetToData: 0, dataLength: bytes, flags: 0, blockBufferOut: &block) == noErr, let block else { return }
            guard bytes > 0, buf.count >= bytes else { return }
            buf.withUnsafeBytes { raw in guard let base = raw.baseAddress else { return }; _ = CMBlockBufferReplaceDataBytes(with: base, blockBuffer: block, offsetIntoDestination: 0, dataLength: bytes) }
            let at = CMTimeAdd(CMTime(seconds: audioStartSeconds ?? 0, preferredTimescale: 48_000), CMTime(value: audioSamples, timescale: 48_000))
            var sample: CMSampleBuffer?
            guard CMAudioSampleBufferCreateReadyWithPacketDescriptions(allocator: nil, dataBuffer: block, formatDescription: desc, sampleCount: CMItemCount(got),
                                                                        presentationTimeStamp: at, packetDescriptions: nil, sampleBufferOut: &sample) == noErr,
                  let sample else { return }
            wait(aIn)
            if aIn.append(sample) { audioSamples += Int64(got) }
        }

        func drain(_ ctx: UnsafeMutablePointer<AVCodecContext>, isVideo: Bool) {
            while avcodec_receive_frame(ctx, fr) >= 0 {
                if isVideo { video(fr) } else { audio(fr, ctx) }
                av_frame_unref(fr)
                if failed != nil { return }
            }
        }

        var lastReport = 0.0
        while av_read_frame(f, p) >= 0 {
            defer { av_packet_unref(p) }
            if cancelled() { failed = .cancelled; break }
            if p.pointee.stream_index == vIndex {
                if avcodec_send_packet(vc, p) >= 0 { drain(vc, isVideo: true) }
                if duration > 0, p.pointee.pts != Int64.min {
                    let done = min(0.99, max(0, (Double(p.pointee.pts) * av_q2d(vTB) - startSeconds) / duration))
                    if done - lastReport >= 0.01 { lastReport = done; progress(done) }
                }
            } else if p.pointee.stream_index == aIndex, let ac = aCtx {
                if avcodec_send_packet(ac, p) >= 0 { drain(ac, isVideo: false) }
            }
            if failed != nil { break }
        }
        if failed == nil {
            // Flush what the decoders are still holding.
            avcodec_send_packet(vc, nil); drain(vc, isVideo: true)
            if let src = bufSrc, let sink = bufSink {
                av_buffersrc_add_frame(src, nil)
                while av_buffersink_get_frame(sink, ff) >= 0 { writeVideo(ff); av_frame_unref(ff) }
            }
            if let ac = aCtx { avcodec_send_packet(ac, nil); drain(ac, isVideo: false) }
        }
        vIn.markAsFinished(); aIn?.markAsFinished()
        if let failed {
            writer.cancelWriting(); try? FileManager.default.removeItem(at: dst); throw failed
        }
        guard lastVideoTime >= 0 else { writer.cancelWriting(); throw Failure.decoder }
        let done = DispatchSemaphore(value: 0)
        writer.finishWriting { done.signal() }
        if done.wait(timeout: .now() + 120) == .timedOut { writer.cancelWriting() }
        guard writer.status == .completed else { try? FileManager.default.removeItem(at: dst); throw Failure.writer }
        progress(1)
    }
}

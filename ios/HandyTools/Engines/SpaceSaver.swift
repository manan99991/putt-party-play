import AVFoundation
import Foundation
import ImageIO
import Photos
import UniformTypeIdentifiers
import VideoToolbox

/// A smaller photo with everything the big one carried: its details (date, place, camera), HDR, depth and the cut-outs of a portrait.
/// What can't be carried over means no copy at all, so an original is never offered for deletion while something of it would be lost.
enum HeicCopy {
    /// The pictures a photo can carry beside the one you see.
    static let extras: [CFString] = [kCGImageAuxiliaryDataTypeHDRGainMap, kCGImageAuxiliaryDataTypeISOGainMap, kCGImageAuxiliaryDataTypeDisparity, kCGImageAuxiliaryDataTypeDepth,
                                     kCGImageAuxiliaryDataTypePortraitEffectsMatte, kCGImageAuxiliaryDataTypeSemanticSegmentationSkinMatte, kCGImageAuxiliaryDataTypeSemanticSegmentationHairMatte,
                                     kCGImageAuxiliaryDataTypeSemanticSegmentationTeethMatte, kCGImageAuxiliaryDataTypeSemanticSegmentationGlassesMatte, kCGImageAuxiliaryDataTypeSemanticSegmentationSkyMatte]
    static func carried(_ s: CGImageSource) -> [CFString] { extras.filter { CGImageSourceCopyAuxiliaryDataInfoAtIndex(s, 0, $0) != nil } }

    /// False when it couldn't be written, or something the original had isn't in it.
    static func write(_ data: Data, to out: URL, quality: Double = 0.85) -> Bool {
        guard let src = CGImageSourceCreateWithData(data as CFData, nil), CGImageSourceGetCount(src) == 1,
              let dst = CGImageDestinationCreateWithURL(out as CFURL, UTType.heic.identifier as CFString, 1, nil) else { return false }
        let had = carried(src)
        CGImageDestinationAddImageFromSource(dst, src, 0, [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary)
        for t in had { if let d = CGImageSourceCopyAuxiliaryDataInfoAtIndex(src, 0, t) { CGImageDestinationAddAuxiliaryDataInfo(dst, t, d) } }
        guard CGImageDestinationFinalize(dst), let back = CGImageSourceCreateWithURL(out as CFURL, nil), Set(had.map { $0 as String }).isSubset(of: Set(carried(back).map { $0 as String })) else {
            try? FileManager.default.removeItem(at: out); return false
        }
        return true
    }
}

/// The new copy takes the original's place in Photos: date, place, favourite, file name and every album it was in.
enum PhotoPlace {
    struct Copy { let file: URL; let original: PHAsset?; let video: Bool }

    /// What lives beside the picture in Photos, or can still be undone: a copy would lose it. (HDR and depth are inside the file, and HeicCopy carries them.)
    static func special(_ a: PHAsset) -> Bool { !a.mediaSubtypes.isDisjoint(with: [.photoLive, .videoHighFrameRate, .videoCinematic, .spatialMedia]) || a.hasAdjustments || a.representsBurst }

    /// The new items' ids, in order; nil when Photos took none of them.
    static func put(_ copies: [Copy]) async -> [String]? {
        // Albums are looked up first: only the person's own, and only ones that take new photos.
        nonisolated(unsafe) let albums = copies.map { c in c.original.map(Shrinker.albums) ?? [] }
        nonisolated(unsafe) var ids: [String] = []
        do {
            try await PHPhotoLibrary.shared().performChanges {
                var into: [String: (PHAssetCollection, [PHObjectPlaceholder])] = [:]
                for (c, mine) in zip(copies, albums) {
                    let r = PHAssetCreationRequest.forAsset(), o = PHAssetResourceCreationOptions()
                    if let a = c.original, let name = PHAssetResource.assetResources(for: a).first(where: { [.photo, .video].contains($0.type) })?.originalFilename {
                        o.originalFilename = (name as NSString).deletingPathExtension + "." + c.file.pathExtension
                    }
                    r.addResource(with: c.video ? .video : .photo, fileURL: c.file, options: o)
                    r.creationDate = c.original?.creationDate; r.location = c.original?.location; r.isFavorite = c.original?.isFavorite ?? false
                    guard let p = r.placeholderForCreatedAsset else { continue }
                    ids.append(p.localIdentifier)
                    for a in mine { into[a.localIdentifier, default: (a, [])].1.append(p) }
                }
                for (album, new) in into.values { PHAssetCollectionChangeRequest(for: album)?.addAssets(new as NSArray) }
            }
            return ids
        } catch { return nil }
    }
}

/// How much smaller a video is made.
enum VideoStrength: String, CaseIterable, Identifiable, Sendable { case same, smaller, smallest
    var id: String { rawValue }
    var title: String { ["Same picture", "Smaller", "Smallest"][Self.allCases.firstIndex(of: self)!] }
    var line: String { ["Same size, colours and smoothness.", "Same size, a touch softer up close.", "Full HD at most. Best for sharing."][Self.allCases.firstIndex(of: self)!] }
    /// The share of the original's data kept. H.264 needs about twice the data of HEVC for the same picture.
    func share(hevc: Bool) -> Double { switch self { case .same: return hevc ? 0.62 : 0.5; case .smaller: return hevc ? 0.45 : 0.35; case .smallest: return hevc ? 0.28 : 0.2 } }
    var longest: CGFloat? { self == .smallest ? 1920 : nil }
    /// The worst frame must match the original at least this well (dB), or the video is left alone.
    var floor: Double { self == .same ? 34 : Reclaim.videoFloorDB }
}

/// A video written again in HEVC: same frame size (unless "Smallest"), every frame at its own moment, HDR as HDR, the sound copied as it is,
/// its date and place kept. (24 Dec: it was written as H.264, which turned HDR into ordinary colour.)
enum SmallerVideo {
    struct Facts { var size = CGSize.zero, bps = 0.0, fps = 30.0, hevc = false, hdr = false, dolby = false, seconds = 0.0 }
    static func facts(_ a: AVAsset) async -> Facts? {
        guard let t = try? await a.loadTracks(withMediaType: .video).first, let n = try? await t.load(.naturalSize), let f = try? await t.load(.formatDescriptions).first else { return nil }
        let transfer = CMFormatDescriptionGetExtension(f, extensionKey: kCMFormatDescriptionExtension_TransferFunction) as? String
        let hdr = transfer == kCMFormatDescriptionTransferFunction_ITU_R_2100_HLG as String || transfer == kCMFormatDescriptionTransferFunction_SMPTE_ST_2084_PQ as String
        let atoms = CMFormatDescriptionGetExtension(f, extensionKey: kCMFormatDescriptionExtension_SampleDescriptionExtensionAtoms) as? [String: Any]
        return Facts(size: n, bps: Double((try? await t.load(.estimatedDataRate)) ?? 0), fps: Double((try? await t.load(.nominalFrameRate)) ?? 30), hevc: SmartVideos.isHEVC(CMFormatDescriptionGetMediaSubType(f)),
                     hdr: hdr, dolby: atoms?.keys.contains { $0 == "dvcC" || $0 == "dvvC" } ?? false, seconds: (try? await a.load(.duration).seconds) ?? 0)
    }

    /// Why the last copy wasn't made, for the tests' report.
    nonisolated(unsafe) static var why = ""
    /// How the last copy's sound was made: "as it was", or "AAC" when the original's couldn't be copied as it was.
    nonisolated(unsafe) static var sound = ""
    /// The sound copied as it is with the file's own tags; if the writer refuses that, without the tags; then the sound written again as
    /// high-quality AAC. 24 Dec: a film with sound got no copy at all.
    static func make(_ url: URL, _ how: VideoStrength, progress: ((Double) -> Void)? = nil) async -> URL? {
        var all: [String] = []
        for (tags, asIs) in [(true, true), (false, true), (false, false)] {
            if Task.isCancelled { return nil }
            if let u = await once(url, how, tags: tags, asIs: asIs, progress: progress) { sound = asIs ? "as it was" : "AAC"; why = all.joined(separator: "; "); return u }
            all.append("\(tags ? "tags" : "no tags") \(asIs ? "as is" : "AAC"): \(why)")
            if ["facts", "tracks", "colour check"].contains(why) { break }   // a second way of writing the sound won't change these
        }
        why = all.joined(separator: "; "); return nil
    }
    private static func once(_ url: URL, _ how: VideoStrength, tags: Bool, asIs: Bool, progress: ((Double) -> Void)?) async -> URL? {
        why = ""
        let asset = AVURLAsset(url: url)
        guard let f = await facts(asset), f.seconds > 0, f.bps > 0, let vt = try? await asset.loadTracks(withMediaType: .video).first, let desc = try? await vt.load(.formatDescriptions).first,
              let turn = try? await vt.load(.preferredTransform) else { why = "facts"; return nil }
        // A second picture or sound track (spatial sound, another language) wouldn't be in the copy: then there is none.
        guard let pictures = try? await asset.loadTracks(withMediaType: .video), pictures.count == 1, let sounds = try? await asset.loadTracks(withMediaType: .audio), sounds.count <= 1 else { why = "tracks"; return nil }
        let at = sounds.first, heard = try? await at?.load(.formatDescriptions).first, about = (try? await asset.load(.metadata)) ?? []
        let k = how.longest.map { min(1, $0 / max(f.size.width, f.size.height, 1)) } ?? 1
        let w = max(2, Int(f.size.width * k / 2) * 2), h = max(2, Int(f.size.height * k / 2) * 2)
        let out = VideoEngine.tempURL("mov")
        guard let reader = try? Guarded.reader(asset: asset), let writer = try? AVAssetWriter(outputURL: out, fileType: .mov) else { why = "reader or writer"; return nil }
        if tags { writer.metadata = about }

        let vo = AVAssetReaderTrackOutput(track: vt, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: f.hdr ? kCVPixelFormatType_420YpCbCr10BiPlanarVideoRange : kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange,
                                                                      kCVPixelBufferWidthKey as String: w, kCVPixelBufferHeightKey as String: h])
        vo.alwaysCopiesSampleData = false
        guard reader.canAdd(vo) else { why = "picture reader"; return nil }
        reader.add(vo)
        var set: [String: Any] = [AVVideoCodecKey: AVVideoCodecType.hevc, AVVideoWidthKey: w, AVVideoHeightKey: h,
                                  AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: max(300_000, Int(f.bps * how.share(hevc: f.hevc))),
                                                                    AVVideoProfileLevelKey: (f.hdr ? kVTProfileLevel_HEVC_Main10_AutoLevel : kVTProfileLevel_HEVC_Main_AutoLevel) as String,
                                                                    AVVideoExpectedSourceFrameRateKey: max(1, Int(f.fps.rounded()))] as [String: Any]]
        if let p = CMFormatDescriptionGetExtension(desc, extensionKey: kCMFormatDescriptionExtension_ColorPrimaries) as? String,
           let t = CMFormatDescriptionGetExtension(desc, extensionKey: kCMFormatDescriptionExtension_TransferFunction) as? String,
           let m = CMFormatDescriptionGetExtension(desc, extensionKey: kCMFormatDescriptionExtension_YCbCrMatrix) as? String {
            set[AVVideoColorPropertiesKey] = [AVVideoColorPrimariesKey: p, AVVideoTransferFunctionKey: t, AVVideoYCbCrMatrixKey: m]
        }
        guard writer.canApply(outputSettings: set, forMediaType: .video) else { why = "picture settings"; return nil }
        let vi = AVAssetWriterInput(mediaType: .video, outputSettings: set)
        vi.expectsMediaDataInRealTime = false; vi.transform = turn
        guard writer.canAdd(vi) else { why = "picture writer"; return nil }
        writer.add(vi)
        var pairs: [(AVAssetReaderTrackOutput, AVAssetWriterInput, String)] = [(vo, vi, "v")]
        if let at {
            let asbd = heard.flatMap { CMAudioFormatDescriptionGetStreamBasicDescription($0)?.pointee }, ch = max(1, min(2, Int(asbd?.mChannelsPerFrame ?? 2))), rate = (asbd?.mSampleRate ?? 0) > 0 ? asbd!.mSampleRate : 44_100
            let o = AVAssetReaderTrackOutput(track: at, outputSettings: asIs ? nil : [AVFormatIDKey: kAudioFormatLinearPCM])
            let i = asIs ? AVAssetWriterInput(mediaType: .audio, outputSettings: nil, sourceFormatHint: heard)
                         : AVAssetWriterInput(mediaType: .audio, outputSettings: [AVFormatIDKey: kAudioFormatMPEG4AAC, AVNumberOfChannelsKey: ch, AVSampleRateKey: min(48_000, rate), AVEncoderBitRateKey: ch == 1 ? 128_000 : 256_000])
            i.expectsMediaDataInRealTime = false
            guard reader.canAdd(o), writer.canAdd(i) else { why = "sound \(reader.canAdd(o)) \(writer.canAdd(i))"; return nil }   // never a copy without its sound
            reader.add(o); writer.add(i); pairs.append((o, i, "a"))
        }
        guard reader.startReading(), writer.startWriting() else { why = "start: \(reader.error?.localizedDescription ?? "") \(writer.error.map { "\($0)" } ?? "")"; return nil }
        writer.startSession(atSourceTime: .zero)

        nonisolated(unsafe) let lanes = pairs, r = reader, wr = writer
        nonisolated(unsafe) let tell = progress
        let ok = await Deadline.moving(for: .export) { beat -> Bool in
            await withCheckedContinuation { (c: CheckedContinuation<Void, Never>) in
                let all = DispatchGroup()
                for (o, i, name) in lanes {
                    all.enter()
                    i.requestMediaDataWhenReady(on: DispatchQueue(label: "tenzy.save.\(name)")) {
                        while i.isReadyForMoreMediaData {
                            guard wr.status == .writing, r.status == .reading, let s = o.copyNextSampleBuffer(), i.append(s) else { i.markAsFinished(); all.leave(); break }
                            beat.mark()
                            if name == "v" { tell?(min(0.99, CMSampleBufferGetPresentationTimeStamp(s).seconds / f.seconds)) }
                        }
                    }
                }
                all.notify(queue: .global(qos: .userInitiated)) { if wr.status == .writing { wr.finishWriting { c.resume() } } else { c.resume() } }
            }
            return wr.status == .completed && r.status == .completed
        } ?? false
        guard ok, !Task.isCancelled else {
            why = "writing: \(writer.status.rawValue) \(writer.error.map { "\($0)" } ?? "") reader \(reader.status.rawValue) \(reader.error.map { "\($0)" } ?? "")"
            reader.cancelReading(); if writer.status == .writing { writer.cancelWriting() }
            try? FileManager.default.removeItem(at: out); return nil
        }
        // HDR must still be HDR, and Dolby Vision still Dolby Vision, or there is no copy.
        guard let now = await facts(AVURLAsset(url: out)), now.hdr == f.hdr, now.dolby || !f.dolby else { why = "colour check"; try? FileManager.default.removeItem(at: out); return nil }
        progress?(1); return out
    }
}

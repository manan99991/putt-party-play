import XCTest
import AVFoundation
import ImageIO
import Photos
import UniformTypeIdentifiers
@testable import HandyTools

/// What a shrunk photo must not lose before the original is offered for deletion: a Live Photo's motion, HDR, depth, its albums, its date.
/// Real files in the simulator's own photo library. (24 Dec)
final class ShrinkKeepsTests: XCTestCase {
    // MARK: Making the originals

    /// A photo-like picture, big as a JPEG and much smaller as HEIC.
    static func picture(_ seed: UInt64, _ w: Int = 3000, _ h: Int = 2000) -> CGImage {
        var s = seed &* 2862933555777941757 &+ 3037000493, px = [UInt8](repeating: 255, count: w * h * 4)
        for y in 0..<h { for x in 0..<w {
            s = s &* 6364136223846793005 &+ 1442695040888963407
            let n = Int(s >> 60) - 8, i = (y * w + x) * 4
            px[i] = UInt8(max(0, min(255, 40 + 180 * x / w + n))); px[i + 1] = UInt8(max(0, min(255, 60 + 150 * y / h + n))); px[i + 2] = UInt8(max(0, min(255, 200 - 120 * x / w + n)))
        } }
        let c = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
        return c.makeImage()!
    }
    static let hdr = kCGImageAuxiliaryDataTypeHDRGainMap, depth = kCGImageAuxiliaryDataTypeDisparity
    static func aux(_ format: OSType, _ bytes: Int, _ w: Int = 400, _ h: Int = 300) -> CFDictionary {
        var d = Data(count: w * h * bytes); for i in 0..<d.count { d[i] = UInt8(bytes == 1 ? i % 200 : i % 2 == 0 ? i % 251 : 0x38) }
        return [kCGImageAuxiliaryDataInfoData: d, kCGImageAuxiliaryDataInfoDataDescription: [kCGImagePropertyWidth: w, kCGImagePropertyHeight: h, kCGImagePropertyBytesPerRow: w * bytes, kCGImagePropertyPixelFormat: format] as [CFString: Any],
                kCGImageAuxiliaryDataInfoMetadata: CGImageMetadataCreateMutable()] as CFDictionary
    }
    /// With the HDR map and the depth when this machine can write both, else whichever one it can; the test says which.
    static func richest(_ cg: CGImage) -> Data {
        for (h, d) in [(true, true), (true, false), (false, true)] { let x = jpeg(cg, hdrMap: h, depthMap: d); if !x.isEmpty { return x } }
        return Data()
    }
    static func jpeg(_ cg: CGImage, extras: Bool = false, live: String? = nil, hdrMap: Bool? = nil, depthMap: Bool? = nil) -> Data {
        let out = NSMutableData(), dst = CGImageDestinationCreateWithData(out, UTType.jpeg.identifier as CFString, 1, nil)!
        var p: [CFString: Any] = [kCGImageDestinationLossyCompressionQuality: 1.0, kCGImagePropertyExifDictionary: [kCGImagePropertyExifDateTimeOriginal: "2021:07:04 10:20:30"]]
        if let live { p[kCGImagePropertyMakerAppleDictionary] = ["17": live] }
        CGImageDestinationAddImage(dst, cg, p as CFDictionary)
        if hdrMap ?? extras { CGImageDestinationAddAuxiliaryDataInfo(dst, hdr, aux(kCVPixelFormatType_OneComponent8, 1)) }
        if depthMap ?? extras { CGImageDestinationAddAuxiliaryDataInfo(dst, depth, aux(kCVPixelFormatType_DisparityFloat16, 2)) }
        guard CGImageDestinationFinalize(dst) else { print("DIAG|shrink this machine can't write hdr \(hdrMap ?? extras) depth \(depthMap ?? extras) into a JPEG"); return Data() }
        return out as Data
    }
    static func has(_ d: Data, _ type: CFString) -> Bool { CGImageSourceCreateWithData(d as CFData, nil).flatMap { CGImageSourceCopyAuxiliaryDataInfoAtIndex($0, 0, type) } != nil }

    /// The two-second clip beside a Live Photo's still, with the same name written in it.
    static func clip(_ id: String) async throws -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("live-\(UUID().uuidString).mov")
        let w = try AVAssetWriter(outputURL: u, fileType: .mov), m = AVMutableMetadataItem()
        m.keySpace = .quickTimeMetadata; m.key = "com.apple.quicktime.content.identifier" as NSString; m.value = id as NSString; m.dataType = kCMMetadataBaseDataType_UTF8 as String; w.metadata = [m]
        let v = AVAssetWriterInput(mediaType: .video, outputSettings: [AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: 600, AVVideoHeightKey: 400])
        let a = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: v, sourcePixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey as String: 600, kCVPixelBufferHeightKey as String: 400])
        let spec: [String: Any] = [kCMMetadataFormatDescriptionMetadataSpecificationKey_Identifier as String: "mdta/com.apple.quicktime.still-image-time", kCMMetadataFormatDescriptionMetadataSpecificationKey_DataType as String: "com.apple.metadata.datatype.int8"]
        var f: CMFormatDescription?; CMMetadataFormatDescriptionCreateWithMetadataSpecifications(allocator: nil, metadataType: kCMMetadataFormatType_Boxed, metadataSpecifications: [spec] as CFArray, formatDescriptionOut: &f)
        let ti = AVAssetWriterInput(mediaType: .metadata, outputSettings: nil, sourceFormatHint: f), ta = AVAssetWriterInputMetadataAdaptor(assetWriterInput: ti)
        w.add(v); w.add(ti); XCTAssertTrue(w.startWriting()); w.startSession(atSourceTime: .zero)
        let still = AVMutableMetadataItem(); still.keySpace = .quickTimeMetadata; still.key = "com.apple.quicktime.still-image-time" as NSString; still.value = 0 as NSNumber; still.dataType = "com.apple.metadata.datatype.int8"
        ta.append(AVTimedMetadataGroup(items: [still], timeRange: CMTimeRange(start: CMTime(value: 30, timescale: 30), duration: CMTime(value: 1, timescale: 30)))); ti.markAsFinished()
        for i in 0..<60 {
            while !v.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 5_000_000) }
            var b: CVPixelBuffer?; CVPixelBufferCreate(nil, 600, 400, kCVPixelFormatType_32BGRA, nil, &b)
            CVPixelBufferLockBaseAddress(b!, []); memset(CVPixelBufferGetBaseAddress(b!), Int32(60 + i * 2), CVPixelBufferGetDataSize(b!)); CVPixelBufferUnlockBaseAddress(b!, [])
            a.append(b!, withPresentationTime: CMTime(value: Int64(i), timescale: 30))
        }
        v.markAsFinished(); await w.finishWriting(); XCTAssertEqual(w.status, .completed); return u
    }

    /// Into the library, and into an album when asked.
    static func add(_ d: Data, clip: URL? = nil, album: String? = nil) async throws -> PHAsset {
        guard await PHPhotoLibrary.requestAuthorization(for: .readWrite) == .authorized else { throw XCTSkip("no photo library here") }
        var id: String?
        try await PHPhotoLibrary.shared().performChanges {
            let r = PHAssetCreationRequest.forAsset(); r.addResource(with: .photo, data: d, options: nil)
            if let clip { r.addResource(with: .pairedVideo, fileURL: clip, options: nil) }
            id = r.placeholderForCreatedAsset?.localIdentifier
            if let album, let p = r.placeholderForCreatedAsset { PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: album).addAssets([p] as NSArray) }
        }
        return try XCTUnwrap(PHAsset.fetchAssets(withLocalIdentifiers: [XCTUnwrap(id)], options: nil).firstObject)
    }
    static func albums(_ a: PHAsset) -> [String] {
        var out: [String] = []; PHAssetCollection.fetchAssetCollectionsContaining(a, with: .album, options: nil).enumerateObjects { c, _, _ in out.append(c.localizedTitle ?? "") }; return out
    }

    // MARK: What must hold

    func testAShrunkPhotoKeepsItsHDRAndDepth() async throws {
        let d = Self.richest(Self.picture(1))
        print("DIAG|shrink original \(d.count) bytes, hdr \(Self.has(d, Self.hdr)), depth \(Self.has(d, Self.depth))")
        try XCTSkipUnless(!d.isEmpty && (Self.has(d, Self.hdr) || Self.has(d, Self.depth)), "this Mac can't write HDR or depth into a JPEG")
        let a = try await Self.add(d), fresh = await PhotoFetch.data(a)?.0, got = try XCTUnwrap(fresh)
        print("DIAG|shrink from the library: hdr \(Self.has(got, Self.hdr)), depth \(Self.has(got, Self.depth))")
        guard let m = await Shrinker.photo(Shrinker.Candidate(asset: a, bytes: d.count)) else { print("DIAG|shrink left alone"); return }   // leaving it as it is loses nothing
        let made = try Data(contentsOf: m.file)
        print("DIAG|shrink made \(m.before) -> \(m.after), hdr \(Self.has(made, Self.hdr)), depth \(Self.has(made, Self.depth))")
        XCTAssertEqual(Self.has(made, Self.hdr), Self.has(got, Self.hdr), "the HDR is gone")
        XCTAssertEqual(Self.has(made, Self.depth), Self.has(got, Self.depth), "the depth of a portrait is gone")
    }
    func testALivePhotoIsNeverOfferedAsAStill() async throws {
        let id = UUID().uuidString, clip = try await Self.clip(id), a = try await Self.add(Self.jpeg(Self.picture(2), live: id), clip: clip)
        print("DIAG|shrink live \(a.mediaSubtypes.contains(.photoLive)), kinds \(PHAssetResource.assetResources(for: a).map(\.type.rawValue))")
        try XCTSkipUnless(a.mediaSubtypes.contains(.photoLive), "the simulator didn't take it as a Live Photo")
        let offered = Shrinker.candidates(.photos).contains { $0.id == a.localIdentifier }
        guard offered, let m = await Shrinker.photo(Shrinker.Candidate(asset: a, bytes: Shrinker.bytes(a))) else { return }
        XCTFail("a Live Photo is offered as a still (\(m.before) -> \(m.after)): its motion would be deleted with the original")
    }
    /// iPhone asks before it deletes, and nobody answers here: what counts is where the new copy went.
    func testTheSmallerCopyStaysInItsAlbums() async throws {
        let name = "Lake \(Int.random(in: 1000...9999))", a = try await Self.add(Self.jpeg(Self.picture(3)), album: name)
        XCTAssertEqual(Self.albums(a), [name])
        let shrunk = await Shrinker.photo(Shrinker.Candidate(asset: a, bytes: Shrinker.bytes(a))), m = try XCTUnwrap(shrunk, "nothing was made")
        let before = PHAsset.fetchAssets(with: .image, options: nil).count, started = Date()
        Task { @MainActor in _ = await Shrinker.keep([m]) }
        var new: PHAsset?
        for _ in 0..<60 {
            try await Task.sleep(nanoseconds: 500_000_000)
            guard PHAsset.fetchAssets(with: .image, options: nil).count > before else { continue }
            PHAsset.fetchAssets(with: .image, options: nil).enumerateObjects { x, _, _ in if x.localIdentifier != a.localIdentifier, x.pixelWidth == 3000, Shrinker.uti(x) == UTType.heic.identifier { new = x } }
            if new != nil { break }
        }
        let copy = try XCTUnwrap(new, "the smaller copy never reached Photos (\(Int(Date().timeIntervalSince(started))) s)")
        print("DIAG|shrink the copy is in albums \(Self.albums(copy)), the original in \(Self.albums(a)); date \(String(describing: copy.creationDate)) against \(String(describing: a.creationDate))")
        XCTAssertEqual(Self.albums(copy), [name], "the smaller copy left its album")
        XCTAssertEqual(copy.creationDate, a.creationDate)
    }
}

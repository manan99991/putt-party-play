import SwiftUI
import PhotosUI

// The limits themselves (Deadline, LiveBar, OffPool, ExportGuard) are in Shared/Deadline.swift, for the Share sheet too.

extension PhotosPickerItem {
    static let photoFailed = "That photo didn't open. If it's in iCloud, check your connection and try again."
    static let videoFailed = "That video didn't open. If it's in iCloud, check your connection and try again."

    /// A picked photo's bytes — or nil, with a plain-words notice, if it can't be opened in time (a photo that
    /// is still coming down from iCloud, say). Never leaves a tool spinning.
    func loadData(seconds: Double = 90) async -> Data? {
        let item = self
        let r = await Deadline.run(seconds) { try? await item.loadTransferable(type: Data.self) }
        if let inner = r {
            // 21 Dec: only "too slow" was explained; a photo that can't be loaded at all (in iCloud with no connection) just did nothing.
            if inner == nil, !Task.isCancelled { await MainActor.run { CopyToast.shared.notice(L(Self.photoFailed), icon: "exclamationmark.icloud") } }
            return inner
        }
        await MainActor.run { CopyToast.shared.notice(L("That photo is taking too long to open. It may still be downloading from iCloud — try again in a moment."), icon: "icloud.and.arrow.down") }
        return nil
    }

    /// A picked video copied into a temp file, with the same promise. (Tools that show a percentage use
    /// `MovieImport.load`, which reports real progress and can be stopped.)
    func loadMovie(seconds: Double = 300) async -> MovieImport? {
        let item = self
        let r = await Deadline.run(seconds) { try? await item.loadTransferable(type: MovieImport.self) }
        if let inner = r {
            if inner == nil, !Task.isCancelled { await MainActor.run { CopyToast.shared.notice(L(Self.videoFailed), icon: "exclamationmark.icloud") } }
            return inner
        }
        await MainActor.run { CopyToast.shared.notice(L("That video is taking too long to open. It may still be downloading from iCloud — try again in a moment."), icon: "icloud.and.arrow.down") }
        return nil
    }
}

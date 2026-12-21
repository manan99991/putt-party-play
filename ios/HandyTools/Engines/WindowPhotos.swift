import Foundation
import Photos

/// "Today's" photos and videos for every autorun and helper: taken in the window, or saved to this phone in it.
///
/// A receipt or a clip you download today keeps the date it was made (a 2019 template, last month's video), so the date
/// taken alone misses it. The date it last changed finds it, but also finds any old photo you favourited or cropped today.
/// So the change date only gathers the candidates, and the date the item was added to the library decides.
enum WindowPhotos {
    static func fetch(_ type: PHAssetMediaType, in window: DateInterval) -> [PHAsset] {
        let o = PHFetchOptions()
        let s = window.start as NSDate, e = window.end as NSDate
        // Changed at any time since the window opened: something saved in it may have been edited after it closed.
        o.predicate = NSPredicate(format: "(creationDate >= %@ AND creationDate <= %@) OR modificationDate >= %@", s, e, s)
        var out: [PHAsset] = []
        PHAsset.fetchAssets(with: type, options: o).enumerateObjects { a, _, _ in
            if belongs(taken: a.creationDate, added: a.addedDate, changed: a.modificationDate,
                       touched: a.isFavorite || a.hasAdjustments, in: window) { out.append(a) }
        }
        // In the order they were taken: pages shot one after another become one document (SmartPapers).
        return out.sorted { ($0.creationDate ?? .distantFuture) < ($1.creationDate ?? .distantFuture) }
    }

    /// `touched`: favourited or edited, which moves the change date without the item being new.
    static func belongs(taken: Date?, added: Date?, changed: Date?, touched: Bool, in window: DateInterval) -> Bool {
        if let taken, window.contains(taken) { return true }
        if let added { return window.contains(added) }
        // Photos didn't say when it was added: trust the change date only when nothing else explains it.
        guard let changed, !touched else { return false }
        return window.contains(changed)
    }
}

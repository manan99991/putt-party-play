import Foundation

/// "Try these right now" on Home (Manan, 4 Dec): three real jobs, each with its picture, that change every day so Home
/// keeps showing people what Tenzy can do. Today's three come from this list by the date, so everyone sees a steady set
/// for the day and a new one tomorrow. Contextual cards (For you) still come first when there is one.
enum HomeStarters {
    struct Starter: Identifiable, Equatable {
        let id: String       // the tool it opens
        let title: String
        let line: String
        let icon: String
        let art: String      // the picture on the right
        let badge: String    // the small sign on the picture
        let hex: UInt32
    }

    static let pool: [Starter] = [
        Starter(id: "cleaner", title: "Free up phone space", line: "Find big videos, copies and old screenshots", icon: "sparkles", art: "iphone", badge: "trash.fill", hex: 0x10B981),
        Starter(id: "scan", title: "Scan papers into a PDF", line: "Receipts, forms and letters, sharp and searchable", icon: "doc.viewfinder", art: "doc.text.fill", badge: "magnifyingglass", hex: 0x3B82F6),
        Starter(id: "gpsdash", title: "Never lose your car", line: "Save where you parked, walk straight back", icon: "car.fill", art: "car.side.fill", badge: "mappin.circle.fill", hex: 0xF97316),
        Starter(id: "shrinkvideos", title: "Shrink big videos", line: "Smaller files that still look sharp", icon: "film", art: "video.fill", badge: "arrow.down.circle.fill", hex: 0xEC4899),
        Starter(id: "voicenotes", title: "Turn talk into notes", line: "Speak freely, get clean notes and to-dos", icon: "mic.fill", art: "waveform", badge: "list.bullet.circle.fill", hex: 0x8B5CF6),
        Starter(id: "studio", title: "Fix a photo in seconds", line: "Brighten, straighten and clean it up", icon: "wand.and.stars", art: "photo.fill", badge: "sparkles", hex: 0xF59E0B),
        Starter(id: "post", title: "Make a social video", line: "Ready for Instagram, TikTok and more", icon: "play.rectangle.fill", art: "iphone.gen3", badge: "heart.circle.fill", hex: 0xE1306C),
        Starter(id: "collage", title: "Turn photos into a collage", line: "Pick a few, get one clean picture", icon: "square.grid.2x2.fill", art: "photo.stack.fill", badge: "heart.circle.fill", hex: 0x6366F1),
        Starter(id: "translate", title: "Read any language", line: "Point at a sign or menu, read it in yours", icon: "character.bubble.fill", art: "globe", badge: "text.bubble.fill", hex: 0x06B6D4),
        Starter(id: "pdfsign", title: "Sign a PDF", line: "Sign, date and send it back in a minute", icon: "signature", art: "doc.fill", badge: "checkmark.circle.fill", hex: 0xA855F7),
        Starter(id: "shield", title: "Is this message a scam?", line: "Paste a text or link, know if it's safe", icon: "shield.lefthalf.filled", art: "message.fill", badge: "exclamationmark.shield.fill", hex: 0xEF4444),
        Starter(id: "memory", title: "Find any photo", line: "Describe it: \u{201C}dog on the beach\u{201D}", icon: "magnifyingglass", art: "photo.on.rectangle", badge: "sparkle.magnifyingglass", hex: 0x14B8A6),
        Starter(id: "identify", title: "What is this?", line: "Point at a plant, bug or thing to find out", icon: "viewfinder", art: "leaf.fill", badge: "questionmark.circle.fill", hex: 0x22C55E),
        Starter(id: "sticker", title: "Make a sticker from a photo", line: "Cut out anyone, send it anywhere", icon: "scissors", art: "person.crop.circle.fill", badge: "sparkles", hex: 0xF97316),
        Starter(id: "meme", title: "Make a meme in seconds", line: "Your photo plus a punchline, ready to share", icon: "face.smiling.inverse", art: "photo.fill", badge: "text.bubble.fill", hex: 0xEAB308),
        Starter(id: "contacts", title: "Back up your contacts", line: "One file with everyone, kept safe", icon: "person.2.fill", art: "person.crop.rectangle.stack.fill", badge: "checkmark.shield.fill", hex: 0x0EA5E9),
    ]

    /// Today's [count] starters: a different window of the list each day, skipping tools [skip] already shows.
    static func today(_ date: Date = Date(), count: Int = 3, skip: Set<String> = [], known: (String) -> Bool = { _ in true },
                      calendar: Calendar = .current) -> [Starter] {
        let list = pool.filter { known($0.id) && !skip.contains($0.id) }
        guard !list.isEmpty else { return [] }
        // The calendar day number, counted from the date's own year/month/day so the picks stay the same all day in
        // every time zone (5 Dec: ordinality(of:in: .era) flipped at UTC midnight on a Central-time Mac).
        let ymd = calendar.dateComponents([.year, .month, .day], from: date)
        var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(identifier: "UTC")!
        let day = utc.date(from: ymd).map { Int($0.timeIntervalSince1970 / 86_400) } ?? 0
        let start = (day * count) % list.count
        return (0..<min(count, list.count)).map { list[(start + $0) % list.count] }
    }
}

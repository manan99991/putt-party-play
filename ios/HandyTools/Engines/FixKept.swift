import Foundation

/// Fixes looked at, with the steps already done, so a job begun today goes on tomorrow. On the phone only; the photo isn't kept.
@MainActor final class FixKept: ObservableObject {
    static let shared = FixKept()
    struct Item: Codable, Identifiable, Equatable { var id: String { answer.id + "|" + answer.title }; var answer: FixIt.Answer; var done: Set<Int> = []; var at = Date(); var fixed = false }
    @Published private(set) var items: [Item] = []
    private let file: ListFile
    init(file: URL? = nil) {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        self.file = ListFile(file ?? d.appendingPathComponent("fixes.json"))
        read(); if self.file.locked { self.file.whenUnlocked { [weak self] in self?.read() } }
    }
    private func read() { if let d = file.read(), let was = try? SafeList.decode([Item].self, from: d) { items = was + items.filter { i in !was.contains { $0.id == i.id } } } }
    private func save() { if file.locked { read() }; items = Array(items.sorted { $0.at > $1.at }.prefix(30)); file.write(try? JSONEncoder().encode(items)) }
    func item(_ a: FixIt.Answer) -> Item? { items.first { $0.id == Item(answer: a).id } }
    /// Opened: it's in the list from now on. One that was finished starts afresh.
    func open(_ a: FixIt.Answer, now: Date = Date()) {
        var i = item(a) ?? Item(answer: a); if i.fixed { i.done = []; i.fixed = false }; i.at = now
        items.removeAll { $0.id == i.id }; items.insert(i, at: 0); save()
    }
    func tick(_ a: FixIt.Answer, _ step: Int) {
        guard let k = items.firstIndex(where: { $0.id == Item(answer: a).id }) else { return }
        if items[k].done.contains(step) { items[k].done.remove(step) } else { items[k].done.insert(step) }
        save()
    }
    func fixed(_ a: FixIt.Answer) { if let k = items.firstIndex(where: { $0.id == Item(answer: a).id }) { items[k].fixed = true; save() } }
}

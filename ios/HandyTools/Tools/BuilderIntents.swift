import AppIntents
import UIKit
import UniformTypeIdentifiers

/// Your tools as actions in the Shortcuts app. This is what makes real automation possible on an iPhone: Shortcuts can
/// start on its own (a time of day, arriving somewhere, plugging in, opening an app, the Action button, Back Tap) and
/// then hand a photo or some text to a Tenzy tool, which runs without opening Tenzy and hands the result to the next
/// action (send it, save it, add it to a note).

/// One tool, as Shortcuts sees it: your saved tools first, then the starters.
struct ToolEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Tenzy tool"
    static let defaultQuery = ToolQuery()

    var id: String
    var name: String
    var steps: String

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(name)", subtitle: "\(steps)")
    }

    init(_ c: Chain) {
        id = c.id; name = c.name
        steps = c.steps.map { L($0.block.title) }.joined(separator: ", ")
    }
}

struct ToolQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [ToolEntity] {
        let all = ToolIntentSupport.all()
        return identifiers.compactMap { id in all.first { $0.id == id } }.map(ToolEntity.init)
    }
    func suggestedEntities() async throws -> [ToolEntity] { ToolIntentSupport.all().map(ToolEntity.init) }
}

/// What Shortcuts shows when a tool can't finish: one plain sentence.
struct ToolIntentError: Error, CustomLocalizedStringResourceConvertible {
    let message: String
    var localizedStringResource: LocalizedStringResource { "\(message)" }
}

enum ToolIntentSupport {
    /// Saved tools first, then the starters. A saved tool wins if it shares an id with a starter.
    static func all() -> [Chain] {
        let mine = ChainStore.load()
        let ids = Set(mine.map(\.id))
        return mine + ChainTemplates.all.filter { !ids.contains($0.id) }
    }

    static func chain(_ id: String) throws -> Chain {
        guard let c = all().first(where: { $0.id == id }) else { throw ToolIntentError(message: L("That tool isn't in Tenzy any more. Pick another one in this shortcut.")) }
        return c
    }

    static func words(_ f: ChainRunner.Failure) -> String {
        switch f {
        case .invalid(let why): return L(why)
        case .wrongInput(let b): return LF("%1$@ needs %2$@.", L(b.title), L(b.takes.label))
        case .nothingFound(let b): return LF("%@ didn't find anything to work with.", L(b.title))
        case .failed(let b): return LF("%@ couldn't finish.", L(b.title))
        case .review: return L("This receipt needs a quick look before it goes in your sheet. Open Tenzy to check it and add it.")
        }
    }

    /// The result as a named file Shortcuts can pass on. Text becomes a small .txt file, which Shortcuts reads as text.
    static func file(_ p: ChainPayload, chain: Chain) -> (data: Data, name: String)? {
        switch p {
        case .text(let t): return (Data(t.utf8), ChainName.file(pattern: chain.fileName, tool: chain.name, ext: "txt"))
        case .image(let i): return i.jpegData(compressionQuality: 0.92).map { ($0, ChainName.file(pattern: chain.fileName, tool: chain.name, ext: "jpg")) }
        case .file(let d, let ext): return (d, ChainName.file(pattern: chain.fileName, tool: chain.name, ext: ext))
        case .video(let u): return (try? Data(contentsOf: u)).map { ($0, ChainName.file(pattern: chain.fileName, tool: chain.name, ext: u.pathExtension.isEmpty ? "mp4" : u.pathExtension.lowercased())) }
        }
    }

    static func run(_ chain: Chain, on input: ChainPayload) async throws -> IntentFile {
        switch await ChainRunner.run(chain, input: input) {
        case .failure(let f): throw ToolIntentError(message: words(f))
        case .success(let out):
            if case .text(let t) = out { ToolWatch.check(chain, text: t) }   // "Tell me when" — a notification if it crossed
            guard let f = file(out, chain: chain) else { throw ToolIntentError(message: "The result couldn't be saved.") }
            return IntentFile(data: f.data, filename: f.name, type: UTType(filenameExtension: (f.name as NSString).pathExtension))
        }
    }
}

/// "Run [tool] on [photo]": works in the background, gives the result back to the shortcut.
struct RunToolOnPhotoIntent: AppIntent {
    static let title: LocalizedStringResource = "Run a Tool on a Photo"
    static let description: IntentDescription? = IntentDescription("Runs one of your Tenzy tools on a photo and gives back the result, without opening Tenzy. Everything stays on your device.")

    @Parameter(title: "Tool") var tool: ToolEntity
    @Parameter(title: "Photo", supportedTypeIdentifiers: ["public.image"]) var photo: IntentFile

    static var parameterSummary: some ParameterSummary { Summary("Run \(\.$tool) on \(\.$photo)") }

    func perform() async throws -> some IntentResult & ReturnsValue<IntentFile> {
        let chain = try ToolIntentSupport.chain(tool.id)
        guard chain.steps.first?.takes != .text else { throw ToolIntentError(message: "\(chain.name) starts with text, not a photo. Use Run a Tool on Text.") }
        guard let image = UIImage(data: photo.data) else { throw ToolIntentError(message: "That isn't a photo Tenzy can open.") }
        return .result(value: try await ToolIntentSupport.run(chain, on: .image(image)))
    }
}

/// "Run [tool] on [text]".
struct RunToolOnTextIntent: AppIntent {
    static let title: LocalizedStringResource = "Run a Tool on Text"
    static let description: IntentDescription? = IntentDescription("Runs one of your Tenzy tools on some text (a message, a link, a copied block) and gives back the result, without opening Tenzy.")

    @Parameter(title: "Tool") var tool: ToolEntity
    @Parameter(title: "Text") var text: String

    static var parameterSummary: some ParameterSummary { Summary("Run \(\.$tool) on \(\.$text)") }

    func perform() async throws -> some IntentResult & ReturnsValue<IntentFile> {
        let chain = try ToolIntentSupport.chain(tool.id)
        guard chain.steps.first?.takes == .text else { throw ToolIntentError(message: "\(chain.name) starts with a photo, not text. Use Run a Tool on a Photo.") }
        return .result(value: try await ToolIntentSupport.run(chain, on: .text(text)))
    }
}

/// "Open [tool]": brings Tenzy forward with that tool ready to run, for tools you want to see working.
struct OpenToolIntent: AppIntent {
    static let title: LocalizedStringResource = "Open a Tool"
    static let description: IntentDescription? = IntentDescription("Opens Tenzy with one of your tools ready to run.")
    static let openAppWhenRun: Bool = true

    @Parameter(title: "Tool") var tool: ToolEntity

    static var parameterSummary: some ParameterSummary { Summary("Open \(\.$tool)") }

    @MainActor
    func perform() async throws -> some IntentResult {
        ToolSchedules.setPending(tool.id)
        NotificationCenter.default.post(name: .openTool, object: "builder")
        return .result()
    }
}

/// The flashlight patterns a button or Siri can start.
enum LightPattern: String, AppEnum {
    case sos, steady, strobeMed, emergency
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Light pattern"
    static let caseDisplayRepresentations: [LightPattern: DisplayRepresentation] = [
        .sos: "SOS", .steady: "Steady light", .strobeMed: "Strobe", .emergency: "Emergency light with siren",
    ]
}

/// "Flashlight pattern": for the Action button, Back Tap or Siri. Opens Flashlight+ and starts it at once —
/// iPhone only lets an app drive the flash while it's on screen, so it opens rather than running hidden.
struct FlashlightPatternIntent: AppIntent {
    static let title: LocalizedStringResource = "Flashlight pattern"
    static let description: IntentDescription? = IntentDescription("Opens Tenzy's Flashlight+ and starts SOS, a steady light, a strobe or the emergency light with a siren.")
    static let openAppWhenRun: Bool = true

    @Parameter(title: "Pattern", default: .sos) var pattern: LightPattern

    static var parameterSummary: some ParameterSummary { Summary("Start \(\.$pattern)") }

    @MainActor
    func perform() async throws -> some IntentResult {
        TorchExtras.setPending(pattern.rawValue)
        NotificationCenter.default.post(name: .openTool, object: "light")
        return .result()
    }
}

/// Any Tenzy tool by name, for Siri and Shortcuts: "Open Translate in Tenzy", "Tenzy Flashlight".
struct AppToolEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Tenzy tool"
    static let defaultQuery = AppToolQuery()
    var id: String
    var name: String
    var blurb: String
    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)", subtitle: "\(blurb)") }
}

struct AppToolQuery: EntityStringQuery {
    @MainActor private static func all() -> [AppToolEntity] {
        TOOLS.map { AppToolEntity(id: $0.id, name: L($0.name), blurb: L($0.blurb)) }
    }
    func entities(for identifiers: [String]) async throws -> [AppToolEntity] {
        let all = await AppToolQuery.all()
        return identifiers.compactMap { id in all.first { $0.id == id } }
    }
    func entities(matching string: String) async throws -> [AppToolEntity] {
        let q = string.lowercased()
        let hits = await MainActor.run { searchTools(string).map(\.id) }
        let all = await AppToolQuery.all()
        let byName = all.filter { $0.name.lowercased().contains(q) }
        let ranked = hits.compactMap { id in all.first { $0.id == id } }
        var seen = Set<String>()
        return (byName + ranked).filter { seen.insert($0.id).inserted }
    }
    func suggestedEntities() async throws -> [AppToolEntity] { await AppToolQuery.all() }
}

/// A tool asked for while Tenzy was closed: kept here until Tenzy is on screen to open it.
enum AppToolLaunch {
    static let pendingKey = "siri.pendingTool"
    static func takePending() -> String? {
        let d = UserDefaults.standard
        defer { d.removeObject(forKey: pendingKey) }
        return d.string(forKey: pendingKey)
    }
}

/// "Open [tool] in Tenzy": any of Tenzy's own tools, ready to use.
struct OpenAppToolIntent: AppIntent {
    static let title: LocalizedStringResource = "Open a Tenzy Tool"
    static let description: IntentDescription? = IntentDescription("Opens any Tenzy tool by name — Flashlight, Scan, Translate, Medicine Reminders and the rest.")
    static let openAppWhenRun: Bool = true

    @Parameter(title: "Tool") var tool: AppToolEntity

    static var parameterSummary: some ParameterSummary { Summary("Open \(\.$tool)") }

    @MainActor
    func perform() async throws -> some IntentResult {
        UserDefaults.standard.set(tool.id, forKey: AppToolLaunch.pendingKey)
        if UIApplication.shared.applicationState == .active, let id = AppToolLaunch.takePending() {
            NotificationCenter.default.post(name: .openTool, object: id)
        }
        return .result()
    }
}

/// Makes the actions findable in Shortcuts, Spotlight and Siri without any setup.
struct TenzyShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: OpenToolIntent(),
                    phrases: ["Open a \(.applicationName) tool", "Run a \(.applicationName) tool"],
                    shortTitle: "Open a Tool", systemImageName: "wand.and.stars")
        AppShortcut(intent: OpenAppToolIntent(),
                    phrases: ["Open \(\.$tool) in \(.applicationName)", "\(.applicationName) \(\.$tool)", "Use \(.applicationName) \(\.$tool)"],
                    shortTitle: "Open a Tenzy Tool", systemImageName: "square.grid.2x2.fill")
        AppShortcut(intent: SaveParkingIntent(),
                    phrases: ["Save where I parked in \(.applicationName)", "\(.applicationName) save my parking", "Park my car in \(.applicationName)"],
                    shortTitle: "Save Where I Parked", systemImageName: "car.fill")
        AppShortcut(intent: FlashlightPatternIntent(),
                    phrases: ["Start SOS light in \(.applicationName)", "\(.applicationName) SOS light", "Start \(\.$pattern) in \(.applicationName)"],
                    shortTitle: "Flashlight SOS", systemImageName: "light.beacon.max.fill")
    }
}

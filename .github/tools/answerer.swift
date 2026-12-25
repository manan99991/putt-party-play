import Foundation
import FoundationModels

// The simulator can't use this Mac's own language model (every answer fails there), the Mac itself can. So the measuring test leaves each sentence in a
// folder of the job, this answers it with the same instructions and the same form, and the test goes on as if the phone had answered. Nothing leaves the Mac.
enum Box {
    static let dir = URL(fileURLWithPath: CommandLine.arguments[1])
    static func read(_ n: String) -> String? { try? String(contentsOf: dir.appendingPathComponent(n), encoding: .utf8) }
    static let ids = (read("ids") ?? "").split(separator: "\n").map(String.init), starts = (read("starts") ?? "").split(separator: "\n").map(String.init)
}
@Generable struct WireStep {
    @Guide(description: "The step", .anyOf(Box.ids)) var step: String
    @Guide(description: "What the person said about this step, or empty") var value: String
}
@Generable struct Wire {
    @Guide(description: "What the person starts with", .anyOf(Box.starts)) var start: String
    @Guide(description: "What must not be done or must stay as it is; empty when nothing was said") var mustNot: [String]
    @Guide(description: "The steps in order", .count(1...6)) var steps: [WireStep]
    @Guide(description: "How it leaves", .anyOf(["none", "email", "message"])) var ending: String
    @Guide(description: "Parts of the request that no step does") var missing: [String]
}
@main struct Answerer {
    static func main() async {
        while Box.read("ready") == nil { try? await Task.sleep(nanoseconds: 100_000_000) }
        let how = Box.read("instructions") ?? "", files = FileManager.default; print("MODEL| reading \(how.count) letters of instructions, \(Box.ids.count) steps")
        // As in the app: the next one is loaded while the person types.
        var next = LanguageModelSession(instructions: how); next.prewarm(); var last = ""
        while true {        // the job ends it
            guard let n = Box.read("next"), n != last, let ask = Box.read("q-\(n)") else { try? await Task.sleep(nanoseconds: 5_000_000); continue }
            let s = next, t = Date(); var out: [String: Any] = [:]
            do {
                let w = try await s.respond(to: ask, generating: Wire.self, options: GenerationOptions(sampling: .greedy)).content
                out = ["start": w.start, "ending": w.ending, "missing": w.missing, "steps": w.steps.map { [$0.step, $0.value] }]
            } catch { out = ["problem": String("\(error)".prefix(300))] }
            out["seconds"] = Date().timeIntervalSince(t)
            try? JSONSerialization.data(withJSONObject: out).write(to: Box.dir.appendingPathComponent("a-\(n).part")); try? files.moveItem(at: Box.dir.appendingPathComponent("a-\(n).part"), to: Box.dir.appendingPathComponent("a-\(n)"))
            next = LanguageModelSession(instructions: how); next.prewarm(); last = n
        }
    }
}

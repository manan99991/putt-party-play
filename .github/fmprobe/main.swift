import Foundation
import FoundationModels

// Real model on the Mac: (1) does asking a busy session stop the app (run as a child), (2) through ModelLine never,
// (3) an hour-long transcript cut by ModelFit fits every time, (4) a too-long prompt is an error we catch, not a crash.
@main struct Probe {
    static func say(_ s: String) { print("FM| \(s)"); fflush(stdout) }
    static func main() async {
        let args = CommandLine.arguments
        guard SystemLanguageModel.default.isAvailable else { say("model not available here: \(SystemLanguageModel.default.availability)"); return }
        if args.count > 1, args[1] == "overlap" {
            let s = LanguageModelSession(instructions: "Answer in one short paragraph.")
            async let a = try? s.respond(to: "Describe a meeting about a product launch budget.")
            try? await Task.sleep(nanoseconds: 50_000_000)
            let b = try? await s.respond(to: "And the risks?")
            _ = await a
            say("overlap child finished without a trap (b: \(b != nil))"); return
        }
        // 1. the unguarded overlap, in a child process
        let me = URL(fileURLWithPath: args[0]), p = Process(); p.executableURL = me; p.arguments = ["overlap"]
        try? p.run(); p.waitUntilExit()
        say("unguarded overlap on one session: exit \(p.terminationStatus), reason \(p.terminationReason == .uncaughtSignal ? "signal \(p.terminationStatus)" : "normal")")

        // 2. eight at once on ONE session through ModelLine
        let line = ModelLine(), shared = LanguageModelSession(instructions: "Answer in one sentence.")
        nonisolated(unsafe) let s = shared
        let t = Date()
        let got = await withTaskGroup(of: String?.self) { g -> Int in
            for i in 0..<8 { g.addTask { await line.ask(wait: 120, seconds: 60) { try? await s.respond(to: "Give one tip for meeting \(i).").content } } }
            var n = 0; for await r in g where r != nil { n += 1 }; return n
        }
        say("eight at once through ModelLine on one session: \(got)/8 answered, peak inside \(line.peak), \(String(format: "%.1f", Date().timeIntervalSince(t))) s")

        // 2b. timed out then asked again at once (the Meeting Notes crash shape)
        let busy = LanguageModelSession(instructions: "Write a long detailed essay.")
        nonisolated(unsafe) let bs = busy
        let first = await line.ask(seconds: 0.3) { try? await bs.respond(to: "Write 600 words about project budgets.").content }
        let second = await line.ask(seconds: 30) { try? await bs.respond(to: "Now summarise.").content }
        say("timed-out then asked again: first \(first == nil ? "gave up" : "answered"), second \(second == nil ? "declined (line held)" : "answered"), no trap")
        while line.isBusy { try? await Task.sleep(nanoseconds: 200_000_000) }

        // 3. an hour-long transcript, no full stops
        let words = (0..<9_000).map { ["so", "the", "budget", "for", "launch", "moves", "Sarah", "will", "check", "Friday"][$0 % 10] }
        let parts = ModelFit.pieces([words.joined(separator: " ")])
        var ok = 0, failed: [String] = []
        let ins = "You turn one part of a meeting transcript into notes. Reply with up to 4 lines starting POINT:."
        for (i, part) in parts.enumerated() {
            let r: Result<String, Error>? = await line.ask(seconds: 90) { do { return .success(try await LanguageModelSession(instructions: ins).respond(to: part).content) } catch { return .failure(error) } }
            switch r { case .success?: ok += 1; case .failure(let e)?: failed.append("part \(i + 1): \(e)"); case nil: failed.append("part \(i + 1): timed out") }
        }
        say("hour-long transcript: \(parts.count) parts, \(ok) answered, \(failed.count) failed \(failed.prefix(2))")

        // 4. one prompt far over the window: an error, caught
        let huge = String(repeating: "the budget moves to Friday ", count: 3_000)
        do { _ = try await LanguageModelSession().respond(to: huge); say("huge prompt: answered (bigger window here)") }
        catch let e as LanguageModelSession.GenerationError { say("huge prompt: caught GenerationError \(e)") }
        catch { say("huge prompt: caught \(error)") }
        say("fits() says the huge prompt fits: \(ModelFit.fits(instructions: "", prompt: huge))")
        say("done")
    }
}
// run 2

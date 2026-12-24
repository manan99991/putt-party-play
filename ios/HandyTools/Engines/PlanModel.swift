import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// "Describe it" read by Apple's own model, on a phone that has one (24 Dec: every sentence, not only the ones the rules gave up on). It fills in a fixed
/// form: what it starts with, steps from our own list, each step's value, what is missing. Its answer is never taken as it is: `PlanKeep` puts right what
/// can be put right and judges it like any other plan. When it says the same as the rules, that's the plan; when not, the one that passes is, and when
/// both pass the person is asked. The rules stand alone when there is no model or it takes too long.
enum PlanModel {
    struct Step: Equatable { var step: String; var value = "" }
    struct Form: Equatable { var start = ""; var steps: [Step]; var missing: [String] = []; var ending = "none" }
    typealias Reader = (String) async -> Form?

    /// Test runs put a model of their own here; `cloud` is Apple's Private Cloud Compute.
    nonisolated(unsafe) static var standIn: (phone: Reader?, cloud: Reader?)?
    /// How long each may take. The rules' answer is ready all along.
    nonisolated(unsafe) static var seconds: (phone: Double, cloud: Double) = (6, 8)
    /// Why the model last gave nothing, for the measuring run and the diagnostics.
    nonisolated(unsafe) static var lastProblem: String?
    static var isThere: Bool { standIn.map { $0.phone != nil } ?? AIEngine.isAvailable }

    // MARK: rules and model together

    static func same(_ a: Describe.Plan, _ b: Describe.Plan) -> Bool { Describe.lines(a.chain).map(\.text) == Describe.lines(b.chain).map(\.text) }

    enum Choice { case settled(Describe.Said), open(Describe.Said), between(Describe.Plan, Describe.Plan) }
    /// The rules' answer beside the model's. `open`: neither is good enough to be sure of.
    static func choose(_ ask: String, _ rules: Describe.Said, _ model: Describe.Plan?) -> Choice {
        let good = model.flatMap { PlanKeep.faults(ask, $0).isEmpty ? $0 : nil }
        switch rules {
        case .ask: return .settled(rules)                     // which way round it goes: only the person knows
        case .own(let id, let not, let near, _):
            // A tool made for it does it better than steps, unless part of it was left out and steps do all of it.
            guard !not.isEmpty, var m = good, m.not.isEmpty else { return .settled(rules) }
            m.near = [id] + near.filter { $0 != id }.prefix(1); return .settled(.plan(m))
        case .none:
            return good.map { .settled(.plan($0)) } ?? .open(rules)
        case .plan(var r):
            let ok = PlanKeep.faults(ask, r).isEmpty
            guard let m = good else { return ok && r.sure ? .settled(rules) : .open(rules) }
            if same(r, m) { r.sure = true; return .settled(.plan(r)) }
            if !ok { return .settled(.plan(m)) }
            if r.not.count != m.not.count { return .settled(.plan(r.not.count < m.not.count ? r : m)) }
            return .between(r, m)
        }
    }

    /// What is shown for a sentence.
    static func said(_ ask: String) async -> Describe.Said {
        let rules = Describe.read(ask), s = PlanKeep.clean(ask)
        guard isThere, !ask.trimmingCharacters(in: .whitespaces).isEmpty, !PlanReader.outside(s) else { return rules }
        if case .ask = rules { return rules }
        let phone = await plan(ask, by: .phone), first = choose(ask, rules, phone)
        if case .settled(let x) = first { return x }
        // The hardest ones only: Apple's bigger model, when this build has it and the person allows it.
        // A password in the words never leaves the phone.
        if PlanKeep.secret(ask) == nil, let cloud = await plan(ask, by: .cloud), PlanKeep.faults(ask, cloud).isEmpty {
            if case .between(let r, let m) = first { if same(cloud, r) { return .plan(r) }; if same(cloud, m) { return .plan(m) } }
            else if case .settled(let x) = choose(ask, rules, cloud) { return x }
        }
        switch first {
        case .settled(let x), .open(let x): return x
        case .between(let r, let m): return .ask(Describe.Ask(question: "Which of these do you mean?", first: (short(r), ask), second: (short(m), ask), plans: (r, m)))
        }
    }
    private static func short(_ p: Describe.Plan) -> String { Describe.lines(p.chain).map(\.text).joined(separator: ", ") }

    // MARK: from the form to a plan

    enum Who { case phone, cloud }
    static func plan(_ ask: String, by who: Who) async -> Describe.Plan? {
        let limit = who == .phone ? seconds.phone : seconds.cloud, form: Form?
        if let t = standIn {
            guard let r = who == .phone ? t.phone : t.cloud else { return nil }
            nonisolated(unsafe) let go = r; form = await Deadline.wait(for: .intelligence, limit) { await go(ask) } ?? nil
        } else { form = await real(ask, who, limit) }
        return form.flatMap { plan(ask, from: $0) }
    }

    /// The form as steps, with the sentence's own words over the model's wherever both say something; nil when it names a step we haven't got.
    static func plan(_ ask0: String, from f: Form) -> Describe.Plan? {
        let ask = PlanKeep.digits(ask0), s = PlanKeep.clean(ask), heard = PlanSaid.hear(s, raw: ask); var steps: [ChainStep] = []
        for x in f.steps.prefix(8) {
            guard let b = Block(rawValue: x.step), b.unavailable == nil else { return nil }
            var set = Describe.defaults(b); if b == .watermark { set["text"] = "" }
            steps.append(PlanComplete.filled(s, ask, ChainStep(block: b, settings: set.merging(values(b, x.value, ask)) { $1 })))
        }
        guard !steps.isEmpty else { return nil }
        // The small model fills the form up: a still from the video, a PNG, the PDF's words, though nobody asked (24 Dec, 61 of 211 sentences). What no word
        // of the sentence asks for goes, the same step twice too; a reading step comes back by itself below where the next step needs it.
        let spare = Set(PlanProof.unasked(" " + heard.rest + " ", Chain(id: "", name: "", steps: steps))), asked = steps.filter { !spare.contains($0.block) }
        if !asked.isEmpty { steps = asked.enumerated().filter { i, x in !asked[..<i].contains { $0.block == x.block } }.map(\.element) }
        var c = Chain(id: UUID().uuidString, name: "", steps: steps)
        // "Read this and sum it up", from a photo by its own account: the words are fetched first.
        if c.startsWith == .text, PlanKeep.named(s) == nil { c = c.fitted(f.start == "photo" ? .image : f.start == "pdf" ? .pdf : f.start == "recording" ? .audio : .text) }
        c = PlanProof.counted(s, PlanProof.covering(s, PlanKeep.starting(s, c)))
        guard c.works else { return nil }
        if c.steps.contains(where: { $0.block == .photoPdf || $0.block == .pdfPages && ($0.settings["pages"] ?? "").isEmpty }), Rx.of(#"\b(?:one|single|same) pdf\b|\binto one\b|\b(?:merg|join|combin)\w*\b|\btogether\b"#).hit(s) { c.combine = true }
        c.finish = f.ending == "email" ? ChainFinish(kind: .mail, to: "") : f.ending == "message" ? ChainFinish(kind: .message, to: "") : ChainPlanner.ending(s)
        c.schedule = ChainPlanner.timing(s); c = PlanFill.settings(ask, c); c.name = ChainPlanner.called(c)
        // What it says is missing counts when it's about something in the sentence; what was asked the other way round is missing whatever it says.
        let own = f.missing.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { m in Rx.of(#"\p{L}{4,}"#).all(m.lowercased()).contains { s.contains($0.value.prefix(5)) } }
        let unlocks = heard.route == "pdfprotect" && c.startsWith == .pdf
        return PlanKeep.right(ask, Describe.Plan(chain: c, sure: true, not: heard.missing.filter { !(unlocks && $0 == "taking a password off a PDF") } + own.prefix(3), unlocks: unlocks))
    }

    /// One value from the form, kept only when the step can take it. Words to write on a picture have to be the person's own.
    static func values(_ b: Block, _ v0: String, _ ask: String) -> [String: String] {
        let v = v0.trimmingCharacters(in: .whitespacesAndNewlines), l = v.lowercased(); if v.isEmpty { return [:] }
        let n = Rx.of(#"\d+(?:\.\d+)?"#).find(l)?.value, tongue = ChainText.languages.first { $0.name.lowercased() == l || $0.code == l }?.code
        switch b {
        case .shrinkImage, .videoShrink, .pdfShrink: return (ChainPlanner.size(in: l) ?? n.flatMap(Double.init)).flatMap { $0 > 0 ? ["mb": ChainPlanner.text($0)] : nil } ?? [:]
        case .summarize: return n.flatMap(Int.init).flatMap { (1...10).contains($0) ? ["sentences": String($0)] : nil } ?? [:]
        case .convertImage: return l.contains("png") ? ["format": "PNG"] : l.contains("heic") ? ["format": "HEIC"] : l.contains("jp") ? ["format": "JPG"] : [:]
        case .translate: return tongue.map { ["to": $0] } ?? [:]
        case .speechText: return tongue.flatMap { t in PlanKeep.from(PlanKeep.clean(ask)) == t ? ["lang": t] : nil } ?? [:]
        case .videoTrim: return n == nil ? [:] : PlanComplete.trim(Rx.of(#"sec|min|\ds"#).hit(l) ? l : l + " seconds")
        case .pdfPages: return Rx.of(#"^[\d ,-]+$"#).hit(l) ? ["pages": l.trimmingCharacters(in: .whitespaces)] : [:]
        case .videoRotate: return ["left", "right", "flip"].contains(l) ? ["turn": l] : [:]
        case .videoSpeed: return ChainText.speeds.contains { $0.id == l } ? ["speed": l] : PlanKeep.rate(l + " speed").map { ["speed": ChainPlanner.text($0)] } ?? [:]
        case .videoLoop: return l.contains("rev") || l.contains("back") ? ["style": "reverse"] : [:]
        case .resizePhoto: return ChainImage.pixels(l.replacingOccurrences(of: " ", with: "")) != nil ? ["size": l.replacingOccurrences(of: " ", with: "")] : [:]
        case .rewrite: return ChainText.rewriteStyles.contains { $0.id == l } ? ["style": l] : [:]
        case .artFilter: return PixelArt.styles.contains { $0.id == l } ? ["style": l] : [:]
        case .voiceChange: return ChainText.voices.contains { $0.id == l } ? ["voice": l] : [:]
        case .postTo: return SocialPost.platform(l) != nil ? ["platform": l] : [:]
        case .hideSensitive: return ["faces", "numbers", "words", "all"].contains(l) ? ["what": l] : [:]
        case .watermark: return ask.lowercased().contains(l) ? ["text": v] : [:]
        case .meme: return ask.lowercased().contains(l) ? ["top": v] : [:]
        default: return [:]
        }
    }

    // MARK: Apple's model

    static let ids = Block.allCases.map(\.rawValue)
    static let starts = ["photo", "video", "recording", "pdf", "web page", "text"]
    /// Every step we have, with what it needs and gives. Kept short: the phone's model reads about three thousand words at most.
    static let instructions = """
    You fill in a form for a phone app that chains small steps. Read what the person asks, in any language, and choose only from these steps:
    \(Block.allCases.map { "\($0.rawValue): \($0.does); needs \($0.takes.label), gives \($0.gives.label)" }.joined(separator: "\n"))
    Rules: each step must take what the step before it gives. Use the fewest steps that do everything asked. Never add a step nobody asked for. \
    Something the person says not to do, or to keep as it is, must not be done. A photo, PDF or recording is turned into text before its words are used. \
    A video's words need videoAudio and then speechText. value is what the person said about that step: a size like 5 MB, a language, first 10 seconds, \
    page numbers, png; empty when nothing was said. ending is email or message only when they ask to send it that way. missing lists the parts no step does.
    """
    /// Loads it while the person is still typing, so the answer comes sooner.
    static func warm() {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *), standIn == nil, AIEngine.isAvailable { LanguageModelSession(instructions: instructions).prewarm() }
        #endif
    }

    private static func real(_ ask: String, _ who: Who, _ limit: Double) async -> Form? {
        #if canImport(FoundationModels)
        guard #available(iOS 26.0, *), AIEngine.isAvailable else { return nil }
        guard let session = who == .cloud ? AIEngine.cloudSession(instructions: instructions) : LanguageModelSession(instructions: instructions) else { return nil }
        // Offline, used up on the way, or stopped by Apple's filter: it throws, and the answer there already is stands.
        return await AIEngine.ask(limit) {
            do { let r = try await session.respond(to: ask, generating: Wire.self, options: GenerationOptions(sampling: .greedy)); lastProblem = nil; return r.content.form }
            catch { lastProblem = "\(error)"; return nil }
        }
        #else
        return nil
        #endif
    }
    #if canImport(FoundationModels)
    @available(iOS 26.0, *)
    @Generable struct WireStep {
        @Guide(description: "The step", .anyOf(PlanModel.ids)) var step: String
        @Guide(description: "What the person said about this step, or empty") var value: String
    }
    @available(iOS 26.0, *)
    @Generable struct Wire {
        @Guide(description: "What the person starts with", .anyOf(PlanModel.starts)) var start: String
        @Guide(description: "What must not be done or must stay as it is; empty when nothing was said") var mustNot: [String]
        @Guide(description: "The steps in order", .count(1...6)) var steps: [WireStep]
        @Guide(description: "How it leaves", .anyOf(["none", "email", "message"])) var ending: String
        @Guide(description: "Parts of the request that no step does") var missing: [String]
        var form: Form { Form(start: start, steps: steps.map { Step(step: $0.step, value: $0.value) }, missing: missing, ending: ending) }
    }
    #endif
}

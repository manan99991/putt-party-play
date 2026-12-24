import SwiftUI
import ImagePlayground

/// Put Me In… (Manan, 4 Dec: emoji art was "useless" — "put a person in a plane, on a toilet, in jail, running from a
/// bull, romantic, scary, standing in fire"). Pick a photo of someone and a situation; Apple's on-device image model draws
/// that person as a cartoon in it — the same face, hair and outfit, a brand-new picture, drawn by Apple (on its servers since iOS 27). Another
/// version, another look, or "Make it move" hands it to Video Studio for a moving clip.
struct SceneSwapView: View {
    struct Situation: Identifiable, Hashable { let id: String; let emoji: String; let name: String; let prompt: String }
    struct SituationGroup: Identifiable { let id: String; let title: String; let scenes: [Situation] }

    static let groups: [SituationGroup] = [
        SituationGroup(id: "funny", title: "Funny", scenes: [
            Situation(id: "toilet", emoji: "🚽", name: "On the toilet", prompt: "sitting on a toilet reading a newspaper, caught by surprise, bathroom"),
            Situation(id: "jail", emoji: "🚔", name: "In jail", prompt: "behind jail bars in an orange jumpsuit, holding a mugshot number sign, sheepish grin"),
            Situation(id: "bull", emoji: "🐂", name: "Chased by a bull", prompt: "running away from an angry charging bull in a dusty arena, panicked"),
            Situation(id: "wanted", emoji: "🤠", name: "Wanted poster", prompt: "on an old west wanted poster, cowboy hat, desert town"),
            Situation(id: "sumo", emoji: "🍙", name: "Sumo wrestler", prompt: "as a sumo wrestler in a ring, very determined"),
            Situation(id: "baby", emoji: "👶", name: "As a baby", prompt: "as a chubby baby in a diaper with a pacifier, grumpy face"),
        ]),
        SituationGroup(id: "action", title: "Action", scenes: [
            Situation(id: "pilot", emoji: "✈️", name: "Flying a plane", prompt: "as the pilot in an airplane cockpit, wearing a pilot cap, sweating nervously"),
            Situation(id: "fire", emoji: "🔥", name: "This is fine", prompt: "sitting calmly with a coffee in a room full of cartoon flames, thumbs up"),
            Situation(id: "shark", emoji: "🦈", name: "Shark chase", prompt: "swimming fast away from a big shark in the ocean, terrified"),
            Situation(id: "dino", emoji: "🦖", name: "Dinosaur run", prompt: "running from a giant T. rex in a jungle"),
            Situation(id: "hero", emoji: "🦸", name: "Superhero", prompt: "as a superhero flying over a city with a cape"),
            Situation(id: "space", emoji: "🚀", name: "In space", prompt: "as an astronaut floating in space next to the moon"),
        ]),
        SituationGroup(id: "love", title: "Romantic", scenes: [
            Situation(id: "dinner", emoji: "🕯️", name: "Candlelit dinner", prompt: "at a romantic candlelit dinner with roses, blushing"),
            Situation(id: "paris", emoji: "🗼", name: "In Paris", prompt: "in front of the Eiffel Tower holding a bouquet, hearts in the air"),
            Situation(id: "proposal", emoji: "💍", name: "The proposal", prompt: "down on one knee holding a ring box, nervous and hopeful"),
        ]),
        SituationGroup(id: "scary", title: "Scary", scenes: [
            Situation(id: "haunted", emoji: "👻", name: "Haunted house", prompt: "screaming in a haunted house with a ghost behind them"),
            Situation(id: "zombie", emoji: "🧟", name: "Zombie", prompt: "as a goofy cartoon zombie in a graveyard at night"),
            Situation(id: "vampire", emoji: "🧛", name: "Vampire", prompt: "as a dramatic vampire with a cape in a spooky castle"),
        ]),
        SituationGroup(id: "fame", title: "Famous", scenes: [
            Situation(id: "carpet", emoji: "📸", name: "Red carpet", prompt: "on a red carpet with camera flashes, posing like a movie star"),
            Situation(id: "rock", emoji: "🎸", name: "Rock star", prompt: "as a rock star on stage with an electric guitar and lights"),
            Situation(id: "lottery", emoji: "💰", name: "Won the lottery", prompt: "throwing money in the air after winning the lottery, overjoyed"),
            Situation(id: "island", emoji: "🏝️", name: "Desert island", prompt: "stranded on a tiny desert island with one palm tree, waving for help"),
        ]),
    ]
    static var all: [Situation] { groups.flatMap(\.scenes) }

    @State private var photo: UIImage?
    @State private var scene: Situation?
    @State private var look: CartoonMaker.Look = .cartoon
    @State private var own = ""
    @State private var ownProblem: String?
    @State private var checking = false
    @State private var result: UIImage?
    @State private var resultURL: URL?
    @State private var working = false
    @State private var notReady: String?
    @State private var showPlayground = false
    @Environment(\.supportsImagePlayground) private var supportsPlayground
    @State private var errorText: String?

    var body: some View {
        ToolPage(title: "Put Me In…", subtitle: "Put anyone in a funny scene — a plane, jail, a bull chase.", working: working, holds: photo != nil) {
            VStack(alignment: .leading, spacing: HandySpacing.s12) {
                if let why = notReady {
                    Text(L(why))
                        .font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).cardStyle(padding: HandySpacing.s12)
                }
                photoRow
                if notReady == nil, let place = CartoonMaker.whereDrawn() { Text(L(place)).font(HandyFont.caption).foregroundStyle(HandyColor.textSecondary).fixedSize(horizontal: false, vertical: true).accessibilityIdentifier("drawn-where") }
                if photo != nil {
                    Text(L("Your own scene")).font(HandyFont.bodyStrong)
                    HStack(spacing: HandySpacing.s8) {
                        TextField(L("Riding a giant snail through Rome"), text: Binding(get: { own }, set: { own = String($0.prefix(SceneWords.most)); ownProblem = nil })).textFieldStyle(.handy)
                            .submitLabel(.go).onSubmit { drawOwn() }.accessibilityIdentifier("scene-own")
                        Button(L("Draw")) { drawOwn() }.compactButton().disabled(working || checking || own.trimmingCharacters(in: .whitespaces).isEmpty).accessibilityIdentifier("scene-own-draw")
                    }
                    if let ownProblem { SayText(ownProblem).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                    ForEach(Self.groups) { g in
                        Text(L(g.title)).font(HandyFont.bodyStrong).padding(.top, 2)
                        HandyFlow(spacing: 8) {
                            ForEach(g.scenes) { s in
                                Button { scene = s; draw() } label: {
                                    Text("\(s.emoji) \(L(s.name))").font(HandyFont.caption.weight(.semibold))
                                        .padding(.horizontal, 12).padding(.vertical, 9)
                                        .background(scene == s ? HandyColor.accentSoft : HandyColor.surface, in: Capsule())
                                        .overlay(Capsule().stroke(scene == s ? HandyColor.accent : HandyColor.border, lineWidth: scene == s ? 1.5 : 1))
                                        .foregroundStyle(HandyColor.textPrimary)
                                }
                                .buttonStyle(.plain).disabled(working).accessibilityIdentifier("scene-\(s.id)")
                            }
                        }
                    }
                    Button { scene = Self.all.filter { $0 != scene }.randomElement(); draw() } label: {
                        Label(L("Surprise me"), systemImage: "dice.fill").frame(maxWidth: .infinity)
                    }.secondaryButton().disabled(working)
                }
                if working { ToolProgressBar(label: "Drawing your scene…", showsTime: true) }
                if let e = errorText { SayText(e).font(HandyFont.caption).foregroundStyle(HandyColor.danger) }
                if let r = result { resultCard(r) }
            }
            .padding(.horizontal, HandySpacing.gutter)
            .padding(.vertical, HandySpacing.s12)
        }
        .onAppear { notReady = supportsPlayground ? nil : "This needs Apple Intelligence on an iPhone 15 Pro or newer." }
        // 5 Dec: Apple switched off ImageCreator (drawing without the sheet) in iOS 27 — it's why this page said
        // "turn on Apple Intelligence" on Manan's phone. Apple's own Image Playground sheet is the supported way.
        .imagePlaygroundSheet(isPresented: $showPlayground,
                              concepts: scene.map { [.text("cartoon of this person \($0.prompt)")] } ?? [],
                              sourceImage: photo.map { Image(uiImage: $0) },
                              onCompletion: { url in got(url) },
                              onCancellation: { working = false })
        .imagePlaygroundGenerationStyle(look == .illustration ? .illustration : .animation, in: [.animation, .illustration])
        .handoffEach("scenes") { take($0) }
    }

    private var photoRow: some View {
        HStack(spacing: HandySpacing.s12) {
            if let p = photo {
                Image(uiImage: p).resizable().scaledToFill().frame(width: 64, height: 64).clipped().contentShape(Rectangle())
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous)).accessibilityHidden(true)
            }
            SmartPhotoButton(kind: .people, max: 1, picked: { if let i = $0.first { take(i) } }) {
                Label(L(photo == nil ? "Choose a photo of someone" : "Different photo"), systemImage: "person.crop.square").frame(maxWidth: .infinity)
            }
            .modifier(PrimaryIf(on: photo == nil))
        }
    }

    private func resultCard(_ r: UIImage) -> some View {
        VStack(alignment: .leading, spacing: HandySpacing.s8) {
            Image(uiImage: r).resizable().scaledToFit().clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous)).opensFullSize(r)
            HStack(spacing: 8) {
                ForEach([CartoonMaker.Look.cartoon, .illustration]) { l in
                    HChip(text: L(l.title), selected: look == l) { guard look != l else { return }; look = l; draw() }
                }
                Spacer(minLength: 0)
                Button { draw() } label: { Label(L("Another one"), systemImage: "arrow.clockwise") }.textButton().disabled(working)
            }
            if let u = resultURL { KeepShare(u, tool: "Put Me In") }
            Button { moveIt(r) } label: { Label(L("Make it move"), systemImage: "play.rectangle.fill").frame(maxWidth: .infinity) }
                .secondaryButton().accessibilityIdentifier("scene-move")
        }
        .cardStyle(padding: HandySpacing.s12)
    }

    /// Their own words, looked at first so Apple's window doesn't open just to say no.
    private func drawOwn() {
        guard !checking else { return }
        checking = true; ownProblem = nil
        let said = own
        Task { @MainActor in
            let why = await SceneWords.problem(said); checking = false
            guard said == own else { return }
            if let why { ownProblem = why; return }
            let t = SceneWords.clean(said); scene = Situation(id: "own", emoji: "✍️", name: t, prompt: t); draw()
        }
    }

    private func take(_ img: UIImage) {
        photo = img.resized(maxDimension: 1400).normalizedUp(); result = nil; resultURL = nil; errorText = nil
        if scene != nil { draw() }
    }

    private func draw() {
        guard photo != nil, let _ = scene, !working else { return }
        guard supportsPlayground else { errorText = notReady; return }
        working = true; errorText = nil
        showPlayground = true
    }

    private func got(_ url: URL) {
        working = false
        guard let img = UIImage(contentsOfFile: url.path) ?? (try? Data(contentsOf: url)).flatMap(UIImage.init(data:)) else {
            errorText = "Couldn't draw that one — try another scene or a clearer photo of a face."; return
        }
        result = img
        resultURL = Self.keep(img, name: scene?.name ?? "Scene")   // Apple's file is temporary
        HandyHaptics.success()
    }

    /// The drawing as a named PNG that stays until it's saved or shared.
    static func keep(_ img: UIImage, name: String) -> URL? {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("scene-\(UUID().uuidString)", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent("Tenzy \(String(name.map { "/:\\".contains($0) ? " " : $0 }.prefix(40)).trimmingCharacters(in: .whitespaces)).png")
        return (img.pngData().flatMap { try? $0.write(to: u) }) != nil ? u : nil
    }

    /// The picture to Video Studio, which turns it into a moving clip with music and motion.
    private func moveIt(_ r: UIImage) {
        ToolHandoff.shared.put(.image(r), for: "celebrate")
        NotificationCenter.default.post(name: .openTool, object: "celebrate", userInfo: ["from": "scenes"])
    }
}

private struct PrimaryIf: ViewModifier {
    let on: Bool
    func body(content: Content) -> some View {
        if on { content.primaryButton() } else { content.secondaryButton() }
    }
}

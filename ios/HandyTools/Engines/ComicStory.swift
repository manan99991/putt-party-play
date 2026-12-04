import UIKit
import FoundationModels

/// A funny four-panel story starring the person in one photo (Manan, 4 Dec: "a 4 page cartoon story, funny, crude but
/// seriously funny, each one unique"). Apple's on-device language model writes it fresh every time — a setup, two
/// escalations and a punchline, cheeky but clean (no swearing, nothing mean about how someone looks) — and each panel's
/// scene is drawn as a cartoon of the same person. Without Apple Intelligence a hand-written gag is picked instead,
/// never the same one twice in a row.
enum ComicStory {
    struct Panel: Equatable { var scene: String; var line: String }
    struct Story: Equatable { var title: String; var panels: [Panel] }

    @Generable struct Written {
        @Guide(description: "A short, punchy comic title, at most 5 words") var title: String
        @Guide(description: "Exactly four panels in order: setup, it gets worse, it gets absurd, punchline") var panels: [WrittenPanel]
    }
    @Generable struct WrittenPanel {
        @Guide(description: "What the cartoon picture shows, one short sentence about the main character, no words or signs in the picture") var scene: String
        @Guide(description: "What the main character says in a speech bubble, funny, at most 12 words") var line: String
    }

    /// Everyday situations the stories start from; one is picked at random so stories don't repeat.
    static let premises = [
        "the first day of a new diet meets a bakery", "trying to look cool at the gym", "the Wi-Fi goes down during an important video call",
        "a very confident attempt at cooking dinner", "a pet that is clearly the boss of the house", "parallel parking in front of an audience",
        "assembling flat-pack furniture without the instructions", "a selfie that keeps going wrong", "Monday morning with no coffee left",
        "a birthday surprise that goes too far", "a phone at 1% battery at the worst moment", "a smart speaker that misunderstands everything",
        "dressing up for a fancy party that turns out to be a pyjama party", "a dramatic fight with an umbrella in the wind",
        "a karaoke night with far too much confidence", "a group chat message sent to the wrong person",
    ]

    static func write(previous: String? = nil) async -> Story {
        let premise = premises.filter { $0 != previous }.randomElement() ?? premises[0]
        if case .available = SystemLanguageModel.default.availability {
            let session = LanguageModelSession(instructions: """
                You write four-panel comic strips like the best newspaper cartoons: a quick setup, two escalating panels and a \
                surprise punchline that makes people laugh out loud. Cheeky, silly and a little crude in a slapstick way, but \
                clean: no swearing, nothing sexual, nothing mean about anyone's looks, race, religion or body. The main \
                character is the person in the user's photo; call them "you" or leave them unnamed. Keep every speech bubble short.
                """)
            if let r = try? await session.respond(to: "Write a brand-new four-panel comic about \(premise).", generating: Written.self,
                                                  options: GenerationOptions(temperature: 1.0)) {
                let p = r.content.panels.prefix(4).map { Panel(scene: $0.scene, line: $0.line) }
                if p.count == 4 { return Story(title: r.content.title, panels: Array(p)) }
            }
        }
        return canned(except: previous)
    }

    /// Hand-written gags for phones without Apple Intelligence.
    static let gags: [Story] = [
        Story(title: "Diet: Day One", panels: [
            Panel(scene: "the character jogging past a bakery window, determined", line: "New me. No sugar. I am a machine."),
            Panel(scene: "the character pressed against the bakery window, staring at donuts", line: "Just looking. Looking is zero calories."),
            Panel(scene: "the character inside the bakery holding a giant box of donuts", line: "These are for... my future self."),
            Panel(scene: "the character asleep on a couch covered in sprinkles, smiling", line: "Diet starts Monday. Which Monday? Unclear."),
        ]),
        Story(title: "Gym Legend", panels: [
            Panel(scene: "the character flexing in a gym mirror", line: "Today, I lift the heavy one."),
            Panel(scene: "the character straining under a tiny dumbbell", line: "It's... heavier... than it looks!"),
            Panel(scene: "the character stuck under a barbell, waving for help", line: "I meant to do this. It's a new move."),
            Panel(scene: "the character proudly holding a smoothie, gym in background", line: "Great workout. Bought the smoothie. Same thing."),
        ]),
        Story(title: "You're On Mute", panels: [
            Panel(scene: "the character at a laptop on a video call, very serious", line: "As I was saying, this quarter was huge—"),
            Panel(scene: "the character talking passionately, a muted microphone icon on screen", line: "—and that's why I deserve a raise!"),
            Panel(scene: "the character frozen in horror, realising", line: "Wait. Was I on mute this whole time?"),
            Panel(scene: "the character unmuted, smiling too widely", line: "So... any questions? About nothing? Great."),
        ]),
        Story(title: "Chef of the Year", panels: [
            Panel(scene: "the character in a chef hat holding a frying pan confidently", line: "Tonight, I cook like a TV chef."),
            Panel(scene: "the character waving at smoke rising from the pan", line: "Smoke means flavour. Everyone knows that."),
            Panel(scene: "the character with a fire extinguisher, kitchen full of foam", line: "Plot twist: it's a foam dish now."),
            Panel(scene: "the character answering the door to a pizza delivery", line: "Dinner is served. I made a phone call."),
        ]),
        Story(title: "The Real Boss", panels: [
            Panel(scene: "the character sitting at a desk, a cat watching nearby", line: "Today I'm getting serious work done."),
            Panel(scene: "a cat lying across the character's keyboard", line: "Excuse me, I'm in a meeting."),
            Panel(scene: "the character typing around the cat, typed gibberish on screen", line: "The cat just emailed my boss. Twice."),
            Panel(scene: "the character on the floor while the cat sits in the office chair", line: "Got demoted. The cat got my chair."),
        ]),
        Story(title: "Selfie Mode", panels: [
            Panel(scene: "the character posing for a selfie with a beautiful view", line: "One perfect selfie. That's all I ask."),
            Panel(scene: "a bird photobombing the character's selfie", line: "Who invited you? This is MY moment."),
            Panel(scene: "the character tangled in a selfie stick, falling into a bush", line: "Still filming. Still fabulous."),
            Panel(scene: "the character covered in leaves smiling at the phone", line: "Posted it. 400 likes. Worth it."),
        ]),
        Story(title: "Flat-Pack Fury", panels: [
            Panel(scene: "the character surrounded by flat-pack furniture pieces", line: "Instructions are for people with doubts."),
            Panel(scene: "the character holding a strange leftover screw", line: "Where does this go? Nowhere. Perfect."),
            Panel(scene: "a wobbly crooked bookshelf next to the proud character", line: "It's not crooked. It's modern art."),
            Panel(scene: "the bookshelf collapsing behind the smiling character", line: "...and that's the 'easy assembly' feature."),
        ]),
        Story(title: "1% Battery", panels: [
            Panel(scene: "the character lost on a street looking at a phone map", line: "Easy. The map says left, then—"),
            Panel(scene: "the character staring at a phone showing a low battery warning", line: "One percent? Stay with me, buddy!"),
            Panel(scene: "the character holding the phone up to the sky like a sacrifice", line: "Take my data! Just tell me where I am!"),
            Panel(scene: "the character asleep on a bench next to a phone charger sign", line: "I live here now. It has a charger."),
        ]),
    ]

    static func canned(except previous: String?) -> Story {
        gags.filter { $0.title != previous }.randomElement() ?? gags[0]
    }
}

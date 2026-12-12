package com.handytools.app.tools.comic

import com.handytools.app.tools.ai.OnDeviceAI

/**
 * A funny four-panel story starring the person in one photo (the iPhone's ComicStory, ported 12 Dec): a setup, two
 * escalations and a punchline. The phone's own model writes a fresh one when it has one; otherwise a hand-written gag is
 * picked, never the same one twice in a row. Cheeky but clean.
 */
object ComicStory {
    data class Story(val title: String, val lines: List<String>)

    val premises = listOf("the first day of a new diet meets a bakery", "trying to look cool at the gym", "the Wi-Fi goes down during an important video call",
        "a very confident attempt at cooking dinner", "a pet that is clearly the boss of the house", "parallel parking in front of an audience",
        "assembling flat-pack furniture without the instructions", "a selfie that keeps going wrong", "Monday morning with no coffee left",
        "a phone at 1% battery at the worst moment", "a karaoke night with far too much confidence", "a group chat message sent to the wrong person")

    suspend fun write(previous: String? = null): Story {
        val premise = premises.filter { it != previous }.random()
        val answer = OnDeviceAI.ask(
            "You write four-panel comic strips like the best newspaper cartoons: a quick setup, two escalating panels and a surprise punchline. " +
                "Cheeky and silly but clean: no swearing, nothing sexual, nothing mean about anyone's looks, race, religion or body. The main character " +
                "is the person in the photo; call them \"you\" or leave them unnamed. Answer with exactly five lines: the title (at most 5 words), then the " +
                "four speech bubbles in order, each at most 12 words. Nothing else.",
            "Write a brand-new four-panel comic about $premise.")
        parse(answer)?.let { return it }
        return canned(previous)
    }

    /** Five lines from the model → a story; anything that isn't five short lines is refused. */
    fun parse(answer: String?): Story? {
        val l = answer.orEmpty().lines().map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("^(\\d+[.)]|Title:|Panel \\d+:)\\s*", RegexOption.IGNORE_CASE), "").trim().trim('"') }
            .filter { it.isNotEmpty() }
        if (l.size < 5 || l.take(5).any { it.length > 120 }) return null
        return Story(l[0], l.subList(1, 5))
    }

    val gags = listOf(
        Story("Diet: Day One", listOf("New me. No sugar. I am a machine.", "Just looking. Looking is zero calories.", "These are for... my future self.", "Diet starts Monday. Which Monday? Unclear.")),
        Story("Gym Legend", listOf("Today, I lift the heavy one.", "It's... heavier... than it looks!", "I meant to do this. It's a new move.", "Great workout. Bought the smoothie. Same thing.")),
        Story("You're On Mute", listOf("As I was saying, this quarter was huge—", "—and that's why I deserve a raise!", "Wait. Was I on mute this whole time?", "So... any questions? About nothing? Great.")),
        Story("Chef of the Year", listOf("Tonight, I cook like a TV chef.", "Smoke means flavour. Everyone knows that.", "Plot twist: it's a foam dish now.", "Dinner is served. I made a phone call.")),
        Story("The Real Boss", listOf("Today I'm getting serious work done.", "Excuse me, I'm in a meeting.", "The cat just emailed my boss. Twice.", "Got demoted. The cat got my chair.")),
        Story("Selfie Mode", listOf("One perfect selfie. That's all I ask.", "Who invited you? This is MY moment.", "Still filming. Still fabulous.", "Posted it. 400 likes. Worth it.")),
        Story("Flat-Pack Fury", listOf("Instructions are for people with doubts.", "Where does this go? Nowhere. Perfect.", "It's not crooked. It's modern art.", "...and that's the 'easy assembly' feature.")),
        Story("1% Battery", listOf("Easy. The map says left, then—", "One percent? Stay with me, buddy!", "Take my data! Just tell me where I am!", "I live here now. It has a charger.")),
    )

    fun canned(previous: String?): Story = gags.filter { it.title != previous }.random()
}

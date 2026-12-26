package com.handytools.app.tools.textstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text Studio on a phone without Gemini Nano: every button still does its job, by rules, without inventing facts. */
class TextRulesTest {
    private val msg = "hey sam, i just wanted to check if u can send teh slides by friday. its kind of urgent tbh. thanks"

    @Test fun moreFormalExpandsAndDropsTheSlang() {
        val out = TextRules.rewrite("Hey, I'm gonna be late, can't make it till 3. Thanks!!", "More formal")
        assertTrue(out, out.startsWith("Hello"))
        assertTrue(out, out.contains("I am going to be late") && out.contains("cannot"))
        assertTrue(out, out.contains("Thank you") && !out.contains("!"))
    }

    @Test fun moreCasualContractsAndRelaxes() {
        val out = TextRules.rewrite("Hello Ana, I am not able to attend. I cannot change it. Kind regards", "More casual")
        assertTrue(out, out.startsWith("Hi Ana") && out.contains("I'm") && out.contains("can't") && out.contains("Cheers"))
    }

    @Test fun clearerCutsWordinessAndFillers() {
        val out = TextRules.rewrite("In order to finish, we basically need the file due to the fact that the client is really waiting.", "Clearer")
        assertEquals("To finish, we need the file because the client is waiting.", out)
    }

    @Test fun friendlierAsksNicelyAndThanks() {
        val out = TextRules.rewrite("Send me the invoice asap.", "Friendlier")
        assertTrue(out, out.startsWith("Hi!") && out.contains("Could you send me the invoice when you get a chance?") && out.contains("Thanks so much!"))
    }

    @Test fun confidentDropsTheHedges() {
        val out = TextRules.rewrite("I just wanted to say I think the plan works, maybe we start Monday.", "Confident")
        assertFalse(out, out.contains("I think") || out.contains("maybe") || out.contains("just wanted"))
        assertTrue(out, out.contains("the plan works") && out.contains("Monday"))
    }

    @Test fun apologeticAndNeutralAndShorter() {
        assertTrue(TextRules.rewrite("The order is late.", "Apologetic").startsWith("I'm sorry for the trouble. The order is late."))
        assertEquals("The results are great.", TextRules.rewrite("The results are really great!!! 🎉", "Neutral"))
        val long = "The meeting moved to Thursday at 3pm in room 4. Lunch will be provided by the office. Please bring your laptop and the Q3 numbers. Parking is free on the second level today."
        val short = TextRules.rewrite(long, "short")
        assertTrue(short, TextWork.sentences(short).size == 2)
        assertTrue("the builder's style ids work too", TextRules.rewrite("hey, thanks", "formal").startsWith("Hello"))
    }

    @Test fun typosAreFixedOnTheWay() {
        assertTrue(TextRules.rewrite(msg, "Clearer").contains("the slides"))
    }

    @Test fun expandSpellsOutShortFormsWithoutInventing() {
        val out = TextRules.expand("pls send info b4 mtg tmrw\nlmk if u cant")
        assertEquals("Please send information before meeting tomorrow.\nLet me know if you cannot.", out)
        // An apostrophe word is never split: "you're" stays whole.
        assertTrue(TextRules.expand("you're late").startsWith("You are late"))
    }

    @Test fun aReplyUsesTheirNameTheirQuestionAndYourAnswer() {
        val m = "Hi! Can you send the Q3 slides by Friday? We present Monday.\n\nThanks, Priya"
        assertEquals("Priya", TextRules.sender(m))
        val yes = TextRules.reply(m, "Friendlier", "Yes")
        assertTrue(yes, yes.startsWith("Hi Priya,") && yes.contains("Can you send the Q3 slides by Friday?") && yes.contains("yes, happy to!"))
        val no = TextRules.reply(m, "More formal", "No, sorry")
        assertTrue(no, no.startsWith("Hello Priya,") && no.contains("not be possible") && no.endsWith("Kind regards"))
        val later = TextRules.reply(m, "Clearer", "Yes, but later")
        assertTrue(later, later.contains("more time") && !Regex("\\b(monday|tuesday|wednesday)\\b", RegexOption.IGNORE_CASE).containsMatchIn(later.substringAfter("”")))
        assertTrue(TextRules.reply(m, "Clearer", "Ask for details").contains("could you tell me"))
        assertTrue(TextRules.reply("Great job today!", "More casual", "Thank them").startsWith("Hey!"))
    }

    @Test fun subjectLinesComeFromWhatTheEmailIsAbout() {
        val s = TextRules.subjects("The budget review moved to Friday. Can you update the budget numbers before the review? The budget team needs them.")
        assertEquals(5, s.size)
        assertTrue(s.toString(), s.all { it.split(" ").size <= 8 })
        assertTrue(s.toString(), s[0].startsWith("Regarding:") && s[0].lowercase().contains("budget"))
        assertTrue(s.toString(), s.any { it.startsWith("Question about") })
        assertTrue(s.toString(), s.any { it.contains("Friday") })
        assertTrue(s.toString(), s.none { it.contains("moved") })
    }

    // 23 Dec: "Make it shorter" kept the background and dropped the request.
    @Test fun shorterNeverDropsTheRequest() {
        val t = "Hi Sam, hope you had a good weekend. The team has been working on the new layout and it is coming along nicely. Can you send me the budget file by Friday? I also wanted to say the photos from the trip look great."
        val s = TextWork.shorten(t); assertTrue(s, s.contains("budget file by Friday?") && s.startsWith("Hi Sam,")); assertTrue(s, s.length < t.length)
        assertTrue(TextWork.shorten("We talked about the lake house for a long while. The weather was lovely all week. Dinner is on January 12 at the usual place. Everyone sends their love to you.").contains("January 12"))
        assertTrue(TextRules.rewrite(t, "short").contains("budget file"))
    }
    @Test fun moreFormalReallyIs() {
        val s = TextRules.rewrite("Hi Sam, can you send me the budget file by Friday? I want to finish the plan.", "More formal")
        assertTrue(s, s.contains("ould you please send me the budget file by Friday?") && s.contains("I would like to finish the plan."))
    }
}

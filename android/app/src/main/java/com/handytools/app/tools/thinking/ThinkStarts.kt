package com.handytools.app.tools.thinking

import com.handytools.app.tools.thinking.ThinkBrain.Answer
import com.handytools.app.tools.thinking.ThinkBrain.Kind
import com.handytools.app.tools.thinking.ThinkBrain.Section
import com.handytools.app.tools.thinking.ThinkBrain.Step

/**
 * A real start on every phone for what used to end in "needs an AI model" (23 Dec): a trip, a party, a landlord or shop that
 * won't put something right, getting ready, writing a message, a meal, how long something takes, and "what should I do?"
 * (the iPhone's helpAnswer, word for word). General, well-known steps with the person's own days, place and people put in;
 * nothing is made up about their situation. Pure, unit-tested.
 */
internal object ThinkStarts {
    private fun has(t: String, p: String) = Regex(p, RegexOption.IGNORE_CASE).containsMatchIn(t)

    /** "What should I do?", "how do I handle this?": help with a situation, not a choice and not a meal (the iPhone's rule). */
    fun isHelpRequest(t: String): Boolean =
        has(t, "\\b(what|how)\\s+(should|do|can|could|would)\\s+(i|we)\\b|\\bwhat (to|can i) do\\b|\\b(any )?advice\\b|\\bhow (to|do i|should i) (handle|deal|cope|help|respond|talk|approach|support)") &&
            !has(t, "\\b(or|vs\\.?|versus)\\b|\\bwhich\\b|\\bwhether\\b") && !has(t, "what (can|should) i (cook|make|eat)|recipe|dinner")

    fun answer(text: String, k: Kind): Answer = when {
        has(text, "\\b(trip|vacation|holiday|weekend (in|away)|itinerary|travel(l?ing)? to|visit(ing)?)\\b") && !has(text, "business trip expenses|explain") -> trip(text, k)
        has(text, "\\b(party|birthday|baby shower|bridal shower|wedding|anniversary|graduation|get-?together|bbq|barbecue|potluck)\\b") && has(text, "\\b(plan|organi[sz]e|throw|host|ideas?|help|prepare|getting ready|checklist|for my)\\b") -> party(text, k)
        has(text, "\\b(landlord|property manager|letting agent|building management)\\b") -> landlord(k)
        has(text, "\\b(refund|scam(med)?|overcharged|warranty claim|won'?t (pay|return|refund|fix|replace)|faulty|never arrived|insurance (denied|refused))\\b") -> dispute(k)
        k == Kind.MESSAGE -> message(text)
        k == Kind.RECIPE -> meal(text)
        k == Kind.ESTIMATE -> howLong(k)
        k == Kind.PREP -> prep(text)
        k == Kind.IDEA -> idea(k)
        isHelpRequest(text) -> help(text)
        else -> question(text, k)
    }

    private fun place(t: String): String? = Regex("\\b(?:to|in|visit(?:ing)?)\\s+((?:[A-Z][\\p{L}'’.-]+)(?:\\s+(?:de|la|of|the|[A-Z][\\p{L}'’.-]+)){0,3})").find(t)?.groupValues?.get(1)?.trimEnd('.', ' ')
    private val words = mapOf("two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "ten" to 10)
    fun days(t: String): Int? {
        Regex("(?i)\\b(\\d{1,2}|two|three|four|five|six|seven|ten)[ -]?(day|night)s?\\b").find(t)?.let { m -> val n = m.groupValues[1].lowercase().let { it.toIntOrNull() ?: words[it]!! }; return if (n in 1..30) n + (if (m.groupValues[2].lowercase() == "night") 1 else 0) else null }
        return if (has(t, "\\bweekend\\b")) 2 else if (has(t, "\\b(a|one|1) week\\b")) 7 else null
    }
    private val children = "\\b(kids?|child(ren)?|son|daughter|toddler|baby|grandkids)\\b"

    private fun trip(t: String, k: Kind): Answer {
        val where = place(t); val n = days(t) ?: 3; val kids = has(t, children)
        val plan = ArrayList<String>()
        plan += "Day 1: arrive, drop the bags, a walk near where you stay, an easy early dinner."
        if (n >= 3) plan += "Day 2: the one big thing you came for in the morning, lunch nearby, something light in the afternoon."
        if (n in 4..30) plan += if (n == 4) com.handytools.app.I18n.t("Day 3: one plan a day and a free half day in between. A day trip fits here.") else com.handytools.app.I18n.f("Days 3 to %@: one plan a day and a free half day in between. A day trip fits here.", n - 1)
        if (n >= 2) plan += com.handytools.app.I18n.f("Day %@: one last short stop close to your bags, a gift or a snack for the way, then home.", n)
        if (kids) plan += "With children: one sight a day is plenty. Alternate it with a park or a pool, and keep a quiet hour after lunch."
        return Answer(Kind.PREP.takeIf { k == Kind.QUESTION } ?: k,
            understood = if (where != null) com.handytools.app.I18n.f(if (kids) "You're planning %@ days in %@ with children." else "You're planning %@ days in %@.", n, where) else com.handytools.app.I18n.f(if (kids) "You're planning %@ days away with children." else "You're planning %@ days away.", n),
            headline = "A plan to start from",
            sections = listOf(Section("Day by day", plan),
                Section("Book before anything else", listOf("How you get there and where you sleep: they set the dates and most of the cost.", "The one or two things that sell out: a famous museum, a boat, a show.", "A table for the evening you arrive.")),
                Section("Pack", listOfNotNull("ID, cards and a little cash", "Chargers and a battery", if (com.handytools.app.tools.health.HealthTools.ON) "Medicines for a day more than you need" else null, "A layer for the evening and shoes you can walk in", if (kids) "Snacks, wipes, one favourite toy, a change of clothes in the day bag" else null)),
            ),
            steps = listOf(Step("Fix the dates and what you can spend", 10), Step("Compare two ways to get there and two places to stay", 30), Step("Write down three things you'd be sad to miss, and check their opening days", 20), Step("Book the journey and the bed", 20)),
            recommendation = "Settle the dates and the bed today. The rest can wait a week.",
            followUps = listOf("What should we pack?", "Find places to eat"))
    }

    private fun party(t: String, k: Kind): Answer {
        val kids = has(t, children) || has(t, "\\b(turning|turns) ([1-9]|1[0-2])\\b")
        return Answer(if (k == Kind.QUESTION) Kind.PREP else k, "You're planning a party.", "A plan to start from",
            listOf(Section("Settle these first", listOf(if (kids) "The day, and when it starts and ends. Two to three hours is enough for children." else "The day, and when it starts and ends. Two to three hours is enough.", "How many people. Everything else follows from that number.", "Where: at home, a park, or a place that does the work for you.", "What you can spend in all.")),
                Section("The list", listOfNotNull("Food and drinks: something easy to hold, water, and one thing for people who don't eat meat or nuts", "Cake, candles, a lighter and a knife", "Plates, cups, napkins, trash bags", "Music", if (kids) "Two games and a table for drawing; short ones, one after another" else "Somewhere for coats and somewhere to sit", if (kids) "Small bags to take home, if you want them" else null)),
                Section("On the day", listOf("Set out the table and drinks an hour before.", "Cake about two thirds of the way through, while everyone is still there.", "Ask one friend to take the photos."))),
            listOf(Step("Pick the day and write down who's coming", 15), Step("Send the invitation, with a day to answer by", 10), Step("Order or plan the cake and the food", 20), Step("Buy the plates, drinks and candles", 30)),
            "Choose the day and send the invitation today. That is the step everything else waits for.",
            followUps = listOf("Write the invitation", "What food should I make?"))
    }

    private fun landlord(k: Kind) = Answer(k, "Something in your home isn't being put right.", "Get it in writing, then go one step up",
        listOf(Section("Right now", listOf("Take photos and note the dates: when it started, when you told them, what they answered.", "Tell them again in writing, even if you've called: what's broken, since when, and a day you need it fixed by.", "Keep paying the rent. Stopping it can be used against you in many places.")),
            Section("If nothing happens", listOf("Read the repairs part of your lease.", "Ask your city or council's housing office for an inspection. No heat, no water or a danger usually counts as urgent.", "A local tenants' group or free legal aid can tell you what your area allows, before you pay for anything yourself."))),
        listOf(Step("Take the photos and write down the dates", 10), Step("Send the message below", 5), Step("Look up your city's housing or tenant help line", 10)),
        "Send the message today, so the clock starts. If you have no heat in winter or someone could get hurt, call the housing office today as well.",
        rewrite = "Hello, I'm writing about [what is broken] at [address]. It has been like this since [date], and I first told you on [date]. Please have it repaired by [date], and tell me when someone will come. Thank you.",
        followUps = listOf("What if they don't answer?"), caution = "General guidance, not legal advice. Rules differ by place.")

    private fun dispute(k: Kind) = Answer(k, "A company or a person isn't putting something right.", "Ask clearly, once, in writing",
        listOf(Section("Get your proof together", listOf("The receipt or order number, the date and what you paid.", "Photos, and every message so far.", "What was promised: the advert, the warranty or the returns page.")),
            Section("If they say no", listOf("Ask for a manager or their complaints team, and give them a date.", "If you paid by card, ask your bank to dispute the payment. There is a time limit, so don't wait for months.", "Then your consumer office or small claims court."))),
        listOf(Step("Find the receipt and the messages", 10), Step("Send the message below", 5), Step("Put the date you gave them in your calendar", 2)),
        "Say what you want (a refund, a repair or a new one) and by when. One clear message works better than five angry ones.",
        rewrite = "Hello, I bought [what] on [date], order [number], for [amount]. The problem is [problem]. I would like [a refund / a repair / a replacement] by [date]. The receipt and photos are attached. Thank you.",
        followUps = listOf("What if they don't answer?"), caution = "General guidance, not legal advice. Rules differ by place.")

    /** "Rewrite: …", "Reply to …", "Write a message to my boss that I'm ill": a draft to finish, their own words kept. */
    private fun message(t: String): Answer {
        val quoted = Regex("[:\"“]\\s*(.{4,})$", RegexOption.DOT_MATCHES_ALL).find(t)?.groupValues?.get(1)?.trim(' ', '"', '”', '“')
        val about = quoted ?: t.replace(Regex("(?i)^(please\\s+)?(write|reply|respond|re-?word|rewrite|rephrase|make|fix)\\s*(a|an|me a|to|this|my|it)?\\s*(short |polite |nice )?(message|email|text|note|reply)?\\s*(to|for)?\\s*"), "").trim()
        val body = about.trim().trimEnd('.', ' ').let { if (it.isEmpty()) "[what you want to say]" else ThinkBrain.capFirst(it) }
        return Answer(Kind.MESSAGE, "You want to get a message right.", "A draft to finish", listOf(Section("What makes it land", listOf("Say what you want in the first line.", "One reason is enough. Leave out the history.", "End with what happens next, or a day to answer by."))),
            recommendation = "Fill in what's missing, read it once out loud, then send it.", rewrite = "Hi, $body. Does that work for you?",
            variants = listOf(ThinkBrain.Variant("Friendly", "Hi! $body. Let me know if that works for you. Thank you!"), ThinkBrain.Variant("Short", "$body. OK?"), ThinkBrain.Variant("Formal", "Hello,\n\n$body.\n\nPlease let me know if you have any questions.\n\nKind regards,")), followUps = emptyList())
    }

    private fun meal(t: String): Answer {
        val got = listOf("eggs", "chicken", "rice", "pasta", "potato", "tofu", "beans", "spinach", "onion", "cheese", "bread", "tomato", "fish", "beef", "lentils", "carrot").filter { has(t, "\\b$it") }
        fun any(vararg w: String) = w.any { it in got }
        val ideas = listOfNotNull(
            if (any("rice")) "Fried rice: cold rice, an egg, any vegetables, soy sauce. 15 minutes." else null,
            if (any("pasta")) "Pasta with what's there: fry onion or garlic, add the vegetables, a spoon of the pasta water, cheese on top. 20 minutes." else null,
            if (any("eggs")) "Omelette or frittata: fry the vegetables first, pour the eggs over, lid on. 12 minutes." else null,
            if (any("beans", "lentils")) "A pot of beans: onion, tomato, spices, simmer. Eat it with rice or bread. 25 minutes." else null,
            if (any("chicken", "fish", "tofu", "potato", "carrot")) "One tray: cut everything the same size, oil, salt, hot oven (200 °C / 400 °F). Fish 15 minutes, tofu 25, chicken and potato 35 to 45." else null,
            if (any("bread", "cheese")) "Toasties: bread, cheese and anything left over, in a pan with a lid. 10 minutes." else null)
            .ifEmpty { listOf("Fried rice or noodles: any vegetables, an egg, soy sauce. 15 minutes.", "Omelette: eggs and whatever is in the fridge. 12 minutes.", "One tray: vegetables and something to go with them, oil, salt, hot oven. 40 minutes.") }
        return Answer(Kind.RECIPE, if (got.isEmpty()) "You want something to cook." else com.handytools.app.I18n.f("You have %@.", got.joinToString(", ") { com.handytools.app.I18n.t(it) }), "Easy ways to use it", listOf(Section("Pick one", ideas.take(4)), Section("Good to know", listOf("Chicken is done when no pink is left and the juices run clear (74 °C / 165 °F inside).", "Taste for salt at the end, and add something sour: lemon or vinegar."))),
            recommendation = "Take the first one. It uses the most of what you have.")
    }

    private fun howLong(k: Kind) = Answer(k, "You want to know how long this will take.", "Work it out in two minutes",
        listOf(Section("How to guess well", listOf("Cut it into parts you could finish in one go, and give each a time.", "Add them up, then add half again. Things nearly always take longer than they look.", "If you've done it before, last time's real number beats any guess."))),
        listOf(Step("Do the first part now with a timer running", 15), Step("Multiply by how many parts are left", 2)),
        "Time the first part. After that you know, instead of guessing.")

    private fun prep(t: String): Answer {
        val interview = has(t, "\\binterview\\b"); val doctor = has(t, "\\b(appointment|doctor|dentist|surgery|hospital)\\b"); val exam = has(t, "\\b(exam|test|final)s?\\b"); val talk = has(t, "\\b(meeting|presentation|speech|talk)\\b")
        val what = when {
            interview -> listOf("Three things you've done that fit the job, each as a short story: the problem, what you did, how it ended.", "Read their website for ten minutes, and note two questions to ask them.", "Know your answer to \"tell me about yourself\" (one minute) and to what you'd like to be paid.")
            doctor && com.handytools.app.tools.health.HealthTools.ON -> listOf("Your three questions, most important first.", "What you feel, since when, and what makes it better or worse.", "The names and doses of what you take, your insurance card and ID.")
            exam -> listOf("The topics that count most, from the outline or old papers. Start with the ones you know least.", "Practise questions with the book closed. Reading it again helps much less.", "What you may bring, where it is and when.")
            talk -> listOf("The one thing people should remember. Say it first and last.", "Three points, not ten. One example each.", "The question you hope nobody asks, and your answer.")
            else -> listOf("What has to be true for this to go well? Write down three things.", "What you need to bring, and what needs booking or printing.", "The one thing most likely to go wrong, and what you'd do.")
        }
        return Answer(Kind.PREP, "You're getting ready for something.", "What to have ready", listOf(Section("Get ready", what), Section("The day before", listOf("Lay out your things and charge your phone.", "Check the way there, and leave 15 minutes early.", "Stop in time to sleep."))),
            listOf(Step("Write down the three points above in your own words", 20), Step("Say it out loud once, to a person or a mirror", 10), Step("Put what you need by the door", 5)), "Do the first step today. The rest is easier after it.")
    }

    private fun idea(k: Kind) = Answer(k, "You have an idea and want to give it a shape.", "Make it small enough to try",
        listOf(Section("Four lines that make it real", listOf("Who is it for? Name one real person.", "What will they be able to do that they can't do now?", "What is the smallest version you could show them this week?", "How will you know it worked?"))),
        listOf(Step("Write the four answers, one line each", 10), Step("Show them to the person you named and ask what's missing", 15), Step("Make the smallest version", 60)),
        "Show it to one person before you build more. Their first question tells you what to do next.")

    /** The iPhone's own answer when it has no model. */
    private fun help(text: String): Answer {
        if (has(text, "\\bbull(y|ied|ies|ying)\\b")) {
            val child = has(text, "\\b(kid|kids|child|children|son|daughter|boy|girl|teen|teenager|school)\\b")
            return Answer(Kind.QUESTION, if (child) "Your child is being bullied, and you want to help." else "Someone is being bullied, and you want to know what to do.", "What helps most with bullying",
                listOf(Section("Right now", listOf("Listen calmly and tell them it's not their fault. Thank them for telling you.", "Ask what happened, who was involved, where and when. Write it down with dates.", "Keep screenshots of any messages or posts. Don't reply to the bully.")),
                    Section("With the school", listOf("Ask for a meeting with the teacher or head of year. Bring your notes.", "Ask what the school will do, and when you'll hear back. Follow up in writing.", "If nothing changes, take it to the principal, then the school board."))),
                listOf(Step("Talk with your child somewhere calm and just listen", 15), Step("Write down what happened, with dates and names", 10), Step("Email the school to ask for a meeting", 10)),
                "Start with a calm talk tonight, then contact the school tomorrow with what you've written down. If your child is hurt, threatened or scared to go to school, call the school today.",
                followUps = listOf("What should I say to the teacher?", "How do I help my child feel safe?"), caution = "If anyone is in danger right now, call your local emergency number.")
        }
        return Answer(Kind.QUESTION, "You want to know what to do about a hard situation.", "Steps that usually help",
            listOf(Section("Make it clear", listOf("Write down what's happening in a few lines: what, who, since when.", "Write the outcome you want. That tells you the next step.")),
                Section("Get help", listOf("Think of one person who can do something about it, and one who can support you.", "Tell them today. Problems shared get smaller."))),
            listOf(Step("Write down what's happening and what you want to happen", 10), Step("Pick the one person who can help most, and contact them", 10)),
            "Do the smallest useful step today. You can ask again with more detail for a fuller answer.",
            followUps = listOf("Who should I talk to about this?", "What should I say first?"))
    }

    /** A fact to look up. The phone has no model to explain it, so it says so and opens the search with the words already in it. */
    private fun question(text: String, k: Kind) = Answer(k, com.handytools.app.I18n.f("You asked: “%@”", text.take(160) + (if (text.length > 160) "…" else "")), "This is one to look up",
        listOf(Section("Why", listOf("Tenzy works on your phone and doesn't make up facts. For this one, a search gives you a real answer with its source."))),
        recommendation = "Tap below: your question is already filled in.", needsModel = true, web = text.trim().take(300))
}

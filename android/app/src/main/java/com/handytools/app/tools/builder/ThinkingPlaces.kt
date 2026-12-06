package com.handytools.app.tools.builder

/**
 * 5 Dec (Manan, on iPhone): "find live games I can take my son to and a nice vegetarian restaurant" came back as a
 * one-item to-do list. Looking for somewhere to go is its own job: the kinds of places, searched near the person in
 * Maps. Same rules as the iPhone's ThinkBrain.placeQueries / isPlaces. Pure, JVM-tested.
 */
object ThinkingPlaces {
    private val table: List<Pair<Regex, List<String>>> = listOf(
        r("""\b(live )?(games?|match(es)?|sports?|baseball|basketball|football|soccer|hockey|cricket)\b""") to listOf("Sports bar", "Stadium"),
        r("""\b(vegetarian|vegan|veggie)\b.{0,30}\b(restaurants?|food|place|dinner|lunch)\b""") to listOf("Vegetarian restaurant"),
        r("""\b(restaurants?|dinner|lunch|brunch|somewhere to eat|place to eat|food)\b""") to listOf("Restaurant"),
        r("""\b(coffee|cafe|café)\b""") to listOf("Coffee"),
        r("""\b(parks?|playgrounds?|trails?|hike|hiking)\b""") to listOf("Park"),
        r("""\b(movies?|cinema|film)\b""") to listOf("Movie theater"),
        r("""\b(museums?|zoo|aquarium)\b""") to listOf("Museum", "Zoo"),
        r("""\b(bowling|arcade|trampoline|mini ?golf|go ?karts?|laser tag)\b""") to listOf("Bowling", "Arcade"),
        r("""\b(live music|concerts?|gigs?|shows?)\b""") to listOf("Live music"),
        r("""\b(kids?|son|daughter|children|family|toddler)\b.{0,40}\b(fun|out|play|activit|things to do)|\bthings to do\b""") to listOf("Family fun"),
        r("""\b(grocer|supermarket)""") to listOf("Grocery store"),
        r("""\b(pharmacy|chemist)\b""") to listOf("Pharmacy"),
        r("""\b(gas station|petrol|fuel)\b""") to listOf("Gas station"),
    )
    private val ask = r("""\b(find|look(ing)? for|search|where (can|could|should|to|is)|near( me| by|by)?|around (here|me)|take (my|the|our) |go out|outing|day out|places? to|things to do|recommend)""")
    private val taskVerbs = listOf("call", "buy", "email", "pick up", "drop off", "finish", "book", "clean", "pay", "send", "schedule", "fix",
        "order", "return", "cook", "wash", "file", "submit", "renew", "cancel", "meet", "write", "pack", "gym", "groceries")
    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    fun queries(text: String): List<String> {
        val out = mutableListOf<String>()
        for ((re, qs) in table) if (re.containsMatchIn(text)) for (q in qs) if (q !in out) out += q
        if ("Vegetarian restaurant" in out) out.remove("Restaurant")
        return out.take(5)
    }

    /** It's a request for places, not a to-do list ("Call mom, buy groceries and pay rent today" stays a list). */
    fun isPlaces(text: String): Boolean {
        val verbs = taskVerbs.count { Regex("""\b""" + Regex.escape(it), RegexOption.IGNORE_CASE).containsMatchIn(text) }
        return queries(text).isNotEmpty() && ask.containsMatchIn(text) && verbs < 2
    }


    /** 6 Dec (Manan): a sentence must never be chopped into a to-do list. Only a real list counts: several short
     * lines, three or more short comma pieces, a "to do:" lead, two or more task verbs, or a short line that starts
     * with one ("call the dentist"). Same rule as iOS ThinkBrain.kind. */
    fun isTaskList(text: String): Boolean {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return false
        if (Regex("""^(to ?do|todo|my list|list:|things to do)""").containsMatchIn(t)) return true
        val lines = t.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size >= 2 && lines.all { it.split(" ").size <= 10 }) return true
        val parts = t.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size >= 3 && parts.all { it.split(" ").size <= 7 }) return true
        val verbs = taskVerbs.count { Regex("""\b""" + Regex.escape(it)).containsMatchIn(t) }
        if (verbs >= 2) return true
        val words = t.split(Regex("""\s+""")).size
        val startsWithVerb = Regex("""^(""" + taskVerbs.joinToString("|") { Regex.escape(it) } + """)\b""").containsMatchIn(t)
        return words <= 8 && startsWithVerb
    }

    /** Maps searches around wherever the phone is. */
    fun mapsUri(query: String): String = "geo:0,0?q=" + java.net.URLEncoder.encode(query, "UTF-8")

    /** Games and shows change every day: today's listings. */
    fun listingsUrl(query: String): String? = when (query) {
        "Sports bar", "Stadium" -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode("live games near me today", "UTF-8")
        "Live music" -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode("live music near me today", "UTF-8")
        else -> null
    }
}

/** Spoken words, cleaned up to read like typing: fillers out, a stumble ("into, into") once. Same as the iPhone's SpeechStream.tidy. */
object SpeechTidy {
    fun tidy(t: String): String {
        var s = Regex("""(?i)\b(um+|uh+|uhm|erm+|hmm+)\b[,.]?\s*""").replace(t, "")
        s = Regex("""(?i)\b(\w+),\s+\1\b""").replace(s, "$1")
        s = Regex("""\s+([,.?!])""").replace(s, "$1")
        s = Regex("""\s{2,}""").replace(s, " ")
        s = Regex(""",\s*,""").replace(s, ",")
        return s.trim()
    }
}

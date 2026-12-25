package com.handytools.app.tools.builder

import com.handytools.app.tools.builder.PlanFill.figures

/**
 * "Describe it": every number, length and count that was said is in the plan, or is named as not included (24 Dec: "one minute" became 30 seconds and
 * "120 words" three sentences, with nothing said). Written as figures or in words, in the app's nine languages. Pure, tested.
 */
internal object PlanNumbers {
    enum class Of(val said: String) {
        SECOND("""seconds?|secs?|s|segundos?|secondes?|sekunden?|second[oi]|सेकंड|सेकेंड|सेकण्ड|秒钟|秒間|秒"""),
        MINUTE("""minutes?|mins?|minutos?|minuten?|minut[oi]|मिनट|分钟|分鐘|分間|分"""),
        HOUR("""hours?|hrs?|horas?|heures?|stunden?|or[ae]|घंटे|घंटा|घण्टे|小时|小時|時間"""),
        SENTENCE("""sentences?|lines?|frases?|oraci[oó]n(?:es)?|l[ií]neas?|phrases?|lignes?|s[aä]tzen?|satz|zeilen?|frasi|righ[ae]|linhas?|वाक्यों|वाक्य|पंक्तियों|句话|句|行|文"""),
        WORD("""words?|palabras?|mots?|w[oö]rtern?|worte?n?|parol[ae]|palavras?|शब्दों|शब्द|个字|個字|文字|字|词"""),
        PAGE("""pages?|p[aá]ginas?|seiten?|pagin[ae]|पन्नों|पन्ने|पेज|पृष्ठ|ページ|页|頁"""),
        DAY("""days?|d[ií]as?|jours?|tagen?|tage?|giorn[oi]|दिनों|दिन|天|日間"""), WEEK("""weeks?|semanas?|semaines?|wochen?|settiman[ae]|हफ़्ते|हफ्ते|सप्ताह|週間|周|星期"""), MONTH("""months?|mes(?:es)?|mois|monate?n?|mes[ei]|m[eê]s|महीने|महीना|か月|个月""");
    }
    private val units = Of.values().joinToString("|") { "(${it.said})" }
    private const val SIDE = """(?: ?(?:first|last|short|long|primer[oa]s?|[uú]ltim[oa]s?|premi[eè]re?s?|derni[eè]re?s?|ersten?|letzten?|prim[ioae]|ultim[ioae]|primeir[oa]s?|kurzen?|courtes?|cort[oa]s?) )?"""
    private val counted by lazy { figures.keys.sortedByDescending { it.length }.joinToString("|") }
    private val written by lazy { Regex("""(?<![\p{L}\p{M}\d])($counted)(?=(?: ?-?)$SIDE(?:$units)(?![\p{L}\p{M}]))""", RegexOption.IGNORE_CASE) }
    private val han by lazy { Regex("""([一二两兩三四五六七八九十]{1,3}|半)(?=个?(?:秒|分钟|分鐘|分間|小时|時間|句|行|页|頁|ページ|天|周|个月|か月|文(?!字|件)))""") }
    private val HALF = Regex("""(?i)\bhalf (?:a |an )?minute\b|\bmedio minuto\b|\b(?:une )?demi-?minute\b|\b(?:eine )?halbe minute\b|\bmezzo minuto\b|\bmeio minuto\b|आधा मिनट|आधे मिनट|半分钟|30秒""")

    /** The request with its written numbers as figures: "one minute" is "1 minute". What is to be written on a picture stays as it is. */
    fun digits(ask: String): String {
        if (PlanComplete.saying(ask) != null) return ask
        var t = HALF.replace(ask) { if (it.value.any { c -> c in '\u4E00'..'\u9FFF' }) "30秒" else if (it.value.any { c -> c in '\u0900'..'\u097F' }) "30 सेकंड" else "30 seconds" }
        t = t.map { ch -> if (ch.isDigit() && ch !in '0'..'9' && ch.code < 0xFF00) ('0' + Character.digit(ch, 10)) else ch }.joinToString("")
        t = lengths(t)
        val from = t
        // "On one page" is how it's laid out, not a count.
        t = written.replace(t) { m -> val n = figures[m.groupValues[1].lowercase()]; if (n == null || n == "1" && Regex("""^ ?-?(?:${Of.PAGE.said})""").containsMatchIn(from.substring(m.range.last + 1).lowercase())) m.value else n }
        t = if (t.any { it in '\u4E00'..'\u9FFF' }) han.replace(t) { m -> hanNumber(m.groupValues[1]) ?: m.value } else t
        return if (ABOUT_FILM.containsMatchIn(t)) sided(t) else t
    }
    private const val LAST = """[uú]ltim[oa]s?|derni[eè]re?s?|letzte[nrsm]?|ultim[ioae]|आख़िरी|आखिरी|आख़री|अंतिम"""
    private const val FIRST = """primer[oa]?s?|premi[eè]re?s?|erste[nrsm]?|prim[ioae]|primeir[oa]s?|पहले|पहला|पहली|शुरुआती"""
    private val SIDED by lazy { Regex("""(?i)(?<![\p{L}\p{M}])(?:($LAST)|($FIRST)) (\d+) ?(?:(${Of.SECOND.said})|(${Of.MINUTE.said}))(?![\p{L}\p{M}])|(?<![\p{L}\p{M}\d])(\d+) (?:($LAST)|($FIRST)) (?:(${Of.SECOND.said})|(${Of.MINUTE.said}))(?![\p{L}\p{M}])|(?:(最後|最后|末尾)|(最初|前|第|开头|開頭|開始))(?:の|的)? ?(\d+) ?(?:(秒間|秒钟|秒)|(分钟|分鐘|分間|分))""") }
    /** Which end is meant, said the same way whatever the language: "la dernière 1 minute" is "last 1 minutes". The wrong end must never be kept. */
    private fun sided(t: String) = SIDED.replace(t) { m -> val g = m.groupValues; val last = g[1] + g[7] + g[11] != ""; val n = g[3] + g[6] + g[13]; val seconds = g[4] + g[9] + g[14] != ""; " ${if (last) "last" else "first"} $n ${if (seconds) "seconds" else "minutes"} " }.replace(Regex(" {2,}"), " ").trim()
    private val MINUTE_ONE = Regex("""(?i)(?<![\p{L}\p{M}\d])(?:(first|last|opening|final|primer|[uú]ltimo|premi[eè]re|derni[eè]re|erste[nr]?|letzte[nr]?|primo|ultimo|primeiro) (?:full )?(minute|minuto)|(पहले|पहला|पहली|आख़िरी|आखिरी|अंतिम) मिनट)(?![\p{L}\p{M}])(?! (?:changes?|deals?|gifts?|plans?|tickets?|offers?|trip|holiday))""")
    private val AND_A_HALF = Regex("""(?i)\b(?:(\d{1,3}|an?|one|two|three|four|five) )?minutes? and a half\b|\b(\d{1,3}|an?|one|two|three|four|five) and a half minutes?\b""")
    private val BOTH by lazy { Regex("""(?i)(?<![\p{L}\d.:])(\d{1,3}) ?-?(?:${Of.MINUTE.said}) ?(?:(?:and|y|et|und|e|और) )?(\d{1,2}) ?-?(?:${Of.SECOND.said})?(?![\p{L}\p{M}\d])""") }
    private val ABOUT_A = Regex("""(?i)\b(only|just|to|down to|under|about|exactly|keep) (?:about |just |only )?an? (minute|second)\b(?! and)""")
    /** "1:30" is a length only where a length is meant: next to first, last, or how far. "At 1:30" is a time of day. */
    private val CLOCK = Regex("""(?i)\b(first|last|only|just|down to|up to|until|till|to|erste[n]?|letzte[n]?|primeros?|[uú]ltimos?|premi[eè]re?s?|derni[eè]re?s?|primi|ultimi|primeiros?) (\d{1,2}):([0-5]\d)(?!\d|:| ?[ap]\.?m)""")
    private val CUTS = Regex("""(?i)(?<![\p{L}\p{M}])(?:re|d[eé])?(?:cort[aáeo]\w*|quit[aáeo]\w*|elimin[aáeo]\w*|borr[aáeo]\w*|coup[eé]\w*|enl[eè]v\w*|retir\w*|supprim\w*|(?:ab|weg|raus)?schneid\w*|entfern\w*|l[oö]sch\w*|tagli\w*|togli\w*|rimuov\w*|remov\w*|tir[ae]\w*|apag\w*)|切|剪|删|去掉|カット|削除|काट|हटा""")
    private val STAYS = Regex("""(?i)(?<![\p{L}\p{M}])(?:s[oó]lo|solamente|qu[eé]da\w*|d[eé]ja\w*|conserv\w*|mant[eé]n\w*|seulement|uniquement|gard\w*|nur|behalt\w*|soltanto|tieni\w*|tenere|apenas|somente|fique|only|just|keep\w*)(?![\p{L}\p{M}])|只|保留|留下|だけ|残|सिर्फ|केवल|रख""")
    private val SIDE_SAID = Regex(""" (first|last) (\d+) (seconds|minutes) """)
    /** "Coupe la dernière minute", "corta el último minuto": kept, or cut off? The verb means both, so it's asked, as in English. */
    fun whichEnd(ask: String): Describe.Said.Ask? { if (!CUTS.containsMatchIn(ask) || STAYS.containsMatchIn(ask)) return null
        val m = SIDE_SAID.find(" " + digits(ask) + " ") ?: return null; val (side, n, unit) = m.destructured; val start = side == "first"
        if (PlanSaid.clauses(ask).size > 1) return null
        return Describe.Said.Ask("Which part do you want to keep?", (if (start) "Keep only that start" else "Keep only that end") to "keep only the $side $n $unit of my video", (if (start) "Cut that start off" else "Cut that end off") to "cut the $side $n $unit off my video") }
    /** The side of the film that was said, for a plan that starts with the other one. */
    fun side(ask: String) = SIDE_SAID.find(" " + digits(ask) + " ")?.groupValues?.get(1) ?: "first"
    private val ABOUT_FILM = Regex("""(?i)videos?|vídeos?|vidéos?|clips?|films?|movies?|reels?|recordings?|grabaci|enregistr|aufnahm|registraz|grava[cç]|वीडियो|動画|ビデオ|视频|影片""")
    /** Lengths people say without a figure ("the first minute"), in two parts ("1 minute 30") or as a clock ("the first 1:30"). */
    private fun lengths(t0: String): String { if (!ABOUT_FILM.containsMatchIn(t0) && !Regex("""(?i)\bminut|मिनट""").containsMatchIn(t0)) return t0
        var t = AND_A_HALF.replace(t0) { m -> val w = m.groupValues[1].ifEmpty { m.groupValues[2] }.lowercase(); val n = w.toIntOrNull() ?: listOf("a", "one", "two", "three", "four", "five").indexOf(w.removeSuffix("n")).coerceAtLeast(1); "${n * 60 + 30} seconds" }
        t = BOTH.replace(t) { m -> val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); if (b > 59) m.value else "${a * 60 + b} seconds" }
        t = MINUTE_ONE.replace(t) { m -> if (m.groupValues[3].isNotEmpty()) "${m.groupValues[3]} 1 मिनट" else "${m.groupValues[1]} 1 ${m.groupValues[2]}" }
        if (ABOUT_FILM.containsMatchIn(t)) { t = ABOUT_A.replace(t) { m -> "${m.groupValues[1]} 1 ${m.groupValues[2]}" }; t = CLOCK.replace(t) { m -> "${m.groupValues[1]} ${m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt()} seconds" } }
        return t }
    private val VAGUE = Regex("""(?i)\b(first|last) (?:(?:a )?couple(?: of)?|(?:a )?few|several|some) (?:seconds?|secs?|minutes?|mins?)\b""")
    /** "The first couple of minutes": how long is asked, and everything else that was said stays in the request. */
    fun howLong(ask: String, last0: Boolean = false): Describe.Said.Ask { val m = VAGUE.find(ask); val last = if (m != null) m.groupValues[1].lowercase() == "last" else last0; val side = if (last) "last" else "first"
        fun with(n: Int) = if (m != null) ask.replaceRange(m.range, "$side $n seconds") else "$ask, keep only the $side $n seconds of the video"
        return Describe.Said.Ask("How much of the video should stay?", (if (last) "The last 30 seconds" else "The first 30 seconds") to with(30), (if (last) "The last minute" else "The first minute") to with(60)) }
    fun vague(ask: String) = VAGUE.containsMatchIn(ask) && ABOUT_FILM.containsMatchIn(ask)
    /** A length was said for a video and couldn't be read ("the first couple of minutes"): it's asked, and the 30 seconds a step starts with never stand in for it. */
    fun unread(ask: String, c: Chain): Boolean { if (c.steps.none { it.block == Block.VIDEO_TRIM }) return false
        val t = digits(ask).lowercase(); if (said(ask).any { !now(ask, it) && seconds(it) != null }) return said(ask).filterNot { now(ask, it) }.mapNotNull { seconds(it) }.distinct().let { it.size > 1 && c.steps.none { s -> s.block == Block.VIDEO_TRIM && s.settings["secs"]?.toDoubleOrNull() in it } }
        val without = said(ask).filter { now(ask, it) }.fold(t) { x, f -> x.replace(f.words.lowercase(), " ") }
        return Regex("""(?<![\p{L}\p{M}])(?:seconds?|secs|minutes?|mins|segundos?|minutos?|secondes?|sekunden?|minuten|second[oi]|minut[oi])(?![\p{L}\p{M}])|सेकंड|मिनट|秒|分钟|分間|(?<!\d)\d{1,2}:[0-5]\d(?!\d| ?[ap]m)""").containsMatchIn(without) }

    private fun hanNumber(s: String): String? { val one = "一二三四五六七八九"; fun d(c: Char) = if (c == '两' || c == '兩') 2 else one.indexOf(c) + 1
        if (s == "半") return null; val at = s.indexOf('十'); return (if (at < 0) s.singleOrNull()?.let { d(it) } else (if (at == 0) 1 else d(s[at - 1])) * 10 + (if (at == s.lastIndex) 0 else d(s[at + 1])))?.takeIf { it > 0 }?.toString() }

    /** One number that was said, with what it counts (null: something else). */
    class Figure(val n: Double, val of: Of?, val words: String, val at: IntRange, val after: String)
    private val NUMBER = Regex("""(?<![a-zA-ZÀ-ɏ\d.,/:#])(\d{1,3}(?:[ ,]\d{3})+(?!\d)|\d+(?:[.,]\d+)?)(?![\d/:]|st\b|nd\b|rd\b|th\b)""")
    fun said(ask: String): List<Figure> { val t = digits(ask); val low = t.lowercase(); return NUMBER.findAll(low).mapNotNull { m ->
        val n = m.value.let { v -> if (Regex("""\d{1,3}(?:[ ,]\d{3})+""").matches(v)) v.filter { it.isDigit() } else v.replace(',', '.') }.toDoubleOrNull() ?: return@mapNotNull null
        val rest = low.substring(m.range.last + 1); val u = Regex("""^ ?-?$SIDE(?:$units)(?![a-zA-ZÀ-ɏ\p{M}])""").find(rest)
        val of = u?.let { Of.values()[it.groupValues.drop(1).indexOfFirst { g -> g.isNotEmpty() }] }
        if (u == null && Regex("""^[a-zA-ZÀ-ɏ]""").containsMatchIn(rest)) return@mapNotNull null       // "3d", "4k", "720p": a name, or read elsewhere
        val next = Regex("""^[ -]?([\p{L}\p{M}%°€£₹$]+)""").find(rest)?.value.orEmpty()
        Figure(n, of, t.substring(m.range.first, m.range.last + 1 + (u?.value?.length ?: next.length)).trim(), m.range, rest) }.toList() }

    private fun seconds(f: Figure): Double? = when (f.of) { Of.SECOND -> f.n; Of.MINUTE -> f.n * 60; Of.HOUR -> f.n * 3600; else -> null }
    private fun days(f: Figure): Double? = when (f.of) { Of.DAY -> f.n; Of.WEEK -> f.n * 7; Of.MONTH -> f.n * 30; else -> null }
    private fun whole(d: Double) = Math.round(d).toString()
    /** How it is now ("my 10 minute video", "mi vídeo de 10 minutos"), not what is wanted. */
    private fun now(ask: String, f: Figure): Boolean { val t = digits(ask).lowercase(); val before = t.substring(0, f.at.first); val after = f.after
        return Regex("""\b(?:my|this|the|these|our|a|an|mi|mis|mon|ma|mes|mein\w*|il mio|la mia|meus?|minhas?) (?:\p{L}+ )?$""").containsMatchIn(before) && Regex("""^(?: ?-?\p{L}+){0,2} (?:$THING)\b""").containsMatchIn(after) && !Regex("""(?:into|to|as|make|want|need|create|make me|get) (?:an? |the )?$""").containsMatchIn(before) ||
            Regex("""(?:$THING) (?:(?:that|which) (?:is|are) |is |of |de |von |di |mit |con )$""").containsMatchIn(before) && f.of != null }
    private const val THING = """photos?|pictures?|images?|pics?|screenshots?|scans?|pdfs?|files?|documents?|videos?|clips?|films?|movies?|recordings?|memos?|receipts?|bills?|invoices?|cards?|sides?|fotos?|im[aá]genes|bilder|dateien|belege?|foto|recibos?|reçus?|tickets?|v[ií]deos?|vidéos?|grabaci[oó]n(?:es)?|enregistrements?|aufnahmen?|registrazion[ei]|grava[cç](?:[aã]o|[oõ]es)|archivos?|fichiers?|songs?|people|kids|friends"""

    /** The plan with each length, count and paper size on the step it belongs to. */
    fun settle(ask: String, c: Chain): Chain {
        val all = said(ask).filterNot { now(ask, it) }; val secs = all.mapNotNull { seconds(it) }.distinct().singleOrNull(); val lines = all.filter { it.of == Of.SENTENCE }.map { it.n }.distinct().singleOrNull(); val d = all.mapNotNull { days(it) }.distinct().singleOrNull()
        val paper = paper(ask); val out = c.copy(steps = c.steps.map { st -> when {
            st.block == Block.VIDEO_TRIM && secs != null && secs >= 1 -> st.with("secs", whole(secs)); st.block == Block.SUMMARIZE && lines != null && lines >= 1 -> st.with("sentences", whole(lines))
            st.block == Block.RETURN_BY && d != null && d >= 1 -> st.with("days", whole(d)); st.block == Block.PHOTO_PDF && paper != null && paper in PAPERS -> st.with("pagesize", paper); else -> st } })
        return if (out.problem() == null) out else c
    }
    private fun Step.with(k: String, v: String) = copy(settings = settings + (k to v))
    private val PAPERS = setOf("a4", "letter")
    private fun paper(ask: String) = Regex("""(?i)\b(a[345]|letter[- ]size|legal[- ]size|us letter)\b(?! ?of\b)""").find(ask)?.value?.lowercase()?.let { if ("letter" in it) "letter" else if ("legal" in it) "legal" else it }

    /** What was said and is nowhere in the plan. [told]: what is named as left out already. */
    fun missing(ask: String, c: Chain, told: List<String>): List<String> {
        val held = c.steps.flatMap { st -> st.settings.values + listOfNotNull(st.only?.label) } + listOfNotNull(c.schedule?.let { "${it.hour} ${it.minute} ${if (it.hour > 12) it.hour - 12 else it.hour}" })
        val numbers = held.flatMap { v -> Regex("""\d+(?:[.,]\d+)?""").findAll(v).mapNotNull { it.value.replace(',', '.').toDoubleOrNull() } }; fun has(n: Double) = numbers.any { kotlin.math.abs(it - n) < 0.006 }
        fun set(k: String) = c.steps.mapNotNull { it.settings[k]?.toDoubleOrNull() }
        val low = digits(ask).lowercase()
        val out = said(ask).filter { f ->
            val before = low.substring(0, f.at.first); val speed = c.steps.filter { it.block == Block.VIDEO_SPEED }.map { TextTidy.speedRate(it.settings["speed"]) }
            !when {
                now(ask, f) -> true
                // Handled by name elsewhere: sizes, speeds, per cent, turns.
                Regex("""^ ?-?(?:%|°|percent|degrees?|x\b|×|times\b|mb|kb|gb|mega\w*|kilo\w*|giga\w*|fps|dpi)""").containsMatchIn(f.after) && (told.any { whole(f.n) in it } || f.after.trimStart(' ', '-').take(1) !in setOf("%", "°")) -> true
                speed.any { kotlin.math.abs(it - f.n) < 0.006 || kotlin.math.abs(1 / it - f.n) < 0.006 } -> true
                seconds(f) != null -> set("secs").any { it == seconds(f) }
                days(f) != null -> set("days").any { it == days(f) } || has(f.n)
                f.of == Of.SENTENCE -> set("sentences").any { it == f.n }
                has(f.n) -> true
                PlanFill.sizes(ask).any { kotlin.math.abs(it - f.n) < 0.006 || kotlin.math.abs(it * 1000 - f.n) < 0.6 } -> true
                c.steps.any { it.block == Block.RESIZE_PHOTO } && (f.n == 35.0 || f.n == 45.0) -> true
                f.n in 1900.0..2100.0 && f.of == null -> true
                // How many things there are to start with, or the name of something.
                f.of == null && Regex("""^(?: \p{L}+){0,2}? (?:$THING)\b|^ ?(?:张|枚|個|个|つ|本|फ़ोटो|फोटो)""").containsMatchIn(f.after) && !Regex("""\b(?:into|to|make|create|get)(?: me)? $""").containsMatchIn(before) -> true
                Regex("""\b(?:iphone|android|windows|galaxy|pixel|version|chapter|room|no\.?|number|apartment|flat|route|page|pages) $""").containsMatchIn(before) -> f.of == Of.PAGE && has(f.n) || f.of == null
                else -> false
            } }.map { it.words }
        val paper = paper(ask)?.takeIf { p -> c.steps.none { it.settings["pagesize"] == p } }?.let { Regex("(?i)$it(?:[- ]size)?").find(ask)?.value }
        return (out + listOfNotNull(paper)).distinct().filter { w -> told.none { w.lowercase() in it.lowercase() } }
    }
}

/** Steps that hand each other what the next one needs, and several things made one. Pure, tested. */
internal object PlanMend {
    private fun reads(k: Kind): List<Block>? = when (k) { Kind.IMAGE, Kind.PHOTO_FILE -> listOf(Block.READ_TEXT); Kind.PDF -> listOf(Block.PDF_TEXT); Kind.AUDIO -> listOf(Block.SPEECH_TEXT); Kind.VIDEO -> listOf(Block.VIDEO_AUDIO, Block.SPEECH_TEXT); else -> null }
    /** What was named is what it starts from: a step that needs words gets them read off it first. [given]: "photo", "pdf", "audio" or "video". */
    fun fit(c: Chain, given: String?): Chain {
        if (c.steps.isEmpty()) return c
        val from = when (given) { "photo" -> Kind.IMAGE; "pdf" -> Kind.PDF; "audio" -> Kind.AUDIO; "video" -> Kind.VIDEO; else -> null }
        var k = if (c.start == Kind.TEXT && from != null) from else c.start; val out = ArrayList<Step>()
        for (st in c.steps) {
            if (st.gives(k) == null && st.block.takes == Kind.TEXT) reads(k)?.let { r -> r.forEach { out += Step(it) }; k = Kind.TEXT }
            out += st; k = st.gives(k) ?: st.block.gives
        }
        val n = c.copy(steps = out); return if (out.size != c.steps.size && n.problem() == null) n else c
    }
    private const val JOIN = """\b(?:join\w*|merg\w*|combin\w*|stitch\w*|glue|together|one after (?:another|the other)|(?:in)?to (?:just )?(?:one|a single)|as one)\b"""
    fun joins(s: String) = Regex(JOIN).containsMatchIn(s)
    /** Several videos made one: the steps for each, then the join. Null when that isn't what was said. */
    fun videos(s: String, c: Chain?): Chain? {
        if (!joins(s) || !Regex("""\b(?:videos|clips|films|movies|reels)\b""").containsMatchIn(s) || Regex("""\b(?:trailer|photos?|pictures?|music|songs?)\b""").containsMatchIn(s)) return null
        if (c != null && c.start == Kind.VIDEO && c.end == Kind.VIDEO) return c.copy(combine = true)
        return if (c == null) Chain(java.util.UUID.randomUUID().toString(), com.handytools.app.I18n.t("Join videos"), emptyList(), combine = true) else null
    }
    /** The page made for joining the rest: photos side by side, screenshots, recordings. */
    fun page(s0: String, ask: String): String? { val s = s0 + " | " + ask.lowercase(); return if (!joins(s) || Regex("""\bpdfs?\b""").containsMatchIn(s)) null else when { Regex("""\bscreen ?shots?\b""").containsMatchIn(s) -> "stitch"; Regex("""\b(?:photos|pictures|images|pics)\b""").containsMatchIn(s) -> "collage"
        Regex("""\b(?:recordings|voice (?:memos|notes)|songs|audios|audio files|sounds)\b""").containsMatchIn(s) -> "audiomix"; else -> null } }
}

/** A plan never says a step is missing that it has. Pure, tested over every kind of plan. */
internal object PlanHeld {
    private val tongues by lazy { TextTidy.LANGUAGES.joinToString("|") { it.second.lowercase() } }
    /** "A menu in French … in English": the language it's written in is where the translating starts, not a part left out. */
    fun source(said: String, plain: String, c: Chain): Boolean {
        val m = Regex("^(?:in|from) ($tongues)$").find(said.trim().removeSurrounding("“", "”").trim().lowercase()) ?: return false; val name = m.groupValues[1]
        val into = c.steps.firstOrNull { it.block == Block.TRANSLATE }?.settings?.get("to") ?: return false; if (TextTidy.LANGUAGES.firstOrNull { it.first == into }?.second?.lowercase() == name) return false
        return Regex("\\b(?:menus?|signs?|letters?|texts?|pages?|books?|labels?|notes?|notices?|articles?|e-?mails?|messages?|recipes?|instructions|manuals?|photos?|pictures?|screenshots?|documents?|pdfs?|recordings?|videos?|clips?|receipts?|bills?|words|writing|speech|something|anything|it|that)(?: (?:is|are|was|that is|which is|written|spoken|printed))* (?:in|from) $name\\b").containsMatchIn(plain.lowercase())
    }
    /** Whether the part [said] (in the person's words, between quotes) is wholly in [c]: every job it names is a step or how the plan ends, and nothing else in it is left over. */
    fun has(said: String, c: Chain): Boolean {
        val part = said.trim().removeSurrounding("“", "”").trim(); if (part == said.trim() || part.isEmpty()) return false
        val plain = PlannerWords.tidy(PlanReader.english(part)).lowercase()
        if (PlanDont.parts(part).isNotEmpty() || PlanNumbers.missing(part, c, emptyList()).isNotEmpty()) return false
        val made = c.combine || c.collage || c.gif || c.versus || c.flipbook || c.onePage
        val jobs = PlanReader.read(plain).jobs.map { it.block }.toSet() - PlanReader.read(PlanProof.given(plain) ?: "thing").jobs.map { it.block }.toSet()
        val joins = PlanMend.joins(plain) && made; if (jobs.isEmpty() && !joins) return false
        val rest = PlanFill.unexplained(plain, c, emptyList()).filterNot { joins && Regex("join\\w*|merg\\w*|combin\\w*|stitch\\w*|glue|together|single|both|two|three|all|these|those|another|other|after|one").matches(it) }
        return jobs.all { b -> c.steps.any { it.block == b } } && rest.isEmpty()
    }
}

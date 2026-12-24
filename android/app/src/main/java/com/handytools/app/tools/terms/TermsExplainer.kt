package com.handytools.app.tools.terms

import android.content.Context
import com.handytools.app.tools.ai.OnDeviceAI
import java.io.File
import java.text.BreakIterator
import java.util.Locale

/**
 * What Am I Agreeing To? (twin of iOS TermsExplainer): terms, privacy policies and "we've updated our terms" emails in
 * plain words. A rules scanner finds the clauses that matter most and quotes them, on every phone; the phone's own AI
 * (where it has one) writes the plain-words version on top. Keeps the version you last checked for each company and
 * shows what changed. Never legal advice.
 */
object TermsExplainer {

    data class Flag(val id: String, val title: String, val meaning: String, val watch: Boolean, val quote: String, val deadlineDays: Int? = null)
    data class Rule(val id: String, val pattern: Regex, val title: String, val meaning: String, val watch: Boolean)

    private fun r(id: String, p: String, title: String, meaning: String, watch: Boolean) = Rule(id, Regex(p, RegexOption.IGNORE_CASE), title, meaning, watch)

    val rules: List<Rule> = listOf(
        r("arbitration", """\barbitrat(e|ion|or)\b""", "Disputes go to private arbitration, not court",
            "If something goes wrong, you usually can't take them to court. A private arbitrator decides, and the decision is hard to appeal.", true),
        r("classaction", """\bclass[- ]action\b|\bclass, collective\b|\brepresentative (action|proceeding)\b""", "You give up joining group lawsuits",
            "You can't team up with other customers to sue them together. Each person has to bring their own claim.", true),
        r("optout", """\bopt[- ]?out\b""", "There's a way to opt out",
            "You can say no to part of this, usually by a deadline. Look for how in the terms.", false),
        r("autorenew", """\bauto(matic(ally)?)?[- ]?renew|\brenews? automatically\b|\brecurring (charge|payment|billing)s?\b""", "It renews and charges you automatically",
            "You'll keep paying until you cancel. Set a reminder before the renewal date if you might not want it.", true),
        r("price", """\b(change|increase|raise|adjust|modify)\b[^.]{0,50}\b(prices?|pricing|subscription (fee|price|cost)|fees)\b|\b(prices?|pricing|subscription fees?)\b[^.]{0,40}\b(may|can|will|could)\b[^.]{0,20}\b(change|increase|go up|rise)""", "They can raise the price",
            "What you pay can go up later. Watch for their notice, and cancel before the new price starts if it's too much.", true),
        r("fees", """\b(fee|fees|surcharge|penalty|late charge)\b""", "There are fees",
            "Some actions cost money. Check which ones apply to how you use it.", true),
        r("nofund", """\bnon-?refundable\b|\bno refunds?\b|\brefunds? (are|will) not\b""", "No refunds",
            "Once you pay, you may not get money back, even if you stop using it.", true),
        r("continueuse", """\b(by continuing to use|continued use|continuing to access|if you continue to use)\b""", "Keep using it and you've said yes",
            "You don't have to click anything. Just using it after the change date counts as agreeing.", true),
        r("changeanytime", """\bmay (change|modify|amend|update|revise)\b[^.]{0,80}\b(terms|policy|policies|agreement|at any time|from time to time)\b""", "They can change the rules later",
            "These terms aren't fixed. They can update them, usually with notice like this email.", false),
        r("sell", """\bsell (your )?(personal )?(data|information)\b|\bsale of (your )?personal information\b""", "Your information may be sold",
            "They may sell details about you to other companies. Check for a 'Do not sell my information' setting.", true),
        r("share", """\bshare\b[^.]{0,80}\b(third[- ]part(y|ies)|partners|affiliates|advertis)""", "Your information is shared with other companies",
            "Details about you can go to partners, advertisers or related companies, not just this one.", true),
        r("ads", """\b(targeted|personali[sz]ed|interest-based) (ads|advertising)\b|\bcookies?\b|\btracking technolog""", "Used for ads and tracking",
            "What you do can be used to pick the ads you see. Many apps let you turn this off in privacy settings.", false),
        r("aitraining", """\btrain(ing)?\b[^.]{0,40}\b(models?|artificial intelligence|machine learning|\bAI\b)|\bmachine learning\b|\bgenerative AI\b""", "Your content may train their AI",
            "What you write or upload could be used to improve their AI. Look for a setting to opt out.", true),
        r("license", """\b(worldwide|royalty[- ]free|perpetual|irrevocable|sublicensable)\b[^.]{0,80}\blicen[cs]e\b""", "They can use what you post",
            "You keep ownership, but you give them broad rights to copy, show and share what you upload.", true),
        r("terminate", """\b(suspend|terminate|close|disable)\b[^.]{0,60}\baccount\b[^.]{0,80}\b(any time|any reason|sole discretion|without notice)\b""", "They can close your account at any time",
            "They can shut your account, sometimes without warning. Keep your own copies of anything important.", true),
        r("liability", """\blimitation of liability\b|\bnot (be )?liable\b|\b(maximum|aggregate|total) liability\b""", "What they owe you is limited",
            "If something goes wrong, the most they'll pay you back is capped, often at what you paid them.", false),
        r("law", """\bgoverned by the laws? of\b""", "Which place's laws apply",
            "Disputes follow the laws of the place named, which may not be where you live.", false),
        r("money", """\b(APR|annual percentage rate|interest rate|variable rate|minimum payment)\b""", "Interest and payment rules",
            "There are rules on interest or minimum payments. The numbers matter if you carry a balance.", true),
        r("insured", """\b(FDIC|not (bank )?insured|pass-through (deposit )?insurance)\b""", "Whether your money is insured",
            "This says whether the money you keep there is protected if the company fails. Read this part closely.", true),
        r("sensitive", """\b(biometric|face(print| geometry)|fingerprint|precise location|health data|voiceprint)\b""", "Sensitive details are collected",
            "They collect very personal details like your face, fingerprint, exact location or health. Check what you can switch off.", true),
        r("cancel", """\bcancel\b[^.]{0,60}\b(at least|before|prior to|within)\b[^.]{0,20}\b\d+\s*(days?|hours?)\b""", "A deadline to cancel",
            "To avoid the next charge you must cancel by a set time. Note the date.", true),
    )

    fun sentences(text: String): List<String> {
        val out = ArrayList<String>()
        // Line breaks end a sentence too (an email's subject, a sign-off).
        for (para in text.split('\n')) {
            val it = BreakIterator.getSentenceInstance(Locale.getDefault()); it.setText(para)
            var start = it.first(); var end = it.next()
            while (end != BreakIterator.DONE) {
                val s = para.substring(start, end).trim()
                if (s.length > 3) out += s
                start = end; end = it.next()
            }
        }
        return out
    }

    /** Every rule that matches, once each, with the first sentence it matched. Worth-a-second-look ones first. */
    fun flags(text: String): List<Flag> {
        val ss = sentences(text)
        val out = ArrayList<Flag>()
        for (r in rules) {
            val s = ss.firstOrNull { r.pattern.containsMatchIn(it) } ?: continue
            out += Flag(r.id, r.title, r.meaning, r.watch, s.take(320), if (r.id == "optout" || r.id == "cancel") days(s) else null)
        }
        if (out.any { it.id == "continueuse" }) out.removeAll { it.id == "changeanytime" }
        // "We may change our fees" is one thing, not two.
        out.firstOrNull { it.id == "price" }?.let { p -> out.removeAll { it.id == "fees" && it.quote == p.quote } }
        return out.sortedBy { if (it.watch) 0 else 1 }
    }

    fun days(s: String): Int? = Regex("""\b(\d{1,3})\s*(calendar |business )?days?\b""").find(s)?.groupValues?.get(1)?.toIntOrNull()

    /** An email that only announces terms and points to them, without the terms themselves. */
    fun isJustANotice(text: String): Boolean {
        if (text.length >= 3_000) return false
        val low = text.lowercase()
        val announces = Regex("""\b(review|updated?|changes? to|changing|new version of|annual review)\b[^.]{0,60}\b(terms|policy|policies|agreement)""").containsMatchIn(low) ||
            Regex("""\b(terms|policy|policies|agreement)s?\b[^.]{0,40}\b(have|has|are|is|will be) (changed|changing|updated|updating)""").containsMatchIn(low)
        val substance = listOf("arbitrat", "liable", "liability", "governed by", "indemnif", "warrant").count { low.contains(it) }
        return announces && substance == 0
    }

    /** The company the text is about: a name ending in LLC/Inc./Ltd…, else the "Your X account" name. */
    fun company(text: String): String? {
        Regex("""\b([A-Z][\w&.'-]*(?: [A-Z][\w&.'-]*){0,4}) (LLC|L\.L\.C\.|Inc\.?|Ltd\.?|Limited|Corp\.?|Corporation|GmbH|PLC|N\.A\.)""").find(text)?.let { return it.value.trim() }
        Regex("""\b[Yy]our ([A-Z][\w+]*(?: [A-Z][\w+]*){0,2}) (account|subscription|card|membership)\b""").find(text)?.let { m ->
            val words = m.value.split(" ").drop(1).dropLast(1)
            if (words.isNotEmpty()) return words.joinToString(" ")
        }
        return null
    }

    fun key(company: String): String = company.lowercase()
        .replace(Regex("""\b(llc|inc|ltd|limited|corp|corporation|gmbh|plc|n\.a)\.?\b"""), "")
        .split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }.joinToString("-")

    /** Sentences added and removed since the saved version (spacing and case changes don't count). */
    fun changes(old: String, new: String): Pair<List<String>, List<String>> {
        fun norm(s: String) = s.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        val a = sentences(old); val b = sentences(new)
        val oldSet = a.map(::norm).toSet(); val newSet = b.map(::norm).toSet()
        return b.filter { norm(it) !in oldSet } to a.filter { norm(it) !in newSet }
    }

    /** What the AI reads: flagged sentences first, then the opening, up to [limit] characters. */
    fun excerpt(text: String, limit: Int = 6_000): String {
        val ss = sentences(text)
        val used = HashSet<Int>()
        val picked = ArrayList<String>()
        ss.forEachIndexed { i, s -> if (rules.any { it.pattern.containsMatchIn(s) }) { picked += s; used += i } }
        val sb = StringBuilder()
        for (s in picked + ss.take(12).filterIndexed { i, _ -> i !in used }) {
            if (sb.length + s.length + 1 > limit) break
            sb.append(s).append('\n')
        }
        return if (sb.isEmpty()) text.take(limit) else sb.toString()
    }

    data class Explanation(
        val company: String?, val whatItIs: String, val agreeing: List<String>, val forYou: List<String>, val actions: List<String>,
        val flags: List<Flag>, val byAI: Boolean, val noticeOnly: Boolean, val changed: Pair<Int, Int>?,
        /** The phone's AI was given the parts that matter most, not every word. */ val chosen: Boolean = false,
    )

    private const val INSTRUCTIONS = "You explain terms of service, privacy policies, account agreements and \"we've updated our terms\" emails to ordinary people. " +
        "Use short, warm, plain sentences anyone can follow. Explain what each point means in real life (money, privacy, rights). " +
        "Say only what the text says; never invent fees, dates or rules. If the text doesn't say what changed, say that plainly. " +
        "Don't tell people what to decide and don't give legal advice."

    private const val FORMAT = "Answer in exactly this layout, nothing else:\n" +
        "WHAT: two or three short sentences on what this is and who it's from\n" +
        "AGREE:\n- one short sentence per point you're agreeing to or that changes (up to 6)\n" +
        "YOU:\n- one short sentence per way it affects you, starting with 'You' (up to 4)\n" +
        "DO:\n- practical things to do now, or nothing (up to 3)"

    /** The AI's layout read back; null when it didn't follow it. */
    fun parse(answer: String): Triple<String, List<List<String>>, Boolean>? {
        var what = ""; val lists = List(3) { ArrayList<String>() }; var cur = -1
        for (raw in answer.lines()) {
            val l = raw.trim().removePrefix("**").removeSuffix("**").trim()
            when {
                l.startsWith("WHAT:", true) -> { what = l.substringAfter(":").trim(); cur = -2 }
                l.startsWith("AGREE", true) -> cur = 0
                l.startsWith("YOU:", true) || l.equals("YOU", true) -> cur = 1
                l.startsWith("DO:", true) || l.equals("DO", true) -> cur = 2
                l.startsWith("-") || l.startsWith("•") || l.startsWith("*") -> if (cur >= 0) l.drop(1).trim().takeIf { it.isNotEmpty() }?.let { lists[cur] += it }
                cur == -2 && l.isNotEmpty() -> what = (what + " " + l).trim()
            }
        }
        return if (what.isEmpty()) null else Triple(what, listOf(lists[0].take(6), lists[1].take(4), lists[2].take(3)), true)
    }

    /** The rules first, then the phone's AI on top when it has one. Always returns an answer. */
    suspend fun explain(text: String, previous: String?, tr: (String) -> String): Explanation {
        val flags = flags(text)
        val notice = isJustANotice(text)
        val who = company(text)
        var changed: Pair<Int, Int>? = null
        var source = text
        if (!previous.isNullOrEmpty()) {
            val (added, removed) = changes(previous, text)
            changed = added.size to removed.size
            if (added.isNotEmpty()) source = "New or changed parts:\n" + added.joinToString("\n") + "\n\nThe rest:\n" + text
        }
        val clues = flags.joinToString("\n") { "- ${it.title}: ${it.quote}" }
        val prompt = (if (notice) "This is only an email announcing terms; it links to them but doesn't include them.\n" else "") +
            (if (clues.isEmpty()) "" else "Important clauses found:\n$clues\n\n") + "Text:\n" + excerpt(source, 4_000) + "\n\n" + FORMAT
        val lang = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH).ifEmpty { "English" }
        val ai = OnDeviceAI.ask("$INSTRUCTIONS Write your answer in $lang.", prompt, 30_000)?.let { parse(it) }
        if (ai != null) return Explanation(who, ai.first, ai.second[0], ai.second[1], ai.second[2], flags, true, notice, changed, chosen = source.length > 4_000)
        return fallback(flags, notice, who, changed, legal(text), tr)
    }

    /** Words that terms, policies and contracts are made of. */
    fun legal(text: String): Boolean = Regex("""(?i)\b(terms|agreement|policy|policies|contract|conditions|hereby|herein|liab(?:le|ility)|arbitration|subscription|auto-?renew\w*|governing law|licen[sc]e|consent|you agree)\b""").findAll(text).map { it.value.lowercase() }.toSet().size >= 2

    /** Without a model: the same cards, from the clauses the rules found. */
    fun fallback(flags: List<Flag>, notice: Boolean, company: String?, changed: Pair<Int, Int>?, legal: Boolean = true, tr: (String) -> String): Explanation {
        val lead = company?.let { "$it: " } ?: ""
        val what = lead + tr(when {
            notice -> "A reminder about the terms and policies. This email doesn't say what's in them or what changed; that's behind the link in the email."
            flags.isEmpty() && !legal -> "This doesn't read like terms or a contract, and nothing in it looks like a clause to worry about."
            flags.isEmpty() -> "Terms from a company. Tenzy didn't find any of the clauses people most often regret, but read anything about money closely."
            else -> "Terms from a company. Here are the parts that matter most, in plain words."
        })
        val agreeing = flags.take(8).map { tr(it.title) }
        var forYou = flags.filter { it.watch }.take(4).map { tr(it.meaning) }
        if (forYou.isEmpty() && notice) forYou = listOf(tr("You agree to the terms by keeping on using the service, even if you never open them."))
        val actions = ArrayList<String>()
        if (notice) actions += tr("Open the link in the email, then share that page to Tenzy to see what's in it.")
        flags.firstOrNull { it.id == "optout" }?.let { o ->
            actions += tr("You can opt out.") + (o.deadlineDays?.let { " " + tr("You have %d days.").replace("%d", it.toString()) } ?: "")
        }
        if (flags.any { it.id == "autorenew" || it.id == "cancel" }) actions += tr("Note the renewal or cancel-by date in your calendar.")
        return Explanation(company, what, agreeing, forYou, actions.take(3), flags, false, notice, changed)
    }

    // Remembering what you checked

    private fun folder(ctx: Context) = File(ctx.filesDir, "terms").apply { mkdirs() }
    fun saved(ctx: Context, company: String): String? = runCatching { File(folder(ctx), key(company) + ".txt").takeIf { it.exists() }?.readText() }.getOrNull()
    fun save(ctx: Context, text: String, company: String) {
        if (isJustANotice(text) || key(company).isEmpty()) return
        runCatching { File(folder(ctx), key(company) + ".txt").writeText(text) }
    }
}

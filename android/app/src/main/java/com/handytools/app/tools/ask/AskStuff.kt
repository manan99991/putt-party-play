package com.handytools.app.tools.ask

import java.text.BreakIterator
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.ln

/**
 * "What did the drill cost?", "receipts from last week", "when is the rent due?": finds the answer in what this person already
 * keeps in Tenzy (the iPhone's AskStuff). It never makes anything up: an answer is always one of their own items, shown with
 * where it lives, and when nothing fits it says so. All on the phone. The Vault and the diary are locked for a reason and are
 * never looked at. Pure; AskStuffScreen gathers the items.
 */
object AskStuff {
    enum class Source(/** The page the item lives on. */ val page: String, val title: String, /** Words that say which kind of thing is meant. */ val words: Set<String>) {
        RECEIPT("receipts", "Keep receipts", setOf("receipt", "purchase", "warranty", "bought", "buy", "spent", "spend")),
        INVENTORY("inventory", "List what I own", setOf("own", "inventory", "belonging")),
        PLANNER("planner", "Photo to checklist", setOf("task", "todo", "planner", "checklist")),
        INVOICE("invoice", "Invoices & Quotes", setOf("invoice", "quote", "bill", "owe", "unpaid")),
        TRIP("mileage", "Business Miles", setOf("mile", "mileage", "drive", "drove", "driven", "trip")),
        PRICE("pricelist", "Price List", setOf("charge")),
        MEDICINE("medreminder", "Medicines", setOf("medicine", "medication", "pill", "dose", "tablet")),
        RESULT("results", "Results", setOf("result")),
        SHEET("sheets", "Sheets", setOf("sheet")),
    }

    data class Item(val id: String, val source: Source, val title: String, val detail: String = "", val date: LocalDate? = null,
                    /** As it is written on the item ("$129.99"), never recalculated. */ val amount: String = "",
                    /** Everything else it can be found by. */ val more: String = "",
                    /** Miles, for a trip. */ val miles: Double? = null)

    /** [line] only when the items below really say it: their total, or a date. */
    data class Answer(val line: String?, val items: List<Item>, /** How many matched, when that is more than are shown. */ val all: Int = items.size)
    private val NONE = Answer(null, emptyList())

    const val LIMIT = 30
    /** Offered on the page. */
    val TRIES = listOf("Receipts from last month", "Unpaid invoices", "How many miles did I drive this year?")
    private val SUMS = setOf("total", "spent", "spend", "sum", "altogether")

    fun answer(said: String, all: List<Item>, today: LocalDate = LocalDate.now(), language: String = com.handytools.app.I18n.lang, anyKind: Boolean = false): Answer {
        val question = inEnglish(said, language); val lower = question.lowercase()
        val words = words(question).toMutableList()
        val span = span(words, today)
        // "receipts", "miles", "what did I buy": which kind is meant.
        val kinds = Source.values().filter { s -> words.any { it in s.words } }.toSet()
        val asked = words.filter { w -> kinds.none { w in it.words } && w !in small }.toMutableList()
        if ("unpaid" in words || "owe" in words) asked += "unpaid"
        val sums = words.any { it in SUMS } || lower.contains("how much") || lower.contains("how many mile")
        val whenIt = lower.trim().startsWith("when") || "due" in words
        asked.removeAll { it == "total" || it == "sum" || it == "altogether" || it == "due" }
        if (asked.isEmpty() && kinds.isEmpty() && span == null) return NONE

        // A rare word says more than a common one: "drill" outweighs "store".
        val bags = all.map { i -> words(listOf(i.title, i.detail, i.amount, i.more).joinToString(" ")).toSet() }
        val weight = asked.toSet().associateWith { w -> ln(1 + all.size.toDouble() / (1 + bags.count { has(it, w) })) + 0.2 }
        val full = weight.values.sum()
        val found = ArrayList<Pair<Item, Double>>()
        for ((item, bag) in all.zip(bags)) {
            if (kinds.isNotEmpty() && !anyKind && item.source !in kinds) continue
            if (span != null) { val d = item.date ?: continue; if (span.none { d >= it.start && d <= it.endInclusive }) continue }
            var score = 0.0; var hit = 0
            val title = words(item.title).toSet()
            for ((w, v) in weight) if (has(bag, w)) { hit++; score += v * if (has(title, w)) 1.5 else 1.0 }
            // Half of what was asked for has to be in it. One loose word in common is not an answer.
            if (weight.isNotEmpty() && (hit * 2 < weight.size || score < full * 0.45)) continue
            found += item to score
        }
        found.sortWith(compareByDescending<Pair<Item, Double>> { it.second }.thenByDescending { it.first.date ?: LocalDate.MIN })
        // When some items hold every word asked for, the half matches are only noise.
        val best = found.firstOrNull()?.second
        val items = found.filter { asked.isEmpty() || it.second >= best!! * 0.6 }.map { it.first }
        if (items.isEmpty()) {
            // "When did I buy the drill": it may be among the things they own and not among the receipts.
            if (kinds.isEmpty() || asked.isEmpty() || anyKind) return NONE
            return answer(question, all, today, "en", anyKind = true)
        }
        val line = when {
            sums || ("cost" in words && items.size == 1) -> total(items)
            whenIt && items[0].date != null -> items[0].title + ": " + items[0].date?.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL).withLocale(Locale.getDefault()))
            else -> null
        }
        return Answer(line, items.take(LIMIT), items.size)
    }

    /** The items' own amounts added up, said with how many there are. Null when any amount can't be read or they are in different money. */
    fun total(items: List<Item>): String? {
        if (items.all { it.miles != null }) {
            val m = Math.round(items.sumOf { it.miles ?: 0.0 } * 10) / 10.0
            return com.handytools.app.I18n.f("%@ miles in all, over %d", com.handytools.app.tools.Amount.typed(m), items.size)
        }
        var sum = 0.0; var money: String? = null
        for (i in items) {
            val v = com.handytools.app.tools.Amount.parse(i.amount) ?: return null
            val sign = i.amount.filter { !it.isDigit() && !it.isWhitespace() && it !in ".,'-" }
            if (money != null && money != sign) return null
            money = sign; sum += v
        }
        if (items.size == 1) return items[0].title + ": " + items[0].amount
        val n = String.format(Locale.US, "%.2f", sum); val first = items[0].amount.trim(); val sign = money.orEmpty()
        return com.handytools.app.I18n.f("%@ in all, over %d", if (sign.isEmpty()) n else if (first.firstOrNull()?.isDigit() == true) "$n $sign" else "$sign$n", items.size)
    }

    // ---- the question in the other languages Tenzy speaks ----

    /** The words that steer an answer (which kind, which days, a sum), put into English; the person's own words stay as they are. */
    fun inEnglish(q: String, language: String): String {
        if (language == "en") return q
        phrases[language]?.let { table ->                    // written without spaces, or with endings that change: whole pieces
            var t = q
            for ((k, v) in table.entries.sortedByDescending { it.key.length }) t = t.replace(k, " $v ")
            return t.trim()
        }
        val table = steering[language] ?: return q
        return words(q).map { table[it] ?: it }.filter { it.isNotEmpty() }.joinToString(" ")
    }
    private fun table(pairs: Map<String, String>, drop: String): Map<String, String> {
        val out = HashMap<String, String>()
        for (w in words(drop)) out[w] = ""
        for ((english, own) in pairs) for (w in words(own)) out[w] = english
        return out
    }
    private val steering: Map<String, Map<String, String>> by lazy { mapOf(
        "es" to table(mapOf("receipt" to "recibo ticket", "invoice" to "factura", "task" to "tarea", "mile" to "milla", "medicine" to "medicina medicamento", "unpaid" to "pagar pendiente", "today" to "hoy", "yesterday" to "ayer", "tomorrow" to "mañana",
                     "week" to "semana", "month" to "mes", "year" to "año", "last" to "pasado pasada", "next" to "próximo próxima", "this" to "este esta", "how many" to "cuántos cuántas", "how much" to "cuánto", "when" to "cuándo", "cost" to "costó cuesta", "spent" to "gasté", "drive" to "conduje", "buy" to "compré"),
                    drop = "el la los las un una de del al en a y o que qué mi mis me sin con por para es fue"),
        "fr" to table(mapOf("receipt" to "reçu ticket", "invoice" to "facture", "task" to "tâche", "medicine" to "médicament", "unpaid" to "impayé impayée", "today" to "aujourd'hui", "yesterday" to "hier", "tomorrow" to "demain",
                     "week" to "semaine", "month" to "mois", "year" to "année an", "last" to "dernier dernière", "next" to "prochain prochaine", "this" to "ce cette cet", "how many" to "combien", "when" to "quand", "cost" to "coûté coûte", "spent" to "dépensé", "drive" to "parcouru parcourus roulé", "buy" to "acheté"),
                    drop = "le la les un une des de du d l à en et ou que qu mon ma mes je j ai a t est été pour avec"),
        "de" to table(mapOf("receipt" to "beleg belege quittung", "invoice" to "rechnung rechnungen", "task" to "aufgabe aufgaben", "mile" to "meile meilen", "medicine" to "medikament medikamente", "unpaid" to "unbezahlt unbezahlte offene", "today" to "heute", "yesterday" to "gestern", "tomorrow" to "morgen",
                     "week" to "woche", "month" to "monat", "year" to "jahr", "last" to "letzte letzten letzter letztes", "next" to "nächste nächsten nächster nächstes", "this" to "diese diesen dieser dieses", "how many" to "viele", "how much" to "viel", "when" to "wann", "cost" to "gekostet kostet", "spent" to "ausgegeben", "drive" to "gefahren", "buy" to "gekauft"),
                    drop = "der die das den dem ein eine einen von vom im in am an auf und oder was wie ich mein meine hat habe bin ist war für mit"),
        "it" to table(mapOf("receipt" to "ricevuta ricevute scontrino", "invoice" to "fattura fatture", "task" to "attività compito", "mile" to "miglia miglio", "medicine" to "medicina medicine farmaco", "unpaid" to "pagate pagata", "today" to "oggi", "yesterday" to "ieri", "tomorrow" to "domani",
                     "week" to "settimana", "month" to "mese", "year" to "anno", "this year" to "quest'anno", "last" to "scorso scorsa", "next" to "prossimo prossima", "this" to "questo questa quest", "how many" to "quanti quante", "how much" to "quanto", "when" to "quando", "cost" to "costato costa", "spent" to "speso", "drive" to "guidato", "buy" to "comprato"),
                    drop = "il lo la i gli le un una di del della dello dei delle da in a al e o che mio mia miei ho ha è stato non per con"),
        "pt" to table(mapOf("receipt" to "recibo", "invoice" to "fatura", "task" to "tarefa", "mile" to "milha", "medicine" to "remédio medicamento", "unpaid" to "pagas paga pendente", "today" to "hoje", "yesterday" to "ontem", "tomorrow" to "amanhã",
                     "week" to "semana", "month" to "mês", "year" to "ano", "last" to "passado passada", "next" to "próximo próxima", "this" to "este esta neste nesta", "how many" to "quantos quantas", "how much" to "quanto", "when" to "quando", "cost" to "custou custa", "spent" to "gastei", "drive" to "dirigi", "buy" to "comprei"),
                    drop = "o a os as um uma de do da dos das em no na e ou que meu minha eu não por para com é foi"),
    ) }
    private val phrases: Map<String, Map<String, String>> by lazy { mapOf(
        "hi" to mapOf("रसीदें" to "receipt", "रसीद" to "receipt", "इनवॉइस" to "invoice", "बकाया" to "unpaid", "दवाइयाँ" to "medicine", "दवा" to "medicine", "काम" to "task", "आज" to "today", "पिछले महीने" to "last month", "इस महीने" to "this month", "पिछले हफ़्ते" to "last week", "इस हफ़्ते" to "this week",
               "पिछले साल" to "last year", "इस साल" to "this year", "कितने मील" to "how many mile", "मील" to "mile", "कितना" to "how much", "कितने" to "how much", "कब" to "when", "मैंने" to "", "गाड़ी चलाई" to "drive", "की " to "", "के " to "", "का " to "", "थी" to "", "है" to ""),
        "ja" to mapOf("レシート" to "receipt", "請求書" to "invoice", "未払い" to "unpaid", "薬" to "medicine", "タスク" to "task", "今日" to "today", "昨日" to "yesterday", "明日" to "tomorrow", "先月" to "last month", "今月" to "this month", "来月" to "next month", "先週" to "last week", "今週" to "this week", "来週" to "next week",
               "去年" to "last year", "今年" to "this year", "来年" to "next year", "何マイル" to "how many mile", "マイル" to "mile", "いくら" to "how much", "いつ" to "when", "運転した" to "drive", "だった" to "", "の" to "", "は" to "", "を" to "", "が" to "", "？" to ""),
        "zh" to mapOf("收据" to "receipt", "发票" to "invoice", "未付款" to "unpaid", "药" to "medicine", "任务" to "task", "今天" to "today", "昨天" to "yesterday", "明天" to "tomorrow", "上个月" to "last month", "这个月" to "this month", "本月" to "this month", "下个月" to "next month", "上周" to "last week", "这周" to "this week", "下周" to "next week",
               "去年" to "last year", "今年" to "this year", "明年" to "next year", "多少英里" to "how many mile", "英里" to "mile", "多少钱" to "how much", "多少" to "how much", "什么时候" to "when", "开了" to "drive", "我" to "", "的" to "", "了" to "", "？" to ""),
    ) }

    // ---- words and dates ----

    /** Words that carry no meaning of their own in a question. */
    private val small: Set<String> by lazy { listOf("what", "when", "where", "which", "who", "how", "much", "many", "did", "does", "do", "is", "are", "was", "were", "the", "a", "an", "my", "me", "i", "we", "our", "of", "for", "from", "to", "in",
        "on", "at", "by", "with", "and", "or", "it", "its", "that", "this", "there", "have", "has", "had", "show", "find", "list", "get", "give", "tell", "all", "any", "about", "cost", "price", "pay", "paid", "thing", "stuff", "need", "be", "will",
        "can", "please", "during", "since", "last", "next", "so", "up", "out", "off", "not", "am", "if").flatMap { words(it) }.toSet() }

    /** Lower-case words without accents or plural endings, split the way each language writes them. */
    fun words(text: String): List<String> {
        val plain = Normalizer.normalize(text.replace(Regex("to-do", RegexOption.IGNORE_CASE), "todo"), Normalizer.Form.NFKD).replace(Regex("[\\u0300-\\u036F]"), "").replace('\u2019', '\'').replace('-', ' ').lowercase()
        val it = BreakIterator.getWordInstance(Locale.ENGLISH); it.setText(plain)
        val out = ArrayList<String>(); var a = it.first(); var b = it.next()
        while (b != BreakIterator.DONE) {
            var w = plain.substring(a, b)
            if (w.any { c -> c.isLetterOrDigit() }) {
                if (w.endsWith("'s")) w = w.dropLast(2)
                if (w.length > 4 && w.endsWith("ies")) w = w.dropLast(3) + "y" else if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w = w.dropLast(1)
                if (w.isNotEmpty()) out += w
            }
            a = b; b = it.next()
        }
        return out
    }
    /** "drill" finds "drills" and "screwdriver" finds "screwdrivers"; "car" does not find "carpet". */
    private fun has(bag: Set<String>, w: String): Boolean =
        w in bag || (w.length >= 5 && bag.any { it.length >= 5 && (it.startsWith(w) || w.startsWith(it)) })

    /** "yesterday", "last week", "this month", "in March", "2026": the days meant, taken out of the words. */
    fun span(words: MutableList<String>, now: LocalDate): List<ClosedRange<LocalDate>>? {
        fun take(n: Int, at: Int) { repeat(n) { words.removeAt(at) } }
        for ((w, back) in listOf("today" to 0L, "yesterday" to -1L, "tomorrow" to 1L)) {
            val i = words.indexOf(w); if (i >= 0) { take(1, i); val d = now.plusDays(back); return listOf(d..d) }
        }
        val steps = mapOf("thi" to 0L, "last" to -1L, "next" to 1L)
        for (w in listOf("week", "month", "year")) {
            // "last month", and "mes pasado" the other way round.
            val i = words.indexOf(w); if (i < 0) continue
            val k = listOf(i - 1, i + 1).firstOrNull { it in words.indices && words[it] in steps } ?: continue
            val step = steps.getValue(words[k]); take(2, minOf(i, k))
            return listOf(when (w) {
                "week" -> now.plusWeeks(step).with(WeekFields.of(Locale.getDefault()).dayOfWeek(), 1).let { it..it.plusDays(6) }
                "month" -> month(now.plusMonths(step).year, now.plusMonths(step).monthValue)
                else -> year((now.year + step).toInt())
            })
        }
        val at = words.indexOfFirst { it.length == 4 && it.toIntOrNull()?.let { y -> y in 1990..2100 } == true }
        for (loc in listOf(Locale.ENGLISH, Locale.getDefault())) for (m in java.time.Month.values()) {
            val key = words(m.getDisplayName(TextStyle.FULL_STANDALONE, loc)).firstOrNull() ?: continue
            // "may" is also just a word: it needs "in" before it or a year after it.
            val i = words.indexOf(key)
            if (i < 0 || key.toIntOrNull() != null || (key == "may" && !((i > 0 && words[i - 1] == "in") || (at >= 0 && at == i + 1)))) continue
            // Without a year: the last one that was and the next one to come ("rent in January", asked in December).
            val past = if (m.value > now.monthValue) now.year - 1 else now.year
            val years = if (at >= 0) listOf(words[at].toInt()) else listOf(past, past + 1)
            for (j in listOf(i, at).filter { it >= 0 }.sortedDescending()) take(1, j)
            return years.map { month(it, m.value) }
        }
        if (at >= 0) { val y = words[at].toInt(); take(1, at); return listOf(year(y)) }
        return null
    }
    private fun month(y: Int, m: Int): ClosedRange<LocalDate> = LocalDate.of(y, m, 1).let { it..it.plusMonths(1).minus(1, ChronoUnit.DAYS) }
    private fun year(y: Int): ClosedRange<LocalDate> = LocalDate.of(y, 1, 1)..LocalDate.of(y, 12, 31)
}

package com.handytools.app.tools

import com.handytools.app.tools.builder.Describe
import com.handytools.app.tools.builder.PlannerCases
import com.handytools.app.tools.builder.ReminderWords
import com.handytools.app.tools.builder.Block
import com.handytools.app.tools.builder.ChainPlanner
import com.handytools.app.tools.power.CaptureClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Days counted from another one, lengths said without a figure, and plans that don't deny what they have (24 Dec, each from a real sentence that went wrong). */
class CountedDaysTest {
    private val thu = LocalDate.of(2026, 12, 24)
    private fun day(s: String, on: LocalDate = thu) = CountedDays.find(s, on)?.day?.toString()

    @Test fun daysCountedFromADate() { val wrong = ArrayList<String>()
        for ((s, d) in listOf("return the drill, 14 days from Nov 28" to "2026-12-12", "14 days after 28 November" to "2026-12-12", "two weeks from Nov 28" to "2026-12-12", "2 weeks after November 28th" to "2026-12-12", "within 14 days of Nov 28" to "2026-12-12", "no later than 10 days after Dec 20" to "2026-12-30",
            "3 days before December 5" to "2026-12-02", "a week before Christmas" to "2026-12-18", "the day before Dec 31" to "2026-12-30", "the day after January 1" to "2027-01-02", "3 days before Jan 2" to "2026-12-30", "10 days from Dec 28" to "2027-01-07", "a fortnight after Dec 25, 2026" to "2027-01-08",
            "a month after January 31" to "2027-02-28", "one month from Jan 31, 2028" to "2028-02-29", "2 months after Dec 31" to "2027-02-28", "3 months before May 31, 2027" to "2027-02-28", "90 days after Dec 1" to "2027-03-01", "a year from Feb 29, 2028" to "2029-02-28",
            "2 days before the party on December 30" to "2026-12-28", "30 days from today" to "2027-01-23", "a week from tomorrow" to "2027-01-01", "10 days from now" to "2027-01-03", "two days before Monday" to "2026-12-26", "a week from Friday" to "2027-01-01", "3 days before the 5th" to "2027-01-02", "3 days before Friday, January 8" to "2027-01-05", "5 days after 2026-12-28" to "2027-01-02")) if (day(s) != d) wrong += "$s: ${day(s)}, not $d"
        assertEquals(emptyList<String>(), wrong) }

    @Test fun whenItIsntClearItIsntGuessed() { val wrong = ArrayList<String>()
        for (s in listOf("2 days before my flight", "14 days after delivery", "a week before the exam", "a few days after Dec 26", "5 working days after Dec 24", "Borrowed Nov 28, return within 14 days", "bought on Dec 20, send it back 10 days later", "the day after")) { val f = CountedDays.find(s, thu); if (f == null || f.day != null) wrong += "$s: ${f?.day ?: "nothing noticed"}" }
        assertEquals(listOf("2026-12-28", "2026-12-29"), CountedDays.find("a few days after Dec 26", thu)!!.maybe.map { it.toString() }); assertEquals("over the weekend", listOf("2026-12-31"), CountedDays.find("5 working days after Dec 24", thu)!!.maybe.map { it.toString() })
        for (s in listOf("dentist on Dec 5 at 3", "remind me in 3 days to call", "2 weeks of holiday in May", "one pill a day before breakfast", "the day after tomorrow", "call mum at 6", "a 14 day trip", "days like these")) CountedDays.find(s, thu)?.let { wrong += "$s: taken for counting (${it.day})" }
        assertEquals(emptyList<String>(), wrong) }

    @Test fun aReminderOnACountedDay() { val now = ZonedDateTime.of(2026, 12, 24, 10, 0, 0, 0, ZoneId.of("America/Chicago"))
        fun r(s: String) = ReminderWords.parse(s, now)!!
        val wrong = ArrayList<String>()
        for ((s, w) in listOf("remind me 3 days before Jan 5 to pack" to "2027-01-02 9 Pack", "remind me two weeks from Friday at 5 pm to pay rent" to "2027-01-08 17 Pay rent", "Remind me to return the drill 14 days from Dec 20 at 8 am" to "2027-01-03 8 Return the drill", "remind me to call Mum a week from tomorrow at 6" to "2027-01-01 18 Call Mum", "remind me a month after January 31 to renew the pass" to "2027-02-28 9 Renew the pass", "remind me the day before Dec 31 to buy ice" to "2026-12-30 9 Buy ice")) { val x = r(s); val got = "${x.onceAt?.toLocalDate()} ${x.hour} ${x.text}"; if (x.unsure || got != w) wrong += "$s: $got, unsure ${x.unsure}" }
        for (s in listOf("remind me 2 days before my flight to pack", "remind me 14 days from Nov 28 to return the drill", "remind me a few days after Dec 26 to call")) { val x = r(s); if (!x.unsure || x.onceAt != null) wrong += "$s: set for ${x.onceAt}" }
        assertEquals("what it's about stays whole", "My flight to pack", r("remind me 2 days before my flight to pack").text)
        for ((s, w) in listOf("remind me tomorrow at 9 to water the plants" to "2026-12-25 9", "remind me in 3 days to check the oven" to "2026-12-27 9", "remind me the day after tomorrow to call" to "2026-12-26 9", "remind me on January 5 to stop eating 2 days before surgery" to "2027-01-05 9")) { val x = r(s); val got = "${x.onceAt?.toLocalDate()} ${x.hour}"; if (x.unsure || got != w) wrong += "$s: $got, unsure ${x.unsure}" }
        assertEquals(emptyList<String>(), wrong) }

    @Test fun anEventOnACountedDay() {
        fun at(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
        val t = LocalDate.now()
        fun name(d: LocalDate) = d.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.US))
        val a = t.minusDays(20)
        val list = CaptureClassifier.asEvent("To do\n- buy milk\n- return the drill, 14 days from ${name(a)}\n- call Ann"); assertEquals("not the day it was borrowed", a.plusDays(14), at(list.startMs)); assertEquals("return the drill", list.event)
        assertEquals(t.plusDays(27), at(CaptureClassifier.asEvent("Spring party\n3 days before ${name(t.plusDays(30))} at 7 pm").startMs)); assertEquals("a day named outright is the event's", t.plusDays(30), at(CaptureClassifier.asEvent("Spring party ${name(t.plusDays(30))}\nRSVP 3 days before ${name(t.plusDays(30))}").startMs))
        val unsure = CaptureClassifier.asEvent("- borrowed the drill ${name(a)}, return within 14 days\n- buy milk"); assertEquals("never the day it was borrowed", null, unsure.startMs); assertTrue(unsure.unsureDay)
        assertEquals(t.plusDays(9), at(CaptureClassifier.asEvent("Dentist appointment\n${name(t.plusDays(9))} at 3 pm").startMs)) }

    private fun trim(s: String): String = when (val r = Describe.read(s)) { is Describe.Said.Plan -> r.chain.steps.firstOrNull { it.block == Block.VIDEO_TRIM }?.settings?.let { "${it["side"]} ${it["secs"]}" } ?: "no trim"; is Describe.Said.Ask -> "asks"; else -> r::class.simpleName.orEmpty() }
    @Test fun aLengthThatWasSaidIsTheLength() { val wrong = ArrayList<String>()
        for ((s, w) in listOf("only keep the first minute of my video" to "first 60", "I'm only in the first minute of this video, keep that" to "first 60", "cut my video to the first half a minute" to "first 30", "trim my video to the first 90 seconds" to "first 90", "keep only the first 1:30 of my video" to "first 90", "trim my video to 1:30" to "first 90", "keep only the first minute and a half of my video" to "first 90", "keep only the first 1 minute 30 seconds of my video" to "first 90", "keep only the first 2 and a half minutes of my clip" to "first 150",
            "keep only the last minute of my video" to "last 60", "keep only the first two minutes of my video" to "first 120", "trim my video to a minute" to "first 60", "keep only the last 0:45 of my video" to "last 45")) trim(s).let { if (it != w) wrong += "$s: $it, not $w" }
        for (s in listOf("keep only the first couple of minutes of my video", "keep only the first few seconds of my video", "keep only the first several minutes of my video")) trim(s).let { if (it != "asks") wrong += "$s: $it" }
        // What else was asked is still there once it's answered.
        val q = Describe.read("mute my video and keep only the first couple of minutes") as Describe.Said.Ask; val p = Describe.read(q.second!!.second, answered = true) as Describe.Said.Plan; assertEquals(setOf(Block.VIDEO_MUTE, Block.VIDEO_TRIM), p.chain.steps.map { it.block }.toSet()); assertEquals("60", p.chain.steps.first { it.block == Block.VIDEO_TRIM }.settings["secs"])
        assertEquals(emptyList<String>(), wrong) }

    /** The same sentences as on the iPhone. */
    @Test fun inTheOtherLanguagesItIsAsked() { val wrong = ArrayList<String>()
        for (s in listOf("Devolver el taladro 3 días antes del 5 de enero", "Pagar 14 días a partir del 28 de noviembre", "Rendre la perceuse 3 jours avant le 5 janvier", "À payer dans les 14 jours suivant le 28 novembre", "Bohrmaschine 3 Tage vor dem 5. Januar zurückgeben", "Zahlbar 14 Tage nach dem 28. November", "Restituire il trapano 3 giorni prima del 5 gennaio", "Pagare entro 14 giorni dal 28 novembre",
            "Devolver a furadeira 3 dias antes de 5 de janeiro", "Pagar 14 dias depois de 28 de novembro", "5 जनवरी से 3 दिन पहले ड्रिल लौटाना", "28 नवंबर से 14 दिन बाद भुगतान", "1月5日の3日前にドリルを返す", "11月28日から14日以内に支払う", "1月5日前3天归还电钻", "11月28日起14天内付款")) {
            val f = CountedDays.find(s, thu); if (f == null || f.day != null) wrong += "$s: ${f?.day ?: "nothing noticed"}"; val e = CaptureClassifier.asEvent(s); if (e.startMs != null || !e.unsureDay) wrong += "$s: an event on ${e.startMs}" }
        for (s in listOf("Concierto el 5 de enero a las 19:00", "Concert le 5 janvier à 19 h", "Konzert am 5. Januar um 19 Uhr", "Concerto il 5 gennaio alle 19", "Show em 5 de janeiro às 19h", "5 जनवरी को शाम 7 बजे संगीत", "1月5日19時コンサート", "1月5日晚上7点音乐会")) CountedDays.find(s, thu)?.let { wrong += "$s: taken for counting" }
        assertEquals(emptyList<String>(), wrong) }

    /** The last minute is never the first one, in any language; and when the verb may mean cutting that part off, it's asked. */
    @Test fun lastIsLastInEveryLanguage() { val wrong = ArrayList<String>()
        for ((s, w) in listOf("keep only the last minute of my video" to "last 60", "keep only the first minute of my video" to "first 60", "quédate solo con el último minuto de mi vídeo" to "last 60", "quédate solo con los últimos 30 segundos de mi vídeo" to "last 30", "quédate solo con el primer minuto de mi vídeo" to "first 60", "garde seulement la dernière minute de ma vidéo" to "last 60", "garde seulement les 30 dernières secondes de ma vidéo" to "last 30", "garde seulement la première minute de ma vidéo" to "first 60",
            "behalte nur die letzte Minute von meinem Video" to "last 60", "behalte nur die letzten 30 Sekunden von meinem Video" to "last 30", "behalte nur die erste Minute von meinem Video" to "first 60", "tieni solo l'ultimo minuto del mio video" to "last 60", "tieni solo gli ultimi 30 secondi del mio video" to "last 30", "tieni solo il primo minuto del mio video" to "first 60", "mantenha só o último minuto do meu vídeo" to "last 60", "mantenha só os últimos 30 segundos do meu vídeo" to "last 30", "mantenha só o primeiro minuto do meu vídeo" to "first 60",
            "मेरे वीडियो का सिर्फ आखिरी मिनट रखो" to "last 60", "मेरे वीडियो के सिर्फ आखिरी 30 सेकंड रखो" to "last 30", "मेरे वीडियो का सिर्फ पहला मिनट रखो" to "first 60", "動画の最後の1分だけ残して" to "last 60", "動画の最後の30秒だけ残して" to "last 30", "動画の最初の1分だけ残して" to "first 60", "只保留视频的最后一分钟" to "last 60", "只保留视频的最后30秒" to "last 30", "只保留视频的第一分钟" to "first 60")) { val x = trim(s); if (x != w && (x.startsWith("first") || x.startsWith("last"))) wrong += "$s: $x, not $w" else if (x != w) println("NEWWORK|not read, nothing wrong made|$s: $x") }
        for (s in listOf("cut the last minute of my video", "coupe la dernière minute de ma vidéo", "corta el último minuto de mi vídeo", "schneide die letzte Minute von meinem Video", "taglia l'ultimo minuto del mio video", "corta o último minuto do meu vídeo")) { val x = trim(s); if (x != "asks") wrong += "$s: $x"
            val q = Describe.read(s) as? Describe.Said.Ask; if (q?.question != "Which part do you want to keep?") { wrong += "$s: ${q?.question}"; continue }; if (trim(q.first.second) != "last 60") wrong += "$s, kept: ${trim(q.first.second)}"
            val off = (Describe.read(q.second!!.second, answered = true) as? Describe.Said.Plan)?.chain?.steps?.map { "${it.block} ${it.settings}" }; println("NEWWORK|cut it off|$s: $off"); if (off.orEmpty().any { "first" in it }) wrong += "$s, cut off: $off" }
        assertEquals(emptyList<String>(), wrong) }

    @Test fun anEventKeepsItsTime() { val wrong = ArrayList<String>(); fun at(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime().toString() }
        val t = LocalDate.now().plusDays(10); val said = t.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.US)); val friday = LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.FRIDAY)).plusDays(7)
        for ((s, w) in listOf("Team lunch three days after $said at noon" to "${t.plusDays(3)}T12:00", "Dentist a week from Friday 9:30" to "${friday}T09:30", "Dentist 2 days before $said at 3 pm" to "${t.minusDays(2)}T15:00", "Dinner $said 19:45" to "${t}T19:45", "Lunch $said at noon" to "${t}T12:00", "Dentist $said at 9:15 am" to "${t}T09:15")) { val e = CaptureClassifier.asEvent(s); if (at(e.startMs) != w) wrong += "$s: ${at(e.startMs)}, not $w"; if (e.endMs != null && e.startMs != null && e.endMs!! - e.startMs!! > 7_200_000L) wrong += "$s: all day" }
        assertEquals(emptyList<String>(), wrong) }

    @Test fun aPlanNeverDeniesAStepItHas() { val wrong = ArrayList<String>()
        fun look(ask: String) { val p = Describe.read(ask) as? Describe.Said.Plan ?: return; val has = p.chain.steps.map { it.block }.toSet()
            for (n in p.not) { val part = n.trim('“', '”'); if (part == n || Regex("(?i)\\b(?:don'?t|not|without|except|keep|leave|but)\\b").containsMatchIn(part)) continue
                val own = ChainPlanner.answer(part); val blocks = own.chain?.steps?.map { it.block }.orEmpty().toSet(); val joins = Regex("(?i)\\b(?:join|merge|combine|together|stitch)").containsMatchIn(part) && (p.chain.combine || p.chain.collage || p.chain.onePage)
                if ((blocks.isNotEmpty() && own.sure && own.cannot.isEmpty() && has.containsAll(blocks) && part.none { it.isDigit() }) || joins && blocks.isEmpty()) wrong += "$ask: has ${has.map { it.name }}${if (joins) " and joins" else ""}, yet says $n is missing" } }
        for (ask in listOf("trim two videos to 10 seconds each and put both of these videos together", "put both of these videos together and make it smaller", "mute my clips then join them into one", "combine these videos and add captions", "turn my videos black and white and stitch them together", "put my photos on one page and make a pdf", "shrink my photos and join them into one pdf")) look(ask)
        assertTrue("a language still missing is still named", (Describe.read("translate my letter to Japanese and French") as Describe.Said.Plan).not.any { "french" in it.lowercase() } || (Describe.read("translate my letter to Japanese and French") as Describe.Said.Plan).chain.steps.count { it.block == Block.TRANSLATE } == 2)
        assertTrue("a part nobody does is still named", ChainPlanner.answer("trim my recording and make it louder").cannot.isNotEmpty())
        // Every kind of plan there is, alone and two together.
        val all = (PlannerCases.iphone.map { it.first }).distinct(); all.forEach(::look); val short = all.filter { it.split(" ").size <= 9 }; for (i in short.indices step 3) for (k in 1..4) look(short[i] + " and then " + short[(i * 7 + k * 13) % short.size])
        assertEquals("${wrong.size}: " + wrong.take(25).joinToString("\n"), 0, wrong.size) }
}

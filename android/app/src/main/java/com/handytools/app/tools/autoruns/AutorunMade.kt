package com.handytools.app.tools.autoruns

import android.content.Context
import android.net.Uri
import com.handytools.app.I18n
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What an autorun made on its own, at its time, before anyone was told: the collage, the film, the smaller copies, the PDFs, the cards, the
 * notes. Its notification is sent only once this exists, and a tap opens it as it is, never a page that starts the work again. Kept on the
 * phone until the next run of the same kind, so a tap a day later still finds it.
 */
object AutorunMade {
    sealed class Made {
        data class Collage(val file: File, val count: Int) : Made()
        data class Film(val file: File) : Made()
        data class Clips(val made: List<Pair<ReadyToPost.Clip, File>>) : Made()
        data class Smaller(val ready: List<HeavyVideos.Smaller>, val left: List<Pair<HeavyVideos.Item, String>>) : Made()
        data class Pdfs(val docs: List<PaperPdfs.Doc>) : Made()
        data class Cards(val cards: List<PaperFinds.Card>) : Made()
        data class Notes(val notes: List<VoiceNotes.Note>) : Made()
        data class Tidy(val groups: List<TidyPhotos.Group>) : Made()
        data class Backup(val result: ContactsBackup.Result) : Made()
        /** Read and waiting in Receipts waiting (kept there already). */
        data class Receipts(val waiting: Int) : Made()
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("autorun_made", 0)

    /** A run's files are kept apart from the cache, so the phone tidying its cache doesn't lose them before they're seen. */
    fun room(ctx: Context, k: SmartRuns.Kind): File = File(ctx.filesDir, "autoruns/${k.id}").apply { mkdirs() }
    private fun keep(ctx: Context, k: SmartRuns.Kind, f: File): File {
        val room = room(ctx, k); if (f.parentFile?.canonicalPath == room.canonicalPath) return f
        val to = File(room, f.name); runCatching { f.copyTo(to, overwrite = true); if (f.absolutePath != to.absolutePath) f.delete() }
        return if (to.exists()) to else f
    }

    /** Does the work of [k] with no page open. null: nothing to show (nothing new, or no permission). */
    suspend fun make(ctx: Context, k: SmartRuns.Kind, now: Long = System.currentTimeMillis()): Made? {
        val window = Autoruns.windowFor(ctx, k, now)
        return when (k) {
            SmartRuns.Kind.DAY_COLLAGE -> {
                val picks = SmartRuns.collagePicks(PhotoDays.read(ctx, PhotoDays.find(ctx, window)))
                if (picks.size < 2) null else PhotoDays.collage(ctx, picks.map { Uri.parse(it.id) })?.let { Made.Collage(keep(ctx, k, it), picks.size) }
            }
            SmartRuns.Kind.WEEK_FILM -> WeekFilm.make(ctx, Autoruns.weekWindow(now), {}) {}?.let { Made.Film(keep(ctx, k, it)) }
            SmartRuns.Kind.READY_TO_POST -> ReadyToPost.find(ctx, window).mapNotNull { c -> ReadyToPost.make(ctx, c.uri)?.let { c to keep(ctx, k, it) } }.takeIf { it.isNotEmpty() }?.let { Made.Clips(it) }
            SmartRuns.Kind.HEAVY_VIDEOS -> {
                val ready = ArrayList<HeavyVideos.Smaller>(); val left = ArrayList<Pair<HeavyVideos.Item, String>>()
                HeavyVideos.find(ctx, window).forEach { item -> var why = ""; HeavyVideos.prepare(ctx, item, {}) { why = it }?.let { ready += it.copy(file = keep(ctx, k, it.file)) } ?: run { left += item to why } }
                if (ready.isEmpty() && left.isEmpty()) null else Made.Smaller(ready, left)
            }
            SmartRuns.Kind.PAPER_PDFS -> PaperPdfs.make(ctx, window).takeIf { it.isNotEmpty() }?.let { d -> Made.Pdfs(d.map { it.copy(file = keep(ctx, k, it.file)) }) }
            SmartRuns.Kind.BUSINESS_CARDS -> PaperFinds.read(ctx, window).second.takeIf { it.isNotEmpty() }?.let { Made.Cards(it) }
            SmartRuns.Kind.VOICE_NOTES -> if (VoiceNotes.folder(ctx) == null) null else VoiceNotes.make(ctx, window).takeIf { it.isNotEmpty() }?.let { Made.Notes(it) }
            SmartRuns.Kind.TIDY_PHOTOS -> TidyPhotos.scan(ctx, now).takeIf { it.isNotEmpty() }?.let { Made.Tidy(it) }
            SmartRuns.Kind.CONTACTS_BACKUP -> ContactsBackup.make(ctx, now)?.takeIf { it.gone.isNotEmpty() }?.let { Made.Backup(it) }
            SmartRuns.Kind.RECEIPTS -> { PaperFinds.gatherReceipts(ctx, now); ReceiptsWaiting.load(ctx).waiting.size.takeIf { it > 0 }?.let { Made.Receipts(it) } }
            else -> null
        }
    }

    /** What its notification says, now that it's there. */
    fun said(m: Made): String = when (m) {
        is Made.Collage -> I18n.fmt("Your collage of %d photos is ready to look at.", m.count)
        is Made.Film -> I18n.t("Your film of the week is ready to watch.")
        is Made.Clips -> if (m.made.size == 1) I18n.t("1 clip is ready to post.") else I18n.fmt("%d clips are ready to post.", m.made.size)
        is Made.Smaller -> if (m.ready.isEmpty()) I18n.t("A heavy video couldn't be made smaller. Tap to see why.")
            else I18n.fmt("%d smaller copies are ready: %@ to free.", m.ready.size, HeavyVideos.human(m.ready.sumOf { it.saving }))
        is Made.Pdfs -> if (m.docs.size == 1) I18n.t("1 new PDF is ready.") else I18n.fmt("%d new PDFs are ready.", m.docs.size)
        is Made.Cards -> if (m.cards.size == 1) I18n.t("1 business card found.") else I18n.fmt("%d business cards found.", m.cards.size)
        is Made.Notes -> if (m.notes.size == 1) I18n.t("1 voice memo is written up.") else I18n.fmt("%d voice memos are written up.", m.notes.size)
        is Made.Tidy -> I18n.fmt("%@ can be tidied away. Tap to look first.", HeavyVideos.human(m.groups.sumOf { it.bytes }))
        is Made.Backup -> ContactsBackup.notice(m.result.gone.size)
        is Made.Receipts -> ReceiptsWaiting.notice(m.waiting)
    }

    fun save(ctx: Context, k: SmartRuns.Kind, m: Made) { prefs(ctx).edit().putString(k.id, write(m).toString()).commit() }
    fun load(ctx: Context, k: SmartRuns.Kind): Made? = prefs(ctx).getString(k.id, null)?.let { s -> runCatching { read(JSONObject(s)) }.getOrNull() }
    fun clear(ctx: Context, k: SmartRuns.Kind) { prefs(ctx).edit().remove(k.id).commit() }

    private fun strings(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.getString(it) }
    private fun arr(l: List<String>) = JSONArray().apply { l.forEach { put(it) } }
    private fun <T> list(a: JSONArray?, f: (JSONObject) -> T) = (0 until (a?.length() ?: 0)).map { f(a!!.getJSONObject(it)) }
    private fun item(i: HeavyVideos.Item) = JSONObject().put("uri", i.uri.toString()).put("name", i.name).put("bytes", i.bytes).put("seconds", i.seconds).put("w", i.width).put("h", i.height).put("created", i.created)
    private fun item(o: JSONObject) = HeavyVideos.Item(Uri.parse(o.getString("uri")), o.getString("name"), o.getLong("bytes"), o.getDouble("seconds"), o.getInt("w"), o.getInt("h"), o.getLong("created"))

    internal fun write(m: Made): JSONObject = when (m) {
        is Made.Collage -> JSONObject().put("t", "collage").put("file", m.file.path).put("count", m.count)
        is Made.Film -> JSONObject().put("t", "film").put("file", m.file.path)
        is Made.Clips -> JSONObject().put("t", "clips").put("made", JSONArray().apply { m.made.forEach { (c, f) -> put(JSONObject().put("uri", c.uri.toString()).put("name", c.name).put("seconds", c.seconds).put("created", c.created).put("file", f.path)) } })
        is Made.Smaller -> JSONObject().put("t", "smaller")
            .put("ready", JSONArray().apply { m.ready.forEach { s -> put(JSONObject().put("item", item(s.item)).put("file", s.file.path).put("bytes", s.bytes).put("db", s.worstDb)) } })
            .put("left", JSONArray().apply { m.left.forEach { (i, why) -> put(JSONObject().put("item", item(i)).put("why", why)) } })
        is Made.Pdfs -> JSONObject().put("t", "pdfs").put("docs", JSONArray().apply { m.docs.forEach { d -> put(JSONObject().put("title", d.title).put("pages", arr(d.pages)).put("file", d.file.path).put("taken", d.taken).put("words", d.words)) } })
        is Made.Cards -> JSONObject().put("t", "cards").put("cards", JSONArray().apply { m.cards.forEach { c -> put(JSONObject().put("photo", c.photo).put("name", c.name).put("title", c.title).put("company", c.company)
            .put("phone", c.phone).put("email", c.email).put("taken", c.taken).apply { c.already?.let { put("already", it) } }) } })
        is Made.Notes -> JSONObject().put("t", "notes").put("notes", JSONArray().apply { m.notes.forEach { n -> put(JSONObject().put("id", n.memo.id).put("name", n.memo.name).put("modified", n.memo.modified)
            .put("about", n.about).put("details", arr(n.details)).put("todos", arr(n.todos)).put("transcript", n.transcript)) } })
        is Made.Tidy -> JSONObject().put("t", "tidy").put("groups", JSONArray().apply { m.groups.forEach { g -> put(JSONObject().put("id", g.id).put("title", g.title).put("remove", arr(g.remove.map { it.toString() }))
            .put("keep", arr(g.keep.map { it.toString() })).put("why", g.why).put("bytes", g.bytes)) } })
        is Made.Backup -> JSONObject().put("t", "backup").put("file", m.result.file.path).put("count", m.result.count).apply { m.result.since?.let { put("since", it) } }
            .put("gone", JSONArray().apply { m.result.gone.forEach { c -> put(JSONObject().put("vcard", c.vcard).put("name", c.name).put("numbers", arr(c.numbers))) } })
        is Made.Receipts -> JSONObject().put("t", "receipts").put("waiting", m.waiting)
    }

    internal fun read(o: JSONObject): Made? = when (o.getString("t")) {
        "collage" -> Made.Collage(File(o.getString("file")), o.getInt("count"))
        "film" -> Made.Film(File(o.getString("file")))
        "clips" -> Made.Clips(list(o.optJSONArray("made")) { c -> ReadyToPost.Clip(Uri.parse(c.getString("uri")), c.getString("name"), c.getDouble("seconds"), c.getLong("created")) to File(c.getString("file")) })
        "smaller" -> Made.Smaller(list(o.optJSONArray("ready")) { s -> HeavyVideos.Smaller(item(s.getJSONObject("item")), File(s.getString("file")), s.getLong("bytes"), s.getDouble("db")) },
            list(o.optJSONArray("left")) { l -> item(l.getJSONObject("item")) to l.getString("why") })
        "pdfs" -> Made.Pdfs(list(o.optJSONArray("docs")) { d -> PaperPdfs.Doc(d.getString("title"), strings(d.optJSONArray("pages")), File(d.getString("file")), d.getLong("taken"), d.getInt("words")) })
        "cards" -> Made.Cards(list(o.optJSONArray("cards")) { c -> PaperFinds.Card(c.getString("photo"), c.getString("name"), c.getString("title"), c.getString("company"), c.getString("phone"), c.getString("email"),
            c.getLong("taken"), if (c.has("already")) c.getString("already") else null) })
        "notes" -> Made.Notes(list(o.optJSONArray("notes")) { n -> VoiceNotes.Note(VoiceNotes.Memo(n.getString("id"), n.getString("name"), n.getLong("modified")), n.getString("about"),
            strings(n.optJSONArray("details")), strings(n.optJSONArray("todos")), n.getString("transcript")) })
        "tidy" -> Made.Tidy(list(o.optJSONArray("groups")) { g -> TidyPhotos.Group(g.getString("id"), g.getString("title"), strings(g.optJSONArray("remove")).map(Uri::parse), strings(g.optJSONArray("keep")).map(Uri::parse),
            g.getString("why"), g.getLong("bytes")) })
        "backup" -> Made.Backup(ContactsBackup.Result(File(o.getString("file")), o.getInt("count"), list(o.optJSONArray("gone")) { c -> ContactsBackup.Card(c.getString("vcard"), c.getString("name"), strings(c.optJSONArray("numbers"))) },
            if (o.has("since")) o.getLong("since") else null))
        "receipts" -> Made.Receipts(o.getInt("waiting"))
        else -> null
    }
}

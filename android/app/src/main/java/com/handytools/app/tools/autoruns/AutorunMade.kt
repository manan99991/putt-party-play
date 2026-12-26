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
        data class Collage(val file: File, val count: Int, val from: List<String> = emptyList()) : Made()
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

    // ---- Only what's new: the items each runner has dealt with, kept until long after they could come round again ----
    private fun handledKey(k: SmartRuns.Kind) = "handled." + k.id
    fun handled(ctx: Context, k: SmartRuns.Kind): Set<String> = prefs(ctx).getStringSet(handledKey(k), emptySet()).orEmpty()
    /** Called only once the result is saved: a run that failed halfway leaves its items for the next one. */
    fun dealt(ctx: Context, k: SmartRuns.Kind, ids: Collection<String>) { if (ids.isEmpty()) return
        prefs(ctx).edit().putStringSet(handledKey(k), (handled(ctx, k) + ids).toList().takeLast(20_000).toSet()).commit() }
    /** The ids a result was made from, to be marked dealt with when it's saved. */
    fun sources(m: Made): List<String> = when (m) {
        is Made.Collage -> m.from; is Made.Film -> emptyList(); is Made.Clips -> m.made.map { it.first.uri.toString() }
        is Made.Smaller -> m.ready.map { it.item.uri.toString() } + m.left.map { it.first.uri.toString() }
        is Made.Pdfs -> m.docs.flatMap { it.pages }; is Made.Cards -> m.cards.map { it.photo }; is Made.Notes -> m.notes.map { it.memo.id }
        is Made.Tidy, is Made.Backup, is Made.Receipts -> emptyList()
    }

    // ---- Review or Auto, chosen per runner ----
    fun auto(ctx: Context, k: SmartRuns.Kind) = prefs(ctx).getBoolean("auto." + k.id, false)
    fun setAuto(ctx: Context, k: SmartRuns.Kind, on: Boolean) { prefs(ctx).edit().putBoolean("auto." + k.id, on).apply() }
    /** Which runners can finish the job by themselves, and where the result goes. */
    val autoCan = setOf(SmartRuns.Kind.DAY_COLLAGE, SmartRuns.Kind.WEEK_FILM, SmartRuns.Kind.READY_TO_POST, SmartRuns.Kind.RECEIPTS, SmartRuns.Kind.PAPER_PDFS, SmartRuns.Kind.HEAVY_VIDEOS)

    /** Auto: the job finished for the person. Says where it went, or null when nothing could be saved (the result then waits in Tenzy). Originals are never touched. */
    fun finish(ctx: Context, m: Made): String? = runCatching { when (m) {
        is Made.Collage -> com.handytools.app.tools.power.MediaEngine.saveToGallery(ctx, "Collage " + System.currentTimeMillis() + ".jpg", "image/jpeg", com.handytools.app.tools.power.MediaEngine.Kind.IMAGE, file = m.file)?.let { I18n.t("saved to your photos") }
        is Made.Film -> ReadyToPost.saveVideo(ctx, m.file, "My week " + System.currentTimeMillis() + ".mp4", System.currentTimeMillis())?.let { I18n.t("saved to your videos") }
        is Made.Clips -> m.made.count { (c, f) -> ReadyToPost.saveVideo(ctx, f, c.name.substringBeforeLast('.') + " (ready to post).mp4", c.created) != null }.takeIf { it > 0 }?.let { I18n.t("saved to your videos") }
        is Made.Smaller -> m.ready.count { HeavyVideos.save(ctx, it) != null }.takeIf { it > 0 }?.let { I18n.t("smaller copies saved to your videos; the originals are untouched") }
        is Made.Pdfs -> m.docs.count { d -> toDownloads(ctx, d.file) }.takeIf { it > 0 }?.let { I18n.t("saved to Downloads") }
        is Made.Receipts -> {
            val w = ReceiptsWaiting.load(ctx).waiting.filter { !it.check && it.total.isNotBlank() && it.dateMs != null }
            if (w.isEmpty()) null else { val r = PaperFinds.addToSheet(ctx, w); ReceiptsWaiting.update(ctx) { it.dealt(w) }; if (r.rows > 0) I18n.t("added to your expense sheet") else null }
        }
        else -> null
    } }.getOrNull()

    /** A file into Downloads/Tenzy, read back to be sure it's whole. Android 10 and later only (no permission needed there). */
    private fun toDownloads(ctx: Context, f: File): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 29) return false
        val cr = ctx.contentResolver
        val v = android.content.ContentValues().apply { put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Tenzy") }
        val u = cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return false
        val ok = runCatching { (cr.openOutputStream(u) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { o -> f.inputStream().use { it.copyTo(o) } }; (cr.openInputStream(u) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { it.readBytes().size.toLong() } == f.length() }.getOrDefault(false)
        if (!ok) runCatching { cr.delete(u, null, null) }
        return ok
    }

    // ---- One summary a day for every runner ----
    /** What each runner made today and where it is, for the one summary. */
    fun today(ctx: Context): List<Triple<SmartRuns.Kind, String, String?>> = SmartRuns.Kind.entries.mapNotNull { k ->
        val p = prefs(ctx); if (p.getString("day." + k.id, null) != java.time.LocalDate.now().toString()) return@mapNotNull null
        Triple(k, p.getString("short." + k.id, null) ?: return@mapNotNull null, p.getString("where." + k.id, null)) }
    fun note(ctx: Context, k: SmartRuns.Kind, short: String, where: String?) {
        prefs(ctx).edit().putString("day." + k.id, java.time.LocalDate.now().toString()).putString("short." + k.id, short).apply { if (where != null) putString("where." + k.id, where) else remove("where." + k.id) }.commit() }
    fun seen(ctx: Context, k: SmartRuns.Kind) { prefs(ctx).edit().remove("day." + k.id).apply() }
    /** A few words for the summary: "11 expenses added", "12 photos in your collage". */
    fun short(m: Made, done: Boolean): String = when (m) {
        is Made.Collage -> I18n.fmt("%d photos in your collage", m.count)
        is Made.Film -> I18n.t("your week as a film")
        is Made.Clips -> I18n.fmt("%d clips ready to post", m.made.size)
        is Made.Smaller -> I18n.fmt(if (done) "%d videos made smaller" else "%d videos can be smaller", m.ready.size)
        is Made.Pdfs -> I18n.fmt("%d new PDFs", m.docs.size)
        is Made.Cards -> I18n.fmt("%d business cards", m.cards.size)
        is Made.Notes -> I18n.fmt("%d voice memos written up", m.notes.size)
        is Made.Tidy -> I18n.fmt("%@ to tidy", HeavyVideos.human(m.groups.sumOf { it.bytes }))
        is Made.Backup -> I18n.fmt("%d contacts gone since last week", m.result.gone.size)
        is Made.Receipts -> I18n.fmt(if (done) "%d expenses added" else "%d receipts to add", m.waiting)
    }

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
                // A photo that was in a collage already is never used again.
                val used = handled(ctx, k)
                val picks = SmartRuns.collagePicks(PhotoDays.read(ctx, PhotoDays.find(ctx, window).filter { it.uri.toString() !in used }))
                if (picks.size < 2) null else PhotoDays.collage(ctx, picks.map { Uri.parse(it.id) })?.let { Made.Collage(keep(ctx, k, it), picks.size, picks.map { p -> p.id }) }
            }
            SmartRuns.Kind.WEEK_FILM -> WeekFilm.make(ctx, Autoruns.weekWindow(now), {}) {}?.let { Made.Film(keep(ctx, k, it)) }
            SmartRuns.Kind.READY_TO_POST -> ReadyToPost.find(ctx, window).filter { it.uri.toString() !in handled(ctx, k) }.mapNotNull { c -> ReadyToPost.make(ctx, c.uri)?.let { c to keep(ctx, k, it) } }.takeIf { it.isNotEmpty() }?.let { Made.Clips(it) }
            SmartRuns.Kind.HEAVY_VIDEOS -> {
                val ready = ArrayList<HeavyVideos.Smaller>(); val left = ArrayList<Pair<HeavyVideos.Item, String>>()
                HeavyVideos.find(ctx, window).filter { it.uri.toString() !in handled(ctx, k) }.forEach { item -> var why = ""; HeavyVideos.prepare(ctx, item, {}) { why = it }?.let { ready += it.copy(file = keep(ctx, k, it.file)) } ?: run { left += item to why } }
                if (ready.isEmpty() && left.isEmpty()) null else Made.Smaller(ready, left)
            }
            SmartRuns.Kind.PAPER_PDFS -> PaperPdfs.make(ctx, window).filter { d -> d.pages.none { it in handled(ctx, k) } }.takeIf { it.isNotEmpty() }?.let { d -> Made.Pdfs(d.map { it.copy(file = keep(ctx, k, it.file)) }) }
            SmartRuns.Kind.BUSINESS_CARDS -> PaperFinds.read(ctx, window).second.filter { it.photo !in handled(ctx, k) }.takeIf { it.isNotEmpty() }?.let { Made.Cards(it) }
            SmartRuns.Kind.VOICE_NOTES -> if (VoiceNotes.folder(ctx) == null) null else VoiceNotes.make(ctx, window).filter { it.memo.id !in handled(ctx, k) }.takeIf { it.isNotEmpty() }?.let { Made.Notes(it) }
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

    private fun strings(a: JSONArray?) = (0 until (a?.length() ?: 0)).mapNotNull { a?.getString(it) }
    private fun arr(l: List<String>) = JSONArray().apply { l.forEach { put(it) } }
    private fun <T : Any> list(a: JSONArray?, f: (JSONObject) -> T) = (0 until (a?.length() ?: 0)).mapNotNull { a?.getJSONObject(it)?.let(f) }
    private fun item(i: HeavyVideos.Item) = JSONObject().put("uri", i.uri.toString()).put("name", i.name).put("bytes", i.bytes).put("seconds", i.seconds).put("w", i.width).put("h", i.height).put("created", i.created)
    private fun item(o: JSONObject) = HeavyVideos.Item(Uri.parse(o.getString("uri")), o.getString("name"), o.getLong("bytes"), o.getDouble("seconds"), o.getInt("w"), o.getInt("h"), o.getLong("created"))

    internal fun write(m: Made): JSONObject = when (m) {
        is Made.Collage -> JSONObject().put("t", "collage").put("file", m.file.path).put("count", m.count).put("from", arr(m.from))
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
        "collage" -> Made.Collage(File(o.getString("file")), o.getInt("count"), strings(o.optJSONArray("from")))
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

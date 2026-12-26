package com.handytools.app.tools.autoruns

import android.content.ContentProviderOperation
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.ContactsContract
import com.google.android.gms.tasks.Tasks
import com.handytools.app.tools.Deadline
import com.handytools.app.tools.builder.TextTidy
import com.handytools.app.tools.power.CaptureClassifier
import com.handytools.app.tools.power.CaptureKind
import com.handytools.app.tools.receipts.ExpenseCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * New receipts into my expense sheet, and business cards into my contacts (the iPhone's autoruns): new photos
 * are read on the phone (ML Kit text), and the ones that are receipts or business cards are picked out with the same
 * reading Capture uses — shop, date and total; name, title, company, phone and email. Nothing is added until the person
 * has looked them over; a card already in Contacts (same phone or email) is shown, not added twice.
 */
object PaperFinds {
    /** A receipt found in a photo (the photo's uri as text, so the rules stay pure). [dated]: the day was printed on it, not taken from
     *  the photo. [taxOdd]: the tax read can't be right, so it's left out. [saved]: when the photo reached the phone. [looks]: see [look]. */
    data class Receipt(val photo: String, val merchant: String, val total: String, val dateMs: Long?, val tax: String = "", val taxOdd: Boolean = false,
                       val dated: Boolean = false, val saved: Long = 0L, val looks: Long = 0L,
                       /** The day the photo was taken: tells two like receipts apart, and is never given out as the day on the paper. */ val taken: Long = 0L,
                       /** Nothing on the paper bears the total out, or none could be read: to be looked at first. */ val check: Boolean = false)
    data class Card(val photo: String, val name: String, val title: String, val company: String, val phone: String, val email: String,
                    val taken: Long, val already: String? = null)

    /** One photo to look at, however it's fetched (a real one, or a made-up one in tests). */
    class Shot(val id: String, val created: Long, val saved: Long, val load: () -> Bitmap?)

    /** How long anything is waited for: opening one photo, reading its words, and the whole look (then what's left is for next time). */
    data class Limits(val atOnce: Int = 3, val open: Long = 6_000, val read: Long = 60_000, val all: Long = Long.MAX_VALUE)

    /**
     * Looks through [shots], a few at once, newest first. Nothing waits for one that's stuck: a photo that
     * doesn't open at once, or a reading that takes too long, goes to the back and is tried once more after the others; each has a
     * deadline, and [seen] is told about every photo the moment it's been read. Returns the ids that couldn't be read in time.
     */
    suspend fun sweep(shots: List<Shot>, limits: Limits = Limits(), words: (Bitmap) -> String?, progress: (done: Int, of: Int) -> Unit = { _, _ -> },
                      seen: (Shot, String, Bitmap) -> Unit): List<String> = coroutineScope {
        val queue = shots.sortedByDescending { it.saved }
        val later = ConcurrentLinkedQueue<Shot>()
        val next = AtomicInteger(); val done = AtomicInteger(); val missed = java.util.Collections.synchronizedList(ArrayList<String>()); val one = Mutex(); val reader = Mutex()
        val end = if (limits.all == Long.MAX_VALUE) Long.MAX_VALUE else System.nanoTime() / 1_000_000 + limits.all
        progress(0, queue.size)
        // Twice over: the ones that open quickly, then the slow ones with the whole wait.
        for (patient in listOf(false, true)) (1..limits.atOnce).map {
            launch(Dispatchers.Default) {
                while (true) {
                    ensureActive()
                    val s = (if (patient) later.poll() else queue.getOrNull(next.getAndIncrement())) ?: break
                    if (System.nanoTime() / 1_000_000 > end) { missed += s.id; continue }
                    val b = Deadline.run(if (patient) limits.open else limits.open / 4) { s.load() }
                    if (b == null && !patient) { later += s; continue }
                    // The phone's reader does one picture at a time. Waiting for its turn isn't counted as reading: with three sent at
                    // once the third ran out of time before it was looked at, and a receipt came back as nothing.
                    val t = b?.let { pic -> reader.withLock { Deadline.run(limits.read) { words(pic) ?: "" } } }
                    if (b != null && t == null && !patient) { later += s; continue }          // a busy phone reads it the second time
                    // A picture still being read is left to the reader; anything else is let go here.
                    if (b == null || t == null) missed += s.id else one.withLock { runCatching { seen(s, t, b) }; b.recycle() }
                    progress(done.incrementAndGet(), queue.size)
                }
            }
        }.joinAll()
        missed.toList()
    }

    /** What reached the phone in [window]: photographed, downloaded, or a screenshot of an emailed receipt. (A saved file often carries an
     *  old date of its own; what counts is when it arrived.) */
    fun shots(ctx: Context, window: LongRange, skip: Set<String> = emptySet()): List<Shot> =
        PhotoDays.find(ctx, window).filter { it.uri.toString() !in skip }.map { p -> Shot(p.uri.toString(), p.created, p.added) { PhotoDays.small(ctx, p.uri, 1600) } }

    fun receipt(id: String, created: Long, saved: Long, text: String, looks: Long = 0L): Receipt? {
        val r = CaptureClassifier.classify(text)
        if (r.kind != CaptureKind.RECEIPT || com.handytools.app.tools.receipts.ReceiptRules.notReceipt(text)) return null
        val read = com.handytools.app.tools.receipts.ReceiptRules.read(text)
        // A receipt whose total can't be read is still one: it's kept, with the total to be filled in.
        val total = read.total?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
        // A date still to come was read wrong: then none was read, and the person is asked.
        val printed = r.purchaseMs?.takeIf { it <= System.currentTimeMillis() + 86_400_000L }
        return Receipt(id, letters(r.merchant.takeUnless { ExpenseCheck.isPlaceholder(it) }.orEmpty()), total, printed,
            read.tax?.let { String.format(Locale.US, "%.2f", it) }.orEmpty(), read.taxOdd, printed != null, saved, looks, created, read.check || total.isEmpty())
    }

    /** "B0OKS" is BOOKS, "WA1MART" is WALMART: a digit inside a word of a shop's name was a letter that looks like it. Only for names; never an amount or a number. */
    internal fun letters(s: String) = Regex("(?<=\\p{L})[015](?=\\p{L})").replace(s) { m ->
        val low = s.getOrNull(m.range.first - 1)?.isLowerCase() == true && s.getOrNull(m.range.last + 1)?.isLowerCase() == true
        when (m.value) { "0" -> if (low) "o" else "O"; "5" -> if (low) "s" else "S"; else -> if (low) "l" else if (s.getOrNull(m.range.first - 1) in "AEIOU".toList()) "L" else "I" } }

    /** Every photo in [window] read and sorted into receipts and cards. [progress] runs 0…1. */
    suspend fun read(ctx: Context, window: LongRange, progress: (Double) -> Unit = {}): Pair<List<Receipt>, List<Card>> = withContext(Dispatchers.Default) {
        val receipts = ArrayList<Receipt>(); val cards = ArrayList<Card>()
        reader { words -> sweep(shots(ctx, window), words = words, progress = { d, n -> progress(d.toDouble() / maxOf(1, n)) }) { s, text, b ->
            receipt(s.id, s.created, s.saved, text, look(b))?.let { receipts += it } ?: card(s, text)?.let { cards += it }
        } }
        receipts += receiptPdfs(ctx, window)
        receipts to dedupedCards(cards).map { it.copy(already = existing(ctx, it)) }
    }
    /** What one photo turned out to be: its words, the receipts in it (two can lie side by side), or a card. [words] null: the reader didn't answer. */
    class Seen(val words: String?, val receipts: List<Receipt> = emptyList(), val texts: List<String> = emptyList(), val card: Card? = null, /** Its words stand in columns. */ val table: Boolean = false)
    /** Reads [uris] (true: a PDF, its first page) and says what each is the moment it's read. The whole picture is read, never a part cut out of it. */
    /** With someone watching, a slow phone's reader is given all the time it needs: they see how far it is and can stop it. Only one that has
     *  said nothing at all for this long is taken for stuck, and then it's said, with a way to try again. */
    internal var patience = 180_000L
    /** A stand-in for the phone's reader, for the tests. */
    internal var standIn: ((Bitmap) -> String?)? = null
    private const val TABLE = "\u000B"          // before the words when they stand in columns
    suspend fun readThese(ctx: Context, uris: Map<Uri, Boolean>, progress: (Int, Int) -> Unit, seen: (Uri, Seen) -> Unit) = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis(); val told = java.util.Collections.synchronizedSet(HashSet<Uri>())
        val shots = uris.keys.mapIndexed { i, u -> Shot(u.toString(), taken(ctx, u) ?: now, now - i) {
            (if (uris[u] == true) com.handytools.app.tools.power.DocEngine.loadPage(ctx, u, true, 0) else PhotoDays.small(ctx, u, 2400))?.let(::sized) } }
        fun read(b: Bitmap): String? = standIn?.let { return it(b) } ?: com.handytools.app.tools.receipts.ReceiptEyes.read(b).let { v -> (if (com.handytools.app.tools.scancsv.sheetOf(v) != null) TABLE else "") + com.handytools.app.tools.receipts.ReceiptRows.parts(v).joinToString("\u000C") }
        run {
            if (standIn == null) wake(patience)
            sweep(shots, Limits(open = 30_000, read = patience), words = ::read, progress = progress) { s, all, b ->
                val u = Uri.parse(s.id); told += u; val table = all.startsWith(TABLE); val text = all.removePrefix(TABLE); val parts = text.split("\u000C"); val looks = if (parts.size == 1) look(b) else 0L
                val found = parts.mapIndexedNotNull { i, t -> receipt(if (i == 0) s.id else "${s.id}#$i", s.created, 0L, t, looks)?.let { it to t } }
                seen(u, Seen(text, found.map { it.first }, found.map { it.second }, if (found.isEmpty()) card(s, text) else null, table))
            }
        }
        uris.keys.filter { it !in told }.forEach { seen(it, Seen(null)) }
    }
    @Volatile private var awake = false
    /** It takes a while to start, the first time and on a busy phone. That's waited for here, once, so it isn't counted against the
     *  first photos (they'd be given up on, and their receipts not found until the next look). */
    private suspend fun wake(start: Long = 30_000) { if (!awake) awake = Deadline.run(start) { com.handytools.app.tools.receipts.ReceiptEyes.wake(); true } == true }
    /** Big enough to read, and no bigger: a small forwarded picture is blown up a little, a huge photo brought down. A long receipt keeps its length. */
    private fun sized(b: Bitmap): Bitmap {
        val most = maxOf(b.width, b.height); val long = most > 2 * minOf(b.width, b.height)
        val to = if (most < 1000) 1000 else if (most > 2000 && !long) 2000 else return b
        val k = to / most.toFloat(); return Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
    }
    /** The day a photo was taken, from the photo itself. */
    private fun taken(ctx: Context, u: Uri): Long? = runCatching { ctx.contentResolver.openInputStream(u)?.use { androidx.exifinterface.media.ExifInterface(it).getAttribute(androidx.exifinterface.media.ExifInterface.TAG_DATETIME_ORIGINAL) }
        ?.let { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(it)?.time } }.getOrNull()
    private fun card(s: Shot, text: String): Card? {
        if (text.isBlank()) return null
        val r = CaptureClassifier.classify(text)
        return if (r.kind == CaptureKind.CARD && (r.phone.isNotBlank() || r.email.isNotBlank()) && com.handytools.app.tools.cards.CardReader.looksLikeCard(text))
            Card(s.id, r.name, r.title, r.company, r.phone, r.email, s.created) else null
    }
    private suspend fun <T> reader(start: Long = 30_000, use: suspend ((Bitmap) -> String?) -> T): T {
        fun read(b: Bitmap) = com.handytools.app.tools.receipts.ReceiptRows.text(com.handytools.app.tools.receipts.ReceiptEyes.read(b))
        wake(start)
        return use { b -> read(b) }
    }

    /**
     * Looks for receipts that aren't in the sheet yet and puts each with the ones waiting as soon as it's read. Photos looked at
     * before are skipped; ones that couldn't be opened in time are tried again next time. Returns how many those were.
     */
    suspend fun gatherReceipts(ctx: Context, now: Long = System.currentTimeMillis(), limits: Limits = Limits(), progress: (done: Int, of: Int) -> Unit = { _, _ -> },
                               found: () -> Unit = {}): Int = withContext(Dispatchers.Default) {
        val was = ReceiptsWaiting.update(ctx) { it.started(now) }
        val window = was.window(now)
        val looked = ArrayList<String>()
        fun keep() { val ids = synchronized(looked) { looked.toList().also { looked.clear() } }; if (ids.isNotEmpty()) ReceiptsWaiting.update(ctx) { it.looked(ids) } }
        try {
            // At an alarm there are only seconds for all of it, the reader's start included.
            val brief = limits.all != Long.MAX_VALUE; val t0 = System.nanoTime()
            fun left() = if (brief) limits.copy(read = minOf(limits.read, 10_000), all = (limits.all - (System.nanoTime() - t0) / 1_000_000).coerceAtLeast(0)) else limits
            val missed = reader(if (brief) limits.all / 2 else 30_000) { words -> sweep(shots(ctx, window, was.read), left(), words, progress) { s, text, b ->
                synchronized(looked) { looked += s.id }
                receipt(s.id, s.created, s.saved, text, look(b))?.let { r -> ReceiptsWaiting.update(ctx) { it.offered(r) }; found() }
            } }
            // Files in a folder can be in the cloud too: a minute for all of them, then what came is what there is.
            if (limits.all == Long.MAX_VALUE) Deadline.run(60_000) { receiptPdfs(ctx, window).filter { it.photo !in was.dealtIds } }?.forEach { r -> ReceiptsWaiting.update(ctx) { it.offered(r) }; found() }
            missed.size
        } finally { keep() }        // stopped halfway: what was read isn't read again, the rest is
    }

    /** What a picture looks like in 64 bits: light against the light next to it, on a 9 by 8 grid. */
    fun look(b: Bitmap): Long {
        val s = Bitmap.createScaledBitmap(b, 9, 8, true); val px = IntArray(72); s.getPixels(px, 0, 9, 0, 0, 9, 8); if (s !== b) s.recycle()
        fun lum(c: Int) = 299 * android.graphics.Color.red(c) + 587 * android.graphics.Color.green(c) + 114 * android.graphics.Color.blue(c)
        var out = 0L
        for (y in 0 until 8) for (x in 0 until 8) if (lum(px[y * 9 + x]) > lum(px[y * 9 + x + 1])) out = out or (1L shl (y * 8 + x))
        return out
    }

    /** Could these be the same person's name: one is missing, they match, or one holds the other ("Kim" and "Kim Lou Wan"). Pure. */
    fun sameName(a: String, b: String): Boolean {
        fun norm(s: String) = s.lowercase().trim().replace(Regex("\\s+"), " ")
        val x = norm(a); val y = norm(b)
        if (x.isEmpty() || y.isEmpty() || x == y || " $x ".contains(" $y ") || " $y ".contains(" $x ")) return true
        // A short form with the same surname: "Sam Lee" and "Samuel Lee".
        val p = x.split(" "); val q = y.split(" ")
        return p.size > 1 && q.size > 1 && p.last() == q.last() && minOf(p[0].length, q[0].length) >= 3 && (p[0].startsWith(q[0]) || q[0].startsWith(p[0]))
    }

    /** The same card photographed twice (or both sides) counts once: a shared phone or email AND names that fit. Two people whose
     *  cards show the same number (a shared office line, a template's 123-456-7890) stay two people. Pure. */
    fun dedupedCards(cards: List<Card>): List<Card> {
        val out = ArrayList<Card>()
        fun digits(s: String) = s.filter(Char::isDigit).takeLast(10)
        for (c in cards) {
            val i = out.indexOfFirst { o -> sameName(o.name, c.name) && ((c.email.isNotBlank() && o.email.equals(c.email, true)) || (digits(c.phone).length >= 7 && digits(o.phone) == digits(c.phone))) }
            if (i < 0) out += c
            else { val o = out[i]; out[i] = o.copy(name = o.name.ifBlank { c.name }, title = o.title.ifBlank { c.title }, company = o.company.ifBlank { c.company },
                phone = o.phone.ifBlank { c.phone }, email = o.email.ifBlank { c.email }) }
        }
        return out
    }

    private const val PREFS = "autoruns"
    private const val PDF_FOLDER = "receipts.pdfFolder"
    /** The folder receipts are saved to as PDFs (the person picks it: Android shows an app no files it isn't given). Null until then. */
    fun pdfFolder(ctx: Context): Uri? = ctx.getSharedPreferences(PREFS, 0).getString(PDF_FOLDER, null)?.let { Uri.parse(it) }
    fun setPdfFolder(ctx: Context, tree: Uri) {
        runCatching { ctx.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        ctx.getSharedPreferences(PREFS, 0).edit().putString(PDF_FOLDER, tree.toString()).apply()
    }

    /** Receipts saved as PDFs in that folder during [window]. */
    private fun receiptPdfs(ctx: Context, window: LongRange): List<Receipt> = runCatching {
        val tree = pdfFolder(ctx) ?: return@runCatching emptyList()
        val kids = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
        val out = ArrayList<Receipt>()
        ctx.contentResolver.query(kids, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
            android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
            while (c.moveToNext() && out.size < 60) {
                if (c.getString(1) != "application/pdf" || c.getLong(2) !in window) continue
                val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                val text = com.handytools.app.tools.builder.BuilderInputs.pdfText(ctx, uri).orEmpty()
                receipt(uri.toString(), c.getLong(2), c.getLong(2), text)?.let { out += it }
            }
        }
        out
    }.getOrDefault(emptyList())

    /** The name a card's person is already saved under in Contacts (same phone or email), if they are. */
    fun existing(ctx: Context, c: Card): String? {
        val cr = ctx.contentResolver
        fun first(uri: Uri, col: String): String? = runCatching { cr.query(uri, arrayOf(col), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        if (c.phone.isNotBlank()) first(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(c.phone)), ContactsContract.PhoneLookup.DISPLAY_NAME)?.let { return it }
        if (c.email.isNotBlank()) first(Uri.withAppendedPath(ContactsContract.CommonDataKinds.Email.CONTENT_FILTER_URI, Uri.encode(c.email)), ContactsContract.CommonDataKinds.Email.DISPLAY_NAME)?.let { return it }
        return null
    }

    /** The expense sheet the receipts go into (the Build steps' own sheet: "Expenses yyyy-MM"). */
    fun expenseSheet(ctx: Context): File = File(File(ctx.filesDir, "lists").also { it.mkdirs() },
        com.handytools.app.tools.receipts.ExpenseSheet.chosen(ctx) ?: TextTidy.fileName(TextTidy.DEFAULT_LIST, "List", ext = "csv"))   // the sheet the person picked (26 Dec)

    /** Adds [receipts] to the expense sheet, each once. */
    fun addToSheet(ctx: Context, receipts: List<Receipt>): Added {
        com.handytools.app.tools.Handed.over()
        val f = expenseSheet(ctx)
        var sheet = if (f.exists()) f.readText() else ""
        receipts.forEach { r -> sheet = TextTidy.mergedList(sheet, TextTidy.expenseRow(r.dateMs, r.merchant, r.total, r.tax)) }
        val was = if (f.exists()) TextTidy.sheetRows(f.readText()) else 0
        f.writeText(sheet)
        com.handytools.app.tools.receipts.ExpenseSheet.mirror(ctx, f.name)     // and its Excel copy in Documents › Tenzy
        val n = TextTidy.sheetRows(sheet) - was
        return Added(f, n, receipts.size - n)
    }
    /** The sheet, how many rows went in, and how many receipts were in it already. */
    data class Added(val sheet: File, val rows: Int, val already: Int)

    /** Saves the new cards (not already in Contacts) with "Met on <day>". How many were added. */
    fun saveCards(ctx: Context, cards: List<Card>): Int {
        var n = 0
        val day = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        for (c in cards) {
            if (c.already != null || existing(ctx, c) != null) continue
            val ops = arrayListOf(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build())
            fun data(mime: String, vararg kv: Pair<String, String>) {
                ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, mime).apply { kv.forEach { (k, v) -> withValue(k, v) } }.build()
            }
            if (c.name.isNotBlank()) data(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME to c.name)
            if (c.company.isNotBlank() || c.title.isNotBlank()) data(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Organization.COMPANY to c.company, ContactsContract.CommonDataKinds.Organization.TITLE to c.title)
            if (c.phone.isNotBlank()) data(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Phone.NUMBER to c.phone,
                ContactsContract.CommonDataKinds.Phone.TYPE to ContactsContract.CommonDataKinds.Phone.TYPE_WORK.toString())
            if (c.email.isNotBlank()) data(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Email.ADDRESS to c.email,
                ContactsContract.CommonDataKinds.Email.TYPE to ContactsContract.CommonDataKinds.Email.TYPE_WORK.toString())
            data(ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Note.NOTE to
                com.handytools.app.I18n.fmt("Met on %@", day.format(Date(c.taken))))
            if (runCatching { ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops) }.isSuccess) n++
        }
        return n
    }
}

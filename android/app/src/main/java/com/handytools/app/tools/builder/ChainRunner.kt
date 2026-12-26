package com.handytools.app.tools.builder

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.power.CaptureClassifier
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.tools.power.ScrubberEngine
import com.handytools.app.tools.power.VoiceText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed class Payload {
    /** [from] and [size]: the file it was opened from, when it was. */
    class Pic(val bmp: Bitmap, val from: android.net.Uri? = null, val size: Long = 0) : Payload()
    class Words(val text: String) : Payload()
    class Doc(val bytes: ByteArray, val ext: String) : Payload()
    /** A video stays a file (it is far too big to hold in memory); steps hand its location along. */
    class Clip(val uri: android.net.Uri) : Payload()

    val kind: Kind get() = when (this) {
        is Pic -> Kind.IMAGE
        is Words -> Kind.TEXT
        is Clip -> Kind.VIDEO
        is Doc -> when {
            ext.lowercase() in listOf("jpg", "jpeg", "png") -> Kind.PHOTO_FILE
            ext.equals("pdf", ignoreCase = true) -> Kind.PDF
            TextTidy.isAudio(ext) -> Kind.AUDIO
            else -> Kind.FILE
        }
    }
}

sealed class Outcome {
    /** [bare]: a hiding step that found nothing to hide. The copy is clean, but nobody may think something was covered. */
    /** [doubt]: what has to be looked at again in a result that was read off a picture. */
    class Done(val value: Payload, val bare: Boolean = false, val doubt: String? = null, /** Said with the result: what is missing from a damaged recording or clip, or what was left out. */ val damaged: String? = null) : Outcome()
    /** [empty]: there was nothing in it to find, which isn't the same as going wrong. */
    class Stopped(val why: String, val empty: Boolean = false) : Outcome()
}

object ChainRunner {
    /** One PDF with a page per picture. "auto" makes each page the shape of its picture (long side 842 pt);
     * "a4"/"letter" fit each picture, centred with a margin, onto a fixed A4 or US-Letter page. */
    fun onePdf(pages: List<android.graphics.Bitmap>, onePage: Boolean = false, pageSize: String = "auto"): ByteArray {
        if (onePage && pages.size > 1) {
            // Every picture on one A4-shaped sheet, stacked top to bottom, each as large as fits (both sides of an ID).
            val w = 1240; val h = 1754
            val sheet = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888); val canvas = android.graphics.Canvas(sheet).apply { drawColor(android.graphics.Color.WHITE) }
            val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            TextTidy.slots(pages.size, w.toFloat(), h.toFloat(), 71f).forEachIndexed { i, s ->
                val bmp = pages[i]
                val k = minOf((s[2] - s[0]) / bmp.width, (s[3] - s[1]) / bmp.height)
                val bw = bmp.width * k; val bh = bmp.height * k
                val cx = (s[0] + s[2]) / 2f; val cy = (s[1] + s[3]) / 2f
                canvas.drawBitmap(bmp, null, android.graphics.RectF(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f), paint)
            }
            return JpegPdf.make(listOf(JpegPdf.page(sheet)), "auto").also { sheet.recycle() }
        }
        return JpegPdf.make(pages.map { JpegPdf.page(it) }, pageSize)
    }

    /**
     * A collage in one of TextTidy.COLLAGE_LOOKS, as the iPhone: grid looks keep square tiles; the others go on a 4:5
     * portrait canvas (a photo strip goes tall), every photo filling its frame.
     */
    fun collage(pictures: List<Bitmap>, look: String): Bitmap? {
        if (pictures.isEmpty()) return null
        if (look !in setOf("hero", "mosaic", "strip")) return collage(pictures, background = if (look == "black") android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        val w = 1080; val h = if (look == "strip") (640 * pictures.size).coerceIn(1350, 2700) else 1350
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        val frames = TextTidy.collageFrames(look, pictures.size, w.toFloat(), h.toFloat(), Math.round(minOf(w, h) * 0.014f).toFloat())
        pictures.zip(frames).forEach { (bmp, f) ->
            val fw = f[2] - f[0]; val fh = f[3] - f[1]
            val k = maxOf(fw / bmp.width, fh / bmp.height)
            val bw = bmp.width * k; val bh = bmp.height * k
            c.save(); c.clipRect(f[0], f[1], f[2], f[3])
            c.drawBitmap(bmp, null, android.graphics.RectF(f[0] + (fw - bw) / 2f, f[1] + (fh - bh) / 2f, f[0] + (fw + bw) / 2f, f[1] + (fh + bh) / 2f), paint)
            c.restore()
        }
        return out
    }

    /** Every picture as one image, in a grid of square tiles with thin gaps. Each picture fills its tile. */
    fun collage(pictures: List<Bitmap>, tile: Int = 900, gap: Int = 12, background: Int = android.graphics.Color.WHITE): Bitmap? {
        if (pictures.isEmpty()) return null
        val (cols, rows) = TextTidy.collageGrid(pictures.size)
        val out = Bitmap.createBitmap(cols * tile + (cols + 1) * gap, rows * tile + (rows + 1) * gap, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(background)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        pictures.forEachIndexed { i, bmp ->
            val left = gap + (i % cols) * (tile + gap); val top = gap + (i / cols) * (tile + gap)
            val k = maxOf(tile.toFloat() / bmp.width, tile.toFloat() / bmp.height)
            val w = bmp.width * k; val h = bmp.height * k
            c.save()
            c.clipRect(left, top, left + tile, top + tile)
            c.drawBitmap(bmp, null, android.graphics.RectF(left + (tile - w) / 2f, top + (tile - h) / 2f, left + (tile + w) / 2f, top + (tile + h) / 2f), paint)
            c.restore()
        }
        return out
    }

    /** Runs every step in order; a step that cannot produce anything stops the chain and names itself. */
    /** @param dryRun true while the builder previews on sample data, so a step that keeps something (a running list) doesn't save it. */
    suspend fun run(chain: Chain, input: Payload, dryRun: Boolean = false): Outcome {
        val r = report(chain, input, dryRun = dryRun)
        return r.result?.takeIf { r.completed }?.let { v -> Outcome.Done(v, doubt = r.lines.firstNotNullOfOrNull { (it.mark as? Mark.Doubt)?.why }, damaged = r.damaged) } ?: Outcome.Stopped(r.why ?: "Stopped.")
    }

    /** What happened to each step, for the person to see. */
    sealed class Mark {
        /** Done, with something in it to look at again. */ class Doubt(val why: String) : Mark()
        object Ran : Mark(); object Bare : Mark(); object Skipped : Mark()
        /** Its "only if" didn't hold this time. */ class NotNeeded(val rule: StepRule) : Mark()
        class Stopped(val why: String) : Mark()
    }
    class Line(val block: Block, val mark: Mark)
    /** Where a run stands after a finished step, with everything made so far, so it can go on from there. */
    class Checkpoint(val next: Int, val value: Payload, val lines: List<Line>, val size: Long, val damaged: String? = null)
    class Report(val lines: List<Line>, val result: Payload?, val completed: Boolean, val why: String? = null, val checkpoint: Checkpoint? = null, val damaged: String? = null) {
        /** Said with the result, wherever it's shown. */
        val caution: String? get() = damaged ?: if (lines.any { it.mark is Mark.Bare }) "No faces or personal text were found, so nothing was covered. Check it before you share it." else lines.firstNotNullOfOrNull { (it.mark as? Mark.Doubt)?.why }
    }

    /**
     * Runs the steps and keeps a record of each (the iPhone's runReport). A "find…" step that finds nothing is skipped and the next steps
     * still run; the last step, a step that changes the kind of thing, or a real failure stops the run. [from]: go on where an earlier run
     * stopped, without doing the finished steps again. [told] hears where it stands after every step, so a stopped run can go on too.
     */
    suspend fun report(chain: Chain, input: Payload, from: Checkpoint? = null, dryRun: Boolean = false, told: (Checkpoint) -> Unit = {}): Report {
        chain.problem(input.kind)?.let { return Report(emptyList(), null, false, it) }
        // A checkpoint from a tool that has since been changed is no use: start again.
        val start = from?.takeIf { it.next < chain.steps.size && chain.steps[it.next].gives(it.value.kind) != null }
        var v = start?.value ?: input; val lines = ArrayList(start?.lines.orEmpty()); var damaged = start?.damaged
        val size = start?.size ?: StepChecks.bytes(input)
        for (i in (start?.next ?: 0) until chain.steps.size) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val s = StepReading.ready(chain.steps, i)
            val rule = s.only?.takeIf { !it.isBlank }
            if (rule != null && !StepChecks.holds(rule, v, if (v === input) size else 0)) lines += Line(s.block, Mark.NotNeeded(rule))
            else when (val r = perform(s, v, dryRun)) {
                is Outcome.Done -> { v = r.value; damaged = damaged ?: r.damaged; lines += Line(s.block, if (r.doubt != null) Mark.Doubt(r.doubt) else if (r.bare) Mark.Bare else Mark.Ran) }
                is Outcome.Stopped -> {
                    val why = com.handytools.app.tools.Trouble.take() ?: r.why
                    kotlin.coroutines.coroutineContext.ensureActive()
                    if (r.empty && i < chain.steps.size - 1 && (s.block.takes == s.block.gives || s.each)) lines += Line(s.block, Mark.Skipped)
                    else {
                        val at = if (i > 0) Checkpoint(i, v, lines.toList(), size, damaged) else null
                        return Report(lines + Line(s.block, Mark.Stopped(why)), v.takeIf { it !== input }, false, why, at)
                    }
                }
            }
            if (i < chain.steps.size - 1) told(Checkpoint(i + 1, v, lines.toList(), size, damaged))
        }
        // Nothing had to be done: what comes back is the very file that was given.
        return Report(lines, if (v === input) StepChecks.asGiven(input) else v, true, damaged = damaged)
    }

    /** A step as the tool has it: once, or on every page or line. */
    private suspend fun perform(step: Step, input: Payload, dryRun: Boolean): Outcome = when {
        !step.each || !step.canRepeat -> apply(step, input, dryRun)
        input is Payload.Words -> StepChecks.onLines(step, input.text, dryRun)
        input is Payload.Doc && input.kind == Kind.PDF -> StepChecks.onPages(step, input.bytes, dryRun)
        else -> apply(step, input, dryRun)
    }

    suspend fun apply(step: Step, raw: Payload, dryRun: Boolean = false): Outcome = withContext(Dispatchers.Default) {
        val b = step.block
        fun none() = Outcome.Stopped(
            if (b.takes == Kind.TEXT) com.handytools.app.I18n.f("%@ didn't find anything in that text.", b.title) else com.handytools.app.I18n.f("%@ didn't find anything in it. Try a clearer or closer picture.", b.title), empty = true)
        // A damaged video is said to be damaged, in plain words, never "try again".
        fun fail() = Outcome.Stopped((raw as? Payload.Clip)?.let { c -> runCatching { com.handytools.app.tools.DamagedFile.why(com.handytools.app.HandyApp.instance, c.uri, com.handytools.app.HandyApp.instance.contentResolver.getType(c.uri) ?: "video/mp4", "") }.getOrNull() }?.let { com.handytools.app.I18n.t(it) }
            ?: com.handytools.app.I18n.f("%@ couldn't finish. Try again.", b.title))

        // A step this phone can't do says so plainly instead of failing halfway.
        ExtraSteps.unavailable(com.handytools.app.HandyApp.instance, b)?.let { return@withContext Outcome.Stopped(com.handytools.app.I18n.f("%@ isn't available on this phone. %@", b.title, it)) }

        // A photo saved as bytes by an earlier step is opened again for the next one.
        val input = if (b.takes == Kind.IMAGE && raw is Payload.Doc && raw.kind == Kind.PHOTO_FILE)
            BitmapFactory.decodeByteArray(raw.bytes, 0, raw.bytes.size)?.let { Payload.Pic(it) } ?: return@withContext fail()
        else raw

        try {
            when {
                b == Block.READ_TEXT && input is Payload.Pic -> {
                    val text = StepReading.photo(step, input.bmp)
                    if (text.isEmpty()) none() else Outcome.Done(Payload.Words(text))
                }
                b == Block.PULL_RECEIPT && input is Payload.Words -> {
                    val r = CaptureClassifier.classify(input.text)
                    if (r.total.isBlank() && r.items.isEmpty()) none() else Outcome.Done(Payload.Words(CaptureClassifier.csv(r)))
                }
                b == Block.CHAT_LINK && input is Payload.Words ->
                    TextTidy.chatLink(input.text, step.settings["cc"] ?: TextTidy.callingCode(java.util.Locale.getDefault().country))?.let { Outcome.Done(Payload.Words(it)) } ?: none()
                b == Block.VIDEO_SHRINK && input is Payload.Clip ->
                    // Re-encoded to fit the limit. The new file carries no location or camera details from the original.
                    VideoSteps.shrink(com.handytools.app.HandyApp.instance, input.uri, com.handytools.app.tools.Bytes.of(TextTidy.videoLimit(step.settings["mb"])))?.let { Outcome.Done(Payload.Clip(android.net.Uri.fromFile(it))) } ?: fail()
                b == Block.VIDEO_MUTE && input is Payload.Clip ->
                    VideoSteps.mute(com.handytools.app.HandyApp.instance, input.uri)?.let { Outcome.Done(Payload.Clip(android.net.Uri.fromFile(it))) } ?: fail()
                b == Block.VIDEO_STILL && input is Payload.Clip ->
                    // 25 Dec: the best MOMENT (smiles, open eyes, a well-shot face, the action, the loudest instant), not just the sharpest frame.
                    (com.handytools.app.tools.power.MomentFinder.bestFrame(com.handytools.app.HandyApp.instance, input.uri)
                        ?: MediaEngine.videoFrame(com.handytools.app.HandyApp.instance, input.uri))?.let { Outcome.Done(Payload.Pic(it)) } ?: fail()
                b == Block.VIDEO_AUDIO && input is Payload.Clip ->
                    VideoSteps.audio(com.handytools.app.HandyApp.instance, input.uri)?.let { Outcome.Done(Payload.Doc(it, "m4a"), damaged = withContext(Dispatchers.IO) { com.handytools.app.tools.Hollow.say(com.handytools.app.HandyApp.instance, listOf(com.handytools.app.tools.Hollow.Used(input.uri)), sound = true) }) }
                        ?: Outcome.Stopped(com.handytools.app.I18n.t("Keep only the sound didn't find any sound in that video."))
                b == Block.PRICE_COMPARE && input is Payload.Words ->
                    PriceDeal.bestDeal(input.text)?.let { Outcome.Done(Payload.Words(it)) } ?: none()
                b == Block.DESCRIBE && input is Payload.Pic -> {
                    // Built from what the phone can detect on its own: the things in it, the people, the words.
                    val image = InputImage.fromBitmap(input.bmp, 0)
                    val labels = try {
                        com.google.mlkit.vision.label.ImageLabeling.getClient(com.google.mlkit.vision.label.defaults.ImageLabelerOptions.DEFAULT_OPTIONS)
                            .process(image).await().sortedByDescending { it.confidence }.filter { it.confidence >= 0.6f }.map { it.text }
                    } catch (_: Throwable) { emptyList() }
                    val faces = try { ScrubberEngine.detectFaces(input.bmp).size } catch (_: Throwable) { 0 }
                    val words = try {
                        val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        try { com.handytools.app.tools.ReadingOrder.of(r.process(image).await()).trim() } finally { r.close() }
                    } catch (_: Throwable) { "" }
                    val line = PriceDeal.describe(labels, faces, words)
                    if (line.isEmpty()) none() else Outcome.Done(Payload.Words(line))
                }
                b == Block.ENHANCE && input is Payload.Pic -> {
                    // Stretches the tones between the darkest and brightest real parts of the photo, and lifts colour a little.
                    val src = input.bmp
                    val small = if (maxOf(src.width, src.height) > 256) android.graphics.Bitmap.createScaledBitmap(src, maxOf(1, src.width * 256 / maxOf(src.width, src.height)), maxOf(1, src.height * 256 / maxOf(src.width, src.height)), true) else src
                    val px = IntArray(small.width * small.height); small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
                    val hist = IntArray(256)
                    for (p in px) hist[((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000]++
                    val (lo, hi) = PriceDeal.levels(hist)
                    val scale = 255f / (hi - lo).coerceAtLeast(1)
                    val m = android.graphics.ColorMatrix().apply { setSaturation(1.12f) }
                    m.postConcat(android.graphics.ColorMatrix(floatArrayOf(scale, 0f, 0f, 0f, -lo * scale, 0f, scale, 0f, 0f, -lo * scale, 0f, 0f, scale, 0f, -lo * scale, 0f, 0f, 0f, 1f, 0f)))
                    val out = android.graphics.Bitmap.createBitmap(src.width, src.height, android.graphics.Bitmap.Config.ARGB_8888)
                    android.graphics.Canvas(out).drawBitmap(src, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { colorFilter = android.graphics.ColorMatrixColorFilter(m) })
                    Outcome.Done(Payload.Pic(out))
                }
                b == Block.PASSPORT_PHOTO && input is Payload.Pic -> {
                    // Cut the person out and centre them on white at the official size. Without the cut-out model, crop instead: still a usable photo.
                    val (w, h) = PriceDeal.passportSize(step.settings["country"])
                    val fg = (com.handytools.app.tools.cutout.Cutout.now(com.handytools.app.HandyApp.instance, input.bmp) as? com.handytools.app.tools.cutout.Cutout.Result.Cut)?.bitmap
                    val photo = if (fg != null) MediaEngine.composeIdPhoto(fg, w, h) else MediaEngine.centreCrop(input.bmp, w, h)
                    Outcome.Done(Payload.Doc(MediaEngine.jpeg(photo, 95), "jpg"))
                }
                b == Block.IDENTIFY && input is Payload.Pic -> {
                    val image = InputImage.fromBitmap(input.bmp, 0)
                    val barcode = try { com.google.mlkit.vision.barcode.BarcodeScanning.getClient().process(image).await().firstOrNull()?.rawValue } catch (_: Throwable) { null }
                    val labels = try {
                        com.google.mlkit.vision.label.ImageLabeling.getClient(com.google.mlkit.vision.label.defaults.ImageLabelerOptions.DEFAULT_OPTIONS)
                            .process(image).await().sortedByDescending { it.confidence }.take(3).map { it.text to it.confidence }
                    } catch (_: Throwable) { emptyList() }
                    val lines = TextTidy.identifyLines(barcode, labels)
                    if (lines.isEmpty()) none() else Outcome.Done(Payload.Words(lines))
                }
                b == Block.CUTOUT && input is Payload.Pic -> {
                    // Waits for the cut-out's one download, and cuts people out without it.
                    when (val r = com.handytools.app.tools.cutout.Cutout.now(com.handytools.app.HandyApp.instance, input.bmp)) {
                        is com.handytools.app.tools.cutout.Cutout.Result.Cut -> Outcome.Done(Payload.Pic(r.bitmap))
                        else -> Outcome.Stopped(com.handytools.app.tools.cutout.Cutout.message(r) ?: "The photo couldn't be cut out. Try again.")
                    }
                }
                b == Block.RETURN_BY && input is Payload.Words -> {
                    // The last day to take it back, counted from the date on the receipt (from today if it shows none, and then the entry says so), as a calendar entry.
                    val r = CaptureClassifier.classify(input.text)
                    val days = TextTidy.returnDays(step.settings["days"])
                    val due = TextTidy.returnDeadline(r.purchaseMs, days, System.currentTimeMillis())
                    when {
                        r.total.isBlank() && r.items.isEmpty() && r.purchaseMs == null -> none()
                        due <= System.currentTimeMillis() -> Outcome.Stopped(com.handytools.app.I18n.f("The %@-day return window for this receipt has already ended.", days))
                        else -> Outcome.Done(Payload.Doc(ics(TextTidy.returnTitle(r.merchant) + if (r.purchaseMs == null) " · " + com.handytools.app.I18n.t("Check the date") else "", due, due + 1_800_000L, "").toByteArray(), "ics"))
                    }
                }
                b == Block.WIFI_QR && input is Payload.Words -> {
                    // The network name and password from a router label or a cafe sign, as a code a guest's camera joins from.
                    val code = TextTidy.wifiCode(input.text)
                    if (code == null) none() else com.handytools.app.tools.power.CodesEngine.qrStyled(code, step.settings["style"])?.let { Outcome.Done(Payload.Pic(it)) } ?: fail()
                }
                b == Block.CONTACT_QR && input is Payload.Words -> {
                    // Only what is in the text goes into the code, so you choose what the other person gets.
                    val c = CaptureClassifier.contact(input.text)
                    if (c.phones.isEmpty() && c.emails.isEmpty()) Outcome.Stopped(com.handytools.app.I18n.t("Contact as a QR code needs a phone number or an email, and didn't find one."))
                    else com.handytools.app.tools.power.CodesEngine.qrStyled(com.handytools.app.tools.cards.CardReader.vcard(c), step.settings["style"])?.let { Outcome.Done(Payload.Pic(it)) } ?: fail()
                }
                b == Block.EXPENSE_ROW && input is Payload.Words -> {
                    val r = CaptureClassifier.classify(input.text)
                    if (r.total.isBlank() && r.items.isEmpty()) none()
                    else if (r.check) {
                        // 26 Dec: a total nothing on the receipt bears out never goes into the sheet unseen, and never stops the person
                        // either: the run page shows the receipt to fix in place (both totals one tap away) and adds it from there.
                        val rules = com.handytools.app.tools.receipts.ReceiptRules.read(input.text)
                        val items = r.items.mapNotNull { (n, a) -> a.toDoubleOrNull()?.let { n to it } }
                        val m = com.handytools.app.tools.receipts.ReceiptFix.mismatch(items.map { it.second }, rules.total, rules.tax, rules.tip, rules.subtotal)
                        val money = { v: Double -> String.format(java.util.Locale.US, "%.2f", v) }
                        val why = if (m != null) com.handytools.app.I18n.fmt("Total looks off: the items add to %@, the receipt says %@. Pick one below and tap Add to sheet.", money(m.fromLines), money(m.printed))
                                  else com.handytools.app.I18n.t("Check the total against the receipt below, then tap Add to sheet.")
                        com.handytools.app.tools.receipts.ExpenseSheet.hold(why, com.handytools.app.tools.receipts.ExpenseSheet.Held(r.merchant, r.purchaseMs, rules.total ?: r.total.filter { it.isDigit() || it == '.' }.toDoubleOrNull(),
                            rules.tax, rules.tip, rules.subtotal, com.handytools.app.tools.receipts.ReceiptExtras.currency(input.text), items, com.handytools.app.tools.receipts.ReceiptExtras.category(r.merchant + " " + input.text)))
                        Outcome.Stopped(why)
                    }
                    else Outcome.Done(Payload.Words(TextTidy.expenseRow(r.purchaseMs, r.merchant, r.total, r.tax)))
                }
                b == Block.ADD_TO_LIST && input is Payload.Words -> {
                    // Every run adds to the same sheet (one per month by default) and hands back the whole sheet.
                    // The expense sheet the person picked or made (26 Dec) is the one every receipt helper fills.
                    val name = runCatching { com.handytools.app.tools.receipts.ExpenseSheet.target(com.handytools.app.HandyApp.instance, step.settings["list"]) { TextTidy.fileName(it, "List", ext = "csv") } }
                        .getOrElse { TextTidy.fileName(step.settings["list"] ?: TextTidy.DEFAULT_LIST, "List", ext = "csv") }
                    val file = runCatching { java.io.File(java.io.File(com.handytools.app.HandyApp.instance.filesDir, "lists").also { it.mkdirs() }, name) }.getOrNull()
                    val old = if (dryRun) "" else runCatching { file?.takeIf { it.exists() }?.readText() ?: "" }.getOrDefault("")
                    val merged = TextTidy.mergedList(old, if ('\t' in input.text) StepReading.sheet(input.text) else input.text)
                    if (merged.isEmpty()) none()
                    else if (!dryRun && (file == null || runCatching { file.writeText(merged); if (com.handytools.app.tools.receipts.ExpenseCheck.isExpenseHeader(merged.lines().first())) com.handytools.app.tools.receipts.ExpenseSheet.mirror(com.handytools.app.HandyApp.instance, name) }.isFailure)) fail()
                    else Outcome.Done(Payload.Doc(merged.toByteArray(), "csv"))
                }
                b == Block.SUMMARIZE && input is Payload.Words -> {
                    val n = (step.settings["sentences"]?.toIntOrNull() ?: 3).coerceAtLeast(1)
                    val s = VoiceText.sumUp(input.text, n)
                    if (s.isEmpty()) none() else Outcome.Done(Payload.Words(TextTidy.summaryText(s, step.settings["format"] == "bullets")))
                }
                b == Block.ACTION_ITEMS && input is Payload.Words -> {
                    val items = VoiceText.sentences(input.text).filter { VoiceText.TODO.containsMatchIn(it) }
                    if (items.isEmpty()) none() else Outcome.Done(Payload.Words(items.joinToString("\n") { "• $it" }))
                }
                b == Block.SCAM_CHECK && input is Payload.Words ->
                    if (input.text.isBlank()) none() else {
                        val r = com.handytools.app.tools.shield.ScamAnalyzer.analyze(input.text)
                        Outcome.Done(Payload.Words(TextTidy.scamReport(r.verdict.label, r.findings.sortedByDescending { it.weight }.map { it.title },
                            r.links.filter { it.issues.isNotEmpty() }.map { "Link ${it.host}: ${it.issues.joinToString("; ")}" },
                            com.handytools.app.tools.shield.ScamAnalyzer.advice(r).firstOrNull())))
                    }
                b == Block.CLEAN_LINKS && input is Payload.Words ->
                    TextTidy.cleanLinks(input.text)?.let { Outcome.Done(Payload.Words(it)) } ?: none()
                b == Block.MAKE_QR && input is Payload.Words ->
                    if (input.text.isBlank()) none()
                    else com.handytools.app.tools.power.CodesEngine.qrStyled(input.text.trim(), step.settings["style"], correction = TextTidy.qrCorrection(step.settings["sturdiness"]))?.let { Outcome.Done(Payload.Pic(it)) }
                        ?: Outcome.Stopped(com.handytools.app.I18n.t("Make a QR code couldn't fit that much text into one code. Try something shorter."))
                b == Block.PHOTO_PDF && input is Payload.Pic -> {
                    Outcome.Done(Payload.Doc(onePdf(listOf(input.bmp), pageSize = step.settings["pagesize"] ?: "auto"), "pdf"))
                }
                b == Block.CLEAN_TEXT && input is Payload.Words ->
                    TextTidy.clean(input.text, TextTidy.reflowsToParagraph(step.settings["shape"])).let { if (it.isEmpty()) none() else Outcome.Done(Payload.Words(it)) }
                b == Block.PULL_DETAILS && input is Payload.Words ->
                    TextTidy.details(input.text).let { if (it.isEmpty()) none() else Outcome.Done(Payload.Words(it.text)) }
                b == Block.MAKE_TABLE && input is Payload.Words ->
                    StepReading.sheet(input.text).let { if (it.isEmpty()) none() else { val d = com.handytools.app.tools.scancsv.DataGrab.doubts(com.handytools.app.tools.scancsv.DataGrab.tableRows(input.text).first, true)
                        Outcome.Done(Payload.Doc(it.toByteArray(), "csv"), doubt = if (d.isEmpty()) null else com.handytools.app.I18n.f("Look at these cells again before you use the sheet: %@.", d.joinToString(", "))) } }
                b == Block.SHRINK && input is Payload.Pic -> {
                    val mb = step.settings["mb"]?.toDoubleOrNull() ?: 2.0
                    val e = com.handytools.app.tools.power.Smaller.photo(input.bmp, com.handytools.app.tools.Bytes.of(mb.coerceAtLeast(0.01)), input.size)
                    Outcome.Done(Payload.Doc(e.bytes, "jpg"))
                }
                b == Block.STAMP && input is Payload.Pic -> {
                    // Burned into the picture, so the signature can't be lifted off the page afterwards.
                    val spots = StampPlan.parse(step.settings["marks"] ?: StampPlan.STANDARD)
                    val ctx = com.handytools.app.HandyApp.instance
                    val sig = if (spots.any { it.mark == StampPlan.SIG }) StampBook.signature(ctx) else null
                    val name = StampBook.name(ctx).trim()
                    when {
                        spots.isEmpty() -> Outcome.Stopped(com.handytools.app.I18n.t("Sign and stamp has nothing to place. Turn on the signature, your name or the date."))
                        spots.any { it.mark == StampPlan.SIG } && sig == null -> Outcome.Stopped(com.handytools.app.I18n.t("Sign and stamp needs your signature. Edit the tool and draw it."))
                        spots.any { it.mark == StampPlan.NAME } && name.isEmpty() -> Outcome.Stopped(com.handytools.app.I18n.t("Sign and stamp needs your name. Edit the tool and type it in."))
                        else -> Outcome.Done(Payload.Pic(StampBook.render(input.bmp, spots, sig, name, java.util.Date())))
                    }
                }
                b == Block.WATERMARK && input is Payload.Pic -> {
                    // Repeats the line diagonally across the whole picture, see-through, so it can't be cropped away.
                    // The date is stamped at run time, so a copy made today can't be passed off later.
                    val line = TextTidy.watermarkLine(step.settings["text"] ?: "", java.util.Date(), step.settings["date"] != "no")
                    val out = input.bmp.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
                    val c = android.graphics.Canvas(out)
                    val size = maxOf(14f, minOf(out.width, out.height) / 20f)
                    val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(115, 255, 255, 255); textSize = size; isFakeBoldText = true }
                    val edge = android.graphics.Paint(fill).apply { color = android.graphics.Color.argb(115, 0, 0, 0); style = android.graphics.Paint.Style.STROKE; strokeWidth = size / 14f }
                    val tw = fill.measureText(line)
                    val reach = Math.hypot(out.width.toDouble(), out.height.toDouble()).toFloat() / 2f
                    c.translate(out.width / 2f, out.height / 2f); c.rotate(-30f)
                    var y = -reach; var row = 0
                    while (y < reach) {
                        var x = -reach - if (row % 2 == 0) 0f else tw / 2f
                        while (x < reach) { c.drawText(line, x, y, edge); c.drawText(line, x, y, fill); x += tw + size * 2 }
                        y += size * 3.6f; row++
                    }
                    Outcome.Done(Payload.Pic(out))
                }
                b == Block.RESIZE_PHOTO && input is Payload.Pic -> {
                    val px = TextTidy.pixels(step.settings["size"] ?: "") ?: return@withContext Outcome.Stopped(com.handytools.app.I18n.t("Exact pixel size needs a size like 600x600."))
                    // Scale to cover the exact size and trim the overflow evenly, so nothing is stretched.
                    val (w, h) = px
                    // A cut-out (see-through around the item) sits whole on a backdrop, as the iPhone; any other photo fills the size.
                    FunSteps.productShot(input.bmp, w, h, step.settings["backdrop"] ?: "white")?.let { return@withContext Outcome.Done(Payload.Pic(it)) }
                    val s = maxOf(w.toFloat() / input.bmp.width, h.toFloat() / input.bmp.height)
                    val sw = input.bmp.width * s; val sh = input.bmp.height * s
                    val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                    android.graphics.Canvas(out).drawBitmap(input.bmp, null, android.graphics.RectF((w - sw) / 2f, (h - sh) / 2f, (w + sw) / 2f, (h + sh) / 2f), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                    Outcome.Done(Payload.Pic(out))
                }
                b == Block.STRIP_LOCATION && input is Payload.Pic -> Outcome.Done(Payload.Doc(MediaEngine.jpeg(input.bmp, 92), "jpg"))
                b == Block.CONVERT && input is Payload.Pic ->
                    if (step.settings["format"].equals("PNG", true)) Outcome.Done(Payload.Doc(MediaEngine.png(input.bmp), "png"))
                    else Outcome.Done(Payload.Doc(MediaEngine.jpeg(input.bmp, 90), "jpg"))
                b == Block.HIDE_SENSITIVE && input is Payload.Pic -> {
                    // The same finder as the Hide faces and location page, so the same letter comes out the same both ways.
                    val rects = ArrayList<Rect>(if (step.covers == "words") emptyList() else ScrubberEngine.detectFaces(input.bmp))
                    when (step.covers) { "all", "words" -> rects.addAll(ScrubberEngine.detectText(input.bmp)); "numbers" -> rects.addAll(personalText(input.bmp)); else -> {} }
                    val style = when (step.settings["style"]) { "pixelate" -> ScrubberEngine.HideStyle.PIXELATE; "emoji" -> ScrubberEngine.HideStyle.EMOJI; else -> ScrubberEngine.HideStyle.BLOCK }
                    val out = if (rects.isEmpty()) input.bmp else ScrubberEngine.scrub(input.bmp, rects, style)
                    Outcome.Done(Payload.Doc(MediaEngine.jpeg(out, 92), "jpg"), bare = rects.isEmpty())
                }
                b == Block.BUSINESS_CARD && input is Payload.Words -> {
                    // The Business cards page's own reader: every number and address on the card, not only the first.
                    val c = CaptureClassifier.contact(input.text)
                    // A contact with only a name can't be saved or sent by most apps, so it needs a way to reach the person.
                    if (c.phones.isEmpty() && c.emails.isEmpty()) Outcome.Stopped(com.handytools.app.I18n.t("Make a contact needs a phone number or an email, and didn't find one. Try a business card or a signature."))
                    else Outcome.Done(Payload.Doc((com.handytools.app.tools.cards.CardReader.vcard(c) + "\n").toByteArray(), "vcf"))
                }
                b == Block.CALENDAR_EVENT && input is Payload.Words -> {
                    val c = CaptureClassifier.asEvent(input.text)
                    val start = c.startMs
                    if (start == null) { if (c.unsureDay) Outcome.Stopped(com.handytools.app.I18n.t("It isn't clear which day is meant. Write the date itself, like “12 December”, and try again.")) else none() }
                    else Outcome.Done(Payload.Doc(ics(c.event.ifBlank { "Event" }, start, c.endMs, c.venue).toByteArray(), "ics"))
                }
                // The newer steps (recordings, PDFs, links, codes, translating, more video) live in ExtraSteps.
                else -> ExtraSteps.apply(step, input, dryRun) ?: Outcome.Stopped(com.handytools.app.I18n.f("%@ can't use that input.", b.title))
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { fail() }
    }

    /** Only text that looks personal (long digit runs, emails) is covered, so the rest of the photo stays readable. */
    private suspend fun personalText(bmp: Bitmap): List<Rect> {
        val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            r.process(InputImage.fromBitmap(bmp, 0)).await().textBlocks
                .filter { it.text.count { c -> c.isDigit() } >= 6 || it.text.contains('@') }
                .mapNotNull { it.boundingBox }
        } catch (_: Exception) { emptyList() } finally { r.close() }
    }

    private fun ics(title: String, start: Long, end: Long?, where: String): String {
        val f = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        // Commas, semicolons and line ends have a meaning of their own in a calendar file.
        fun plain(s: String) = s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace(Regex("\r?\n"), "\\n")
        return buildString {
            append("BEGIN:VCALENDAR\nVERSION:2.0\nPRODID:-//Tenzy//EN\nBEGIN:VEVENT\n")
            append("UID:").append(start).append("@tenzy\n")
            append("DTSTAMP:").append(f.format(Date())).append('\n')
            append("DTSTART:").append(f.format(Date(start))).append('\n')
            append("DTEND:").append(f.format(Date(end ?: (start + 3_600_000L)))).append('\n')
            append("SUMMARY:").append(plain(title)).append('\n')
            if (where.isNotBlank()) append("LOCATION:").append(plain(where)).append('\n')
            append("END:VEVENT\nEND:VCALENDAR\n")
        }
    }
}

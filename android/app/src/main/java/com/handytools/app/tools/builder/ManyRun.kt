package com.handytools.app.tools.builder

import android.content.Context
import android.net.Uri
import com.handytools.app.tools.power.MediaEngine
import com.handytools.app.tools.receipts.ExpenseCheck
import com.handytools.app.tools.scancsv.DataGrab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Several things given to one tool: each is opened and run, and what comes out is put together when that makes sense
 *  (four receipts: one sheet with four rows; four pages read: one text; PDFs for a "one PDF" tool: one PDF). */
internal object ManyRun {
    suspend fun open(ctx: Context, uri: Uri, kind: Kind): Payload? = withContext(Dispatchers.IO) {
        runCatching {
            when (kind) {
                Kind.VIDEO -> Payload.Clip(uri)
                Kind.PDF -> BuilderInputs.bytes(ctx, uri)?.let { Payload.Doc(it, "pdf") }
                Kind.AUDIO -> BuilderInputs.bytes(ctx, uri)?.let { Payload.Doc(it, BuilderInputs.audioExt(ctx, uri)) }
                else -> com.handytools.app.SafeBitmap.decode(ctx, uri, 4096)?.let { Payload.Pic(it, uri, MediaEngine.sizeOf(ctx, uri)) }
            }
        }.getOrNull()
    }

    /** What a file is called in the list of results. */
    fun name(ctx: Context, uri: Uri): String = runCatching { MediaEngine.displayName(ctx, uri) }.getOrNull().orEmpty()

    /** A video that no step has touched yet is still the person's own file: a copy to join from. */
    suspend fun asFile(ctx: Context, p: Payload): Payload = if (p !is Payload.Clip || p.uri.scheme == "file") p else withContext(Dispatchers.IO) {
        runCatching {
            val f = java.io.File(java.io.File(ctx.cacheDir, "video-steps").also { it.mkdirs() }, "in-${System.nanoTime()}.mp4")
            (ctx.contentResolver.openInputStream(p.uri) ?: throw java.io.FileNotFoundException("this file can\'t be opened")).use { i -> f.outputStream().use { i.copyTo(it) } }
            Payload.Clip(Uri.fromFile(f))
        }.getOrDefault(p)
    }

    /** Kept until the end so it can be put together: words and sheets, which are small. Pictures and videos stay as files. */
    fun small(p: Payload): Payload? = p.takeIf { it is Payload.Words || (it is Payload.Doc && it.ext == "csv") }

    /** One result for everything in [made], or null when each stays its own file. */
    fun together(chain: Chain, made: List<Payload>): Payload? {
        if (made.size < 2) return null
        val sheets = made.mapNotNull { (it as? Payload.Doc)?.takeIf { d -> d.ext == "csv" }?.bytes?.toString(Charsets.UTF_8) }
        if (sheets.size == made.size) {
            // A running sheet comes back whole each time, so the last one has every row. Other tables are put under each other.
            val all = if (chain.steps.last().block == Block.ADD_TO_LIST) sheets.last() else sheets.reduce { a, b -> TextTidy.mergedList(a, b) }
            return workbook(all, chain.name)
        }
        val words = made.mapNotNull { (it as? Payload.Words)?.text }
        if (words.size != made.size) return null
        // Rows of a receipt are a table, not a text.
        if (chain.steps.last().block in listOf(Block.EXPENSE_ROW, Block.PULL_RECEIPT)) return workbook(words.reduce { a, b -> TextTidy.mergedList(a, b) }, chain.name)
        return Payload.Words(words.joinToString("\n\n"))
    }

    private fun workbook(csv: String, name: String): Payload? {
        val rows = csv.lines().filter { it.isNotBlank() }.map { ExpenseCheck.fields(it) }
        return DataGrab.workbook(rows, name.take(28), rows.size > 1)?.let { Payload.Doc(it, "xlsx") }
    }
}

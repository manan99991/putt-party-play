package com.handytools.app.tools.pdf

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.ExampleCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Make Searchable (the iPhone's Make Searchable): a scanned PDF's pages are read on the phone and their words laid
 * invisibly over each page, so Find, select and copy work in any PDF app. Page-by-page progress with time left, then
 * the words the finished file can now find, shown before Share or Save.
 */
@Composable
fun PdfSearchableScreen() {
    val ctx = LocalContext.current
    val page = com.handytools.app.tools.rememberKeptPage("pdfsearchable"); val scope = page.scope
    var src by page.keep("src") { mutableStateOf<File?>(null) }
    var name by page.keep("name") { mutableStateOf("Document") }
    var count by page.keep("count") { mutableStateOf(0) }
    var already by page.keep("already") { mutableStateOf(false) }
    var first by page.keep("first") { mutableStateOf<Bitmap?>(null) }
    var done by page.keep("done") { mutableStateOf(0) }
    var started by page.keep("started") { mutableLongStateOf(0L) }
    var working by page.keep("working") { mutableStateOf(false) }
    var result by page.keep("result") { mutableStateOf<File?>(null) }
    var found by page.keep("found") { mutableStateOf("") }
    var words by page.keep("words") { mutableStateOf(0) }
    var added by page.keep("added") { mutableStateOf(0) }
    var left by page.keep("left") { mutableStateOf(0) }
    var note by page.keep("note") { mutableStateOf<String?>(null) }

    page.hold { com.handytools.app.tools.KeptPage.Made(listOfNotNull(result)) }

    PowerToolPage("pdfsearchable") {
        val r = result; val s = src
        when {
            r != null -> {
                Text(if (added == 0 && left > 0) I18n.t("Every word can be found already, so nothing was changed.") else I18n.t("Searchable now") + " — $words " + I18n.t("words found"), fontSize = 13.sp, color = Color(0xFF22C55E), modifier = Modifier.testTag("search-done"))
                if (left > 0 && added > 0) Text(I18n.f("%d pages had their words already and were left as they were.", left), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Text(I18n.t("The pages look exactly as before. Here's the text it can now find and copy:"), fontSize = 13.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, Handy.palette.border, RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState()).padding(12.dp)) {
                    SelectionContainer {
                        Text(found.ifBlank { I18n.t("(No readable words were found — the scan may be too faint or handwritten.)") },
                            fontSize = 14.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.testTag("search-text"))
                    }
                }
                Spacer(Modifier.height(10.dp))
                ResultCard(r, "application/pdf", null, "$count " + I18n.t(if (count == 1) "page" else "pages") + " · " + r.name, stays = true) { result = null; src = null }
            }
            s == null -> {
                PdfPicker("Choose a scanned PDF and Tenzy will read every page so you can search and copy its text.") { uri ->
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { PdfCore.copyDrawn(ctx, uri) }
                        val n = f?.let { withContext(Dispatchers.IO) { PdfCore.pageCount(it) } } ?: 0
                        if (f == null || n == 0) { note = I18n.t("That PDF couldn't be opened. It may be damaged or locked with a password."); return@launch }
                        already = withContext(Dispatchers.IO) { Searchable.hasText(PdfMarkup.text(ctx, f)) }
                        first = withContext(Dispatchers.IO) { PdfCore.render(f, 0, 900) }
                        src = f; count = n; name = PdfCore.name(ctx, uri); note = null
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 8.dp)) }
                ExampleCard("A scan that used to be just a picture — now Find and copy work on its words.") {
                    Column {
                        Text("Invoice 2041 · Total due $412.50", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                        Text(I18n.t("Search “412” → found on page 1"), fontSize = 12.sp, color = Color(0xFF22C55E))
                    }
                }
            }
            else -> {
                first?.let { Image(remember(it) { it.asImageBitmap() }, I18n.t("Preview"), contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(10.dp))) }
                Text("$count " + I18n.t(if (count == 1) "page" else "pages"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (already) Text(I18n.t("This PDF already has searchable text. Tenzy reads every page again and adds only what is missing."),
                    fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger) }
                Spacer(Modifier.height(12.dp))
                if (working) WorkProgress(I18n.f("Reading page %@ of %@…", minOf(count, done + 1), count), done, count, started)
                HPrimaryButton(if (working) "Working…" else "Make it searchable", enabled = !working, modifier = Modifier.testTag("search-go")) {
                    working = true; done = 0; started = System.currentTimeMillis(); note = null
                    page.long {
                        val out = PdfCore.out(ctx, safeBase(name) + " (searchable).pdf")
                        var kept = 0
                        val made = withContext(Dispatchers.IO) { PdfMarkup.searchable(ctx, s, out, every = already, left = { kept = it }) { d, _ -> done = d } }
                        if (made == null) { working = false; note = I18n.t("Couldn't read that PDF — try again."); return@long }
                        // Preview what the REAL output can now find.
                        val text = withContext(Dispatchers.IO) { PdfMarkup.text(ctx, out) }
                        found = text.take(4000) + if (text.length > 4000) "…" else ""; words = Searchable.words(text)
                        added = made; left = kept
                        working = false; result = out
                    }
                }
                HTextButton(I18n.t("Choose a different PDF")) { src = null; first = null; note = null }
            }
        }
    }
}

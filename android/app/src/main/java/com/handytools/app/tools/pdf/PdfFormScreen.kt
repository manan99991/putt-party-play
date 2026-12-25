package com.handytools.app.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.LocalOpenTool
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** My details, kept only on this phone (the iPhone keeps them in a protected file too). */
object MyDetailsStore {
    private const val P = "mydetails"
    private val keys = listOf("first", "last", "email", "phone", "street", "city", "region", "postcode", "country", "birth")
    fun load(ctx: Context): MyDetails {
        val p = ctx.getSharedPreferences(P, 0)
        val v = keys.map { p.getString(it, "") ?: "" }
        return MyDetails(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9])
    }
    fun save(ctx: Context, d: MyDetails) {
        val v = listOf(d.first, d.last, d.email, d.phone, d.street, d.city, d.region, d.postcode, d.country, d.birth)
        ctx.getSharedPreferences(P, 0).edit().apply { keys.forEachIndexed { i, k -> putString(k, v[i]) } }.apply()
    }
}

/**
 * Fill a Form (the iPhone's Fill a Form): every field of a PDF form as a simple row — text, checkboxes, choices — plus
 * "Fill from My details" for the name, address, email, phone and dates forms always ask. The answers go into the
 * form's own fields, so it stays a working form. A flat or scanned form has its printed blanks found, and the answers typed on them.
 */
@Composable
fun PdfFormScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val openTool = LocalOpenTool.current
    var src by remember { mutableStateOf<File?>(null) }
    var name by remember { mutableStateOf("Form") }
    var fields by remember { mutableStateOf<List<FormField>>(emptyList()) }
    val values = remember { mutableStateMapOf<String, String>() }
    var first by remember { mutableStateOf<Bitmap?>(null) }
    var me by remember { mutableStateOf(MyDetailsStore.load(ctx)) }
    var editingMe by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<File?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var filled by remember { mutableStateOf(0) }
    // The printed blanks of a form that has no fields, found by reading its pages.
    var blanks by remember { mutableStateOf<List<FormBlanks.Blank>>(emptyList()) }
    var looking by remember { mutableStateOf(false) }
    val today = remember { DateFormat.getDateInstance(DateFormat.SHORT).format(Date()) }

    fun fillFromMe(): Int {
        var n = 0
        fields.filter { it.kind == FormField.Kind.TEXT && (values[it.id] ?: it.value).isBlank() }.forEach { f ->
            me.value(f.name, today)?.let { values[f.id] = it; n++ }
        }
        return n
    }

    PowerToolPage("pdfform", compactHeader = src != null) {
        com.handytools.app.tools.AskBeforeLeaving(result == null && src != null && values.values.any { it.isNotBlank() })
        val r = result; val s = src
        when {
            r != null -> {
                Text(I18n.t("Filled") + " — " + countLine(filled, "1 answer", "answers"), fontSize = 13.sp, color = Color(0xFF22C55E))
                Spacer(Modifier.height(8.dp))
                ResultCard(r, "application/pdf", preview, I18n.t(if (blanks.isEmpty()) "It's still a working form — you or anyone can change the answers later." else "The answers are typed onto the page. Check each one is on its line, then sign it with Sign if it needs that.")) { result = null; preview = null; src = null; blanks = emptyList(); looking = false; fields = emptyList(); values.clear() }
                HTextButton(I18n.t("Keep editing")) { result = null; preview = null }
            }
            s == null -> {
                PdfPicker("Choose a PDF form — an application, a tax or school form — and fill it in here.") { uri ->
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { PdfCore.copy(ctx, uri) }
                        if (f == null) { note = I18n.t("Couldn't open that PDF."); return@launch }
                        val list = withContext(Dispatchers.IO) { runCatching { PdfMarkup.fields(ctx, f) } }
                        if (list.exceptionOrNull() is PdfMarkup.Locked) { note = I18n.t("That PDF is password-locked — take the lock off with Lock a PDF first."); return@launch }
                        fields = list.getOrDefault(emptyList()); values.clear(); blanks = emptyList(); looking = fields.isEmpty()
                        first = withContext(Dispatchers.IO) { PdfCore.render(PdfMarkup.drawn(ctx, f), 0, 900) }
                        name = PdfCore.name(ctx, uri); src = f; note = null
                        if (looking) {
                            val found = withContext(Dispatchers.Default) { runCatching { FormBlanks.read(f) }.getOrDefault(emptyList()) }
                            if (src === f) { blanks = found; fields = found.mapIndexed { i, b -> FormField("blank-$i", b.page, b.label, FormField.Kind.TEXT, "") } }
                            looking = false
                        }
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = com.handytools.app.ui.HandyColors.Danger, modifier = Modifier.padding(top = 8.dp)) }
                ExampleCard("Every box of the form as a simple row — your name, address and today's date filled in one tap.") { FormExample() }
            }
            looking -> {
                first?.let { PageImage(it, 260) }
                Spacer(Modifier.height(8.dp))
                WorkProgress("Looking for the blanks to fill…")
            }
            fields.isEmpty() -> {
                first?.let { PageImage(it, 260) }
                Spacer(Modifier.height(8.dp))
                Text(I18n.t("This PDF has no fillable boxes — it's a flat form."), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                Text(I18n.t("You can still fill it: open Sign a PDF and type anywhere on the page, then add your signature."), fontSize = 13.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(10.dp))
                HPrimaryButton("Type on it with Sign a PDF") { openTool?.invoke("pdfsign") }
                HTextButton(I18n.t("Choose a different PDF")) { src = null; blanks = emptyList(); looking = false; fields = emptyList() }
            }
            else -> {
                first?.let { PageImage(it, 200) }
                Text("${fields.size} " + I18n.t(if (fields.size == 1) "field" else "fields"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                if (blanks.isNotEmpty()) Text(I18n.t("This form has no real boxes, so Tenzy found its printed blanks. Your answers are typed onto the page."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Spacer(Modifier.height(8.dp))
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        HSecondaryButton("Fill from My details", Modifier.testTag("form-mydetails")) {
                            if (me.isEmpty) { editingMe = true; note = I18n.t("Add your details below first — they're kept only on this phone.") }
                            else { val n = fillFromMe(); note = if (n == 0) I18n.t("No empty fields matched your details.") else I18n.f("Filled %@ fields from My details — check them below.", n) }
                        }
                        HTextButton(I18n.t(if (editingMe) "Hide My details" else "My details")) { editingMe = !editingMe }
                        if (editingMe) {
                            val set: (MyDetails) -> Unit = { me = it; MyDetailsStore.save(ctx, it) }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DetailField("First name", me.first, Modifier.weight(1f)) { set(me.copy(first = it)) }
                                DetailField("Last name", me.last, Modifier.weight(1f)) { set(me.copy(last = it)) }
                            }
                            DetailField("Email", me.email) { set(me.copy(email = it)) }
                            DetailField("Phone", me.phone) { set(me.copy(phone = it)) }
                            DetailField("Street address", me.street) { set(me.copy(street = it)) }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DetailField("City", me.city, Modifier.weight(1f)) { set(me.copy(city = it)) }
                                DetailField("State / county", me.region, Modifier.weight(1f)) { set(me.copy(region = it)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DetailField("Postcode / ZIP", me.postcode, Modifier.weight(1f)) { set(me.copy(postcode = it)) }
                                DetailField("Country", me.country, Modifier.weight(1f)) { set(me.copy(country = it)) }
                            }
                            DetailField("Date of birth", me.birth) { set(me.copy(birth = it)) }
                            Text(I18n.t("Kept only on this phone, never sent anywhere."), fontSize = 11.sp, color = Handy.palette.textSecondary)
                        }
                    }
                }
                note?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 6.dp)) }
                val multiPage = fields.any { it.page > 0 }
                fields.forEach { f -> FieldRow(f, values[f.id] ?: f.value, multiPage) { values[f.id] = it } }
                Spacer(Modifier.height(12.dp))
                if (working) WorkProgress("Filling your form…")
                HPrimaryButton(if (working) "Working…" else "Fill & preview", enabled = !working, modifier = Modifier.testTag("form-go")) {
                    working = true
                    val vals = values.toMap()
                    val flat = blanks; val answers = fields.map { vals[it.id].orEmpty() }
                    val firstPage = fields.firstOrNull { vals[it.id] != null }?.page ?: 0
                    scope.launch {
                        val out = PdfCore.out(ctx, safeBase(name, "Form") + " (filled).pdf")
                        val ok = withContext(Dispatchers.IO) { if (flat.isEmpty()) PdfMarkup.fill(ctx, s, out, vals) else FormBlanks.type(ctx, s, out, flat, answers) }
                        // Check the REAL output by reopening it: how many answers it now holds, and the page it shows.
                        val back = if (ok && flat.isEmpty()) withContext(Dispatchers.IO) { runCatching { PdfMarkup.fields(ctx, out) }.getOrDefault(emptyList()) } else emptyList()
                        preview = if (ok) withContext(Dispatchers.IO) { PdfCore.render(PdfMarkup.drawn(ctx, out), firstPage, 900) } else null
                        working = false
                        if (!ok || preview == null) { note = I18n.t("Couldn't save the form — try again."); return@launch }
                        filled = if (flat.isEmpty()) back.count { it.value.isNotEmpty() } else answers.count { it.isNotBlank() }; result = out
                    }
                }
                HTextButton(I18n.t("Choose a different PDF")) { src = null; blanks = emptyList(); looking = false; fields = emptyList(); values.clear() }
            }
        }
    }
}

@Composable
private fun DetailField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onValue: (String) -> Unit) {
    OutlinedTextField(value, onValue, singleLine = true, label = { Text(I18n.t(label)) }, modifier = modifier)
}

@Composable
private fun PageImage(b: Bitmap, maxH: Int) {
    Image(remember(b) { b.asImageBitmap() }, I18n.t("Preview"), contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = maxH.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Handy.palette.border, RoundedCornerShape(10.dp)))
}

@Composable
private fun FieldRow(f: FormField, value: String, multiPage: Boolean, onChange: (String) -> Unit) {
    val label = f.name + if (multiPage) " · " + I18n.t("page") + " ${f.page + 1}" else ""
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        when (f.kind) {
            FormField.Kind.TEXT -> OutlinedTextField(value, onChange, label = { Text(com.handytools.app.I18n.t(label)) }, singleLine = !f.multiline,
                minLines = if (f.multiline) 2 else 1, modifier = Modifier.fillMaxWidth().testTag("form-" + f.id))
            FormField.Kind.CHECKBOX -> Row(Modifier.fillMaxWidth().clickable { onChange(if (value.isEmpty()) "1" else "") }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(value.isNotEmpty(), { onChange(if (it) "1" else "") })
                Text(com.handytools.app.I18n.t(label), color = MaterialTheme.colorScheme.onBackground)
            }
            FormField.Kind.CHOICE -> if (f.options.isEmpty()) OutlinedTextField(value, onChange, label = { Text(com.handytools.app.I18n.t(label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            else {
                var open by remember { mutableStateOf(false) }
                Text(com.handytools.app.I18n.t(label), fontSize = 12.sp, color = Handy.palette.textSecondary)
                Column {
                    HSecondaryButton(value.ifEmpty { I18n.t("Choose…") }) { open = true }
                    DropdownMenu(open, { open = false }) {
                        f.options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { onChange(o); open = false }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormExample() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("Full name" to "Alex Sample", "Email" to "alex@example.com", "Date" to DateFormat.getDateInstance(DateFormat.SHORT).format(Date())).forEach { (k, v) ->
            Row { Text(I18n.t(k), fontSize = 12.sp, color = Handy.palette.textSecondary, modifier = Modifier.weight(0.4f)); Text(v, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(0.6f)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(true, null); Text(I18n.t("I agree to the terms"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground) }
    }
}

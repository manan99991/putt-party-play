package com.handytools.app.tools.cards

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.I18n
import com.handytools.app.I18n.t
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.SafeBitmap
import com.handytools.app.tools.Share
import com.handytools.app.tools.power.CodesEngine
import com.handytools.app.ui.BigToggle
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HChip
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** One card read, ready to check: the card's picture, what it says, and the contact made from it. */
class CardEntry(val id: String = UUID.randomUUID().toString(), card: CardReader.Card, val raw: String, val front: Bitmap?) {
    var card by mutableStateOf(card)
}

/** The cards in a photo, usually one: each one's part of the picture and its text, row by row, so a two-column card's sides stay apart ("Name    Company"). */
suspend fun cardsIn(photo: Bitmap): List<Pair<Bitmap, String>> {
    val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    fun words(lines: List<Pair<android.graphics.Rect, String>>): String {
        val rows = ArrayList<MutableList<Pair<android.graphics.Rect, String>>>()
        for (p in lines.sortedBy { it.first.centerY() }) {
            val row = rows.lastOrNull { r0 -> r0.any { kotlin.math.abs(it.first.centerY() - p.first.centerY()) < 0.5 * maxOf(it.first.height(), p.first.height()) } }
            if (row != null) row.add(p) else rows.add(arrayListOf(p))
        }
        return rows.joinToString("\n") { r0 -> r0.sortedBy { it.first.left }.joinToString("    ") { it.second } }
    }
    return try {
        val t = r.process(InputImage.fromBitmap(photo, 0)).await()
        val lines = t.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { it to l.text } }
        val spots = lines.map { (b, s) -> com.handytools.app.tools.receipts.ReceiptRows.Spot(s, b.left, b.top, b.right, b.bottom) }
        val parts = CardReader.apart(spots)
        if (parts.size < 2) listOf(photo to words(lines)) else parts.sortedBy { p -> p.minOf { it.top } * 4L + p.minOf { it.left } }.map { part ->
            // A little room round the words, up to where the next card's begin.
            val pad = part.maxOf { it.bottom - it.top }
            val x = (part.minOf { it.left } - pad).coerceAtLeast(0); val y = (part.minOf { it.top } - pad).coerceAtLeast(0)
            val w = (part.maxOf { it.right } + pad).coerceAtMost(photo.width) - x; val h = (part.maxOf { it.bottom } + pad).coerceAtMost(photo.height) - y
            Bitmap.createBitmap(photo, x, y, w.coerceAtLeast(1), h.coerceAtLeast(1)) to words(lines.filterIndexed { i, _ -> spots[i] in part })
        }
    } catch (_: Throwable) { listOf(photo to "") } finally { r.close() }
}

/** All the words of a card photo, one card after another. */
suspend fun cardText(photo: Bitmap): String = cardsIn(photo).joinToString("\n") { it.second }

/**
 * Business Cards (the iPhone's BusinessCardsView, ported 14 Dec): scan one card or a whole stack (front and back), see
 * each as a contact you can fix before anything is saved, then save to Contacts (never a duplicate), set a follow-up
 * reminder with where you met, look them up on LinkedIn, or share as a contact file or QR code.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BusinessCardsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries = remember { mutableStateListOf<CardEntry>() }
    val notCards = remember { mutableStateListOf<String>() }
    var reading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var started by remember { mutableStateOf(0L) }
    var twoSided by remember { mutableStateOf(false) }
    var place by remember { mutableStateOf("") }
    var followUp by remember { mutableStateOf(7) }
    var note by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun read(uris: List<Uri>) {
        if (uris.isEmpty()) return
        reading = true; progress = 0f; error = null; note = null; started = System.currentTimeMillis()
        val pair = twoSided
        scope.launch {
            val texts = ArrayList<Pair<Bitmap?, String>>()
            uris.take(30).forEachIndexed { i, u ->
                val b = withContext(Dispatchers.IO) { SafeBitmap.decode(ctx, u, 2400) }
                // Front and back are one card each; otherwise a photo may hold several.
                val cards = if (b == null) emptyList() else cardsIn(b)
                if (b == null) texts.add(null to "") else if (pair) texts.add(b to cards.joinToString("\n") { it.second }) else texts.addAll(cards)
                progress = (i + 1f) / minOf(30, uris.size)
            }
            val found = ArrayList<CardEntry>(); val other = ArrayList<String>()
            var i = 0
            while (i < texts.size) {
                val (img, txt) = texts[i]
                if (pair && i + 1 < texts.size) {
                    val back = texts[i + 1].second
                    val both = txt + "\n" + back
                    if (CardReader.looksLikeCard(both)) found.add(CardEntry(card = CardReader.merge(CardReader.card(txt), CardReader.card(back)), raw = both, front = img))
                    else if (both.isNotBlank()) other.add(both)
                    i += 2; continue
                }
                if (CardReader.looksLikeCard(txt)) found.add(CardEntry(card = CardReader.card(txt), raw = txt, front = img))
                else if (txt.isNotBlank()) other.add(txt)
                i++
            }
            reading = false
            entries.addAll(found); notCards.addAll(other)
            if (found.isEmpty() && other.isEmpty()) error = t("Couldn't read any words in that — try a sharper photo with the card filling the frame.")
        }
    }
    val picker = com.handytools.app.tools.rememberManyPhotos(30) { read(it) }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val uris = com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.fromActivityResultIntent(res.data)?.pages?.map { it.imageUri } ?: emptyList()
        read(uris)
    }
    fun scan() {
        val fallback = { error = t("The camera scanner isn't available on this phone, so choose photos instead."); picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        val activity = com.handytools.app.tools.power.DocEngine.findActivity(ctx) ?: return fallback()
        try {
            val options = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder().setGalleryImportAllowed(true).setPageLimit(30)
                .setResultFormats(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
            com.google.mlkit.vision.documentscanner.GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                .addOnSuccessListener { s -> try { scanner.launch(IntentSenderRequest.Builder(s).build()) } catch (_: Throwable) { fallback() } }
                .addOnFailureListener { fallback() }
        } catch (_: Throwable) { fallback() }
    }
    var pendingAll by remember { mutableStateOf(false) }
    // The ones that are in Contacts now, so leaving loses nothing of them.
    var inContacts by remember { mutableStateOf<Set<String>>(emptySet()) }
    val askWrite = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) pendingAll = true else error = t("Tenzy needs Contacts access to save them all at once — allow it in Settings, or save each card on its own.")
    }
    fun saveAll() {
        val need = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
        if (need.any { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }) { askWrite.launch(need); return }
        val list = entries.toList(); val where = place; val days = followUp
        scope.launch {
            var added = 0; var skipped = 0
            withContext(Dispatchers.IO) {
                for (e in list) {
                    if (CardContacts.existing(ctx, e.card) != null) { skipped++; continue }
                    if (CardContacts.insert(ctx, e.card, CardReader.metNote(where), e.front)) { added++; FollowUp.set(ctx, e.card, where, days) }
                }
            }
            inContacts = inContacts + list.map { it.id }
            note = t("Saved") + " $added " + t("to Contacts") + (if (skipped > 0) " · $skipped " + t("already there") else "")
        }
    }
    androidx.compose.runtime.LaunchedEffect(pendingAll) { if (pendingAll) { pendingAll = false; saveAll() } }

    PowerToolPage("cards", compactHeader = entries.isNotEmpty()) {
        com.handytools.app.tools.AskForWork(entries.filter { it.id !in inContacts }.map { it.card }.ifEmpty { null })
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Cards that were read come first; the ways to add more go under them.
            val more: @Composable () -> Unit = {
            HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (reading) WorkProgress("Reading your cards…", (progress * 10_000).toInt(), 10_000, started)
                    else {
                        HPrimaryButton("Scan cards with the camera", Modifier.fillMaxWidth().testTag("cards-scan")) { scan() }
                        HSecondaryButton("Choose card photos", Modifier.fillMaxWidth().testTag("cards-pick")) {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        com.handytools.app.tools.power.SuggestedPhotos(com.handytools.app.tools.power.PhotoKinds.Kind.CARD) { read(listOf(it)) }
                    }
                    BigToggle(t("My cards have a back side — pair them front, back"), twoSided) { twoSided = it }
                    Text(t("Scan a whole stack in one go — each card becomes its own contact."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
            }
            }
            if (entries.isEmpty() || reading) more()
            if (entries.isNotEmpty()) {
                HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t("Where did you meet?"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        OutlinedTextField(place, { place = it }, Modifier.fillMaxWidth().testTag("cards-place"), singleLine = true,
                            placeholder = { Text(t("e.g. HIMSS conference, Chicago (optional)")) })
                        Text(t("Follow-up reminder"), fontSize = 12.sp, color = Handy.palette.textSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0 to "None", 1 to "Tomorrow", 3 to "In 3 days", 7 to "In a week", 14 to "In 2 weeks").forEach { (d, label) -> HChip(label, followUp == d) { followUp = d } }
                        }
                        if (entries.size > 1) HSecondaryButton(t("Save all") + " ${entries.size} " + t("to Contacts"), Modifier.fillMaxWidth().testTag("cards-save-all")) { saveAll() }
                    }
                }
                if (entries.size > 1) Text(t("Tap ✕ on any card you don't want — it won't be saved."), fontSize = 12.sp, color = Handy.palette.textSecondary)
                entries.toList().forEach { e ->
                    androidx.compose.runtime.key(e.id) { CardEditor(e, place, followUp, onRemove = { entries.remove(e) }, onSaved = { msg -> note = msg }, onAdded = { inContacts = inContacts + e.id }) }
                }
            }
            if (entries.isNotEmpty() && !reading) more()
            notCards.toList().forEach { txt -> NotACard(txt) { notCards.remove(txt) } }
            note?.let { Text("✓ $it", fontSize = 13.sp, color = Color(0xFF16A34A)) }
            error?.let { Text(com.handytools.app.I18n.t(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun NotACard(text: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("? " + t("This doesn't look like a business card"), fontWeight = FontWeight.SemiBold, color = Color(0xFFD97706))
            Text(t("There's no phone number or email laid out like a card. Here's what it says — copy it, or try a clearer photo of the card."), fontSize = 12.sp, color = Handy.palette.textSecondary)
            Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 8, color = MaterialTheme.colorScheme.onSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton("Copy text", Modifier.weight(1f)) { com.handytools.app.tools.LongCopy.copy(ctx, "Card", text) }
                HSecondaryButton("Dismiss", Modifier.weight(1f)) { onDismiss() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardEditor(e: CardEntry, place: String, followUp: Int, onRemove: () -> Unit, onSaved: (String) -> Unit, onAdded: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var showQr by remember { mutableStateOf(false) }
    val c = e.card
    val add = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == android.app.Activity.RESULT_OK) onAdded() }
    HCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                e.front?.let { Image(it.asImageBitmap(), t("The card"), Modifier.size(width = 84.dp, height = 54.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name.ifEmpty { t("New contact") }, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(listOf(c.title, c.company).filter { it.isNotEmpty() }.joinToString(" · "), fontSize = 12.sp, color = Handy.palette.textSecondary)
                }
                TextButton(onRemove, Modifier.testTag("card-remove")) { Text("✕", color = Handy.palette.textSecondary) }
            }
            Field("Name", c.name) { e.card = e.card.copy(name = it) }
            Field("Job title", c.title) { e.card = e.card.copy(title = it) }
            Field("Company", c.company) { e.card = e.card.copy(company = it) }
            c.phones.forEachIndexed { i, p -> Field("Phone", p) { v -> e.card = e.card.copy(phones = e.card.phones.toMutableList().also { it[i] = v }) } }
            c.emails.forEachIndexed { i, m -> Field("Email", m) { v -> e.card = e.card.copy(emails = e.card.emails.toMutableList().also { it[i] = v }) } }
            Field("Website", c.website) { e.card = e.card.copy(website = it) }
            Field("Address", c.address) { e.card = e.card.copy(address = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ e.card = e.card.copy(phones = e.card.phones + "") }) { Text("+ " + t("Phone"), color = HandyColors.Accent) }
                TextButton({ e.card = e.card.copy(emails = e.card.emails + "") }) { Text("+ " + t("Email"), color = HandyColors.Accent) }
            }
            HPrimaryButton("Save to Contacts", Modifier.fillMaxWidth().testTag("card-save")) {
                scope.launch {
                    val dup = withContext(Dispatchers.IO) { CardContacts.existing(ctx, e.card) }
                    FollowUp.set(ctx, e.card, place, followUp)
                    if (dup != null) { onAdded(); onSaved(dup + " " + t("is already in your Contacts — nothing duplicated.")); return@launch }
                    // The phone's own contact screen: check once more, then Save keeps it.
                    runCatching { add.launch(CardContacts.insertIntent(e.card, CardReader.metNote(place), e.front)) }
                        .onFailure { onSaved(t("Couldn't open Contacts. Use Share contact instead.")) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CardReader.linkedIn(c)?.let { u -> HChip("Find on LinkedIn", false) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
                c.phones.firstOrNull { CardReader.digits(it).isNotEmpty() }?.let { p -> HChip("Call", false) { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + p.filter { it.isDigit() || it == '+' })).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
                c.emails.firstOrNull()?.let { m -> HChip("Email", false) { runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$m")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } }
                HChip("Share contact", false) {
                    val f = File(File(ctx.cacheDir, "cards").apply { mkdirs() }, (c.name.ifEmpty { "Contact" }).replace(Regex("[/\\\\:]"), "-") + ".vcf")
                    f.writeText(CardReader.vcard(c, CardReader.metNote(place)))
                    Share.file(ctx, f, "text/x-vcard")
                }
                HChip("QR code", showQr) { showQr = !showQr }
            }
            if (showQr) {
                val q = remember(c) { CodesEngine.qr(CardReader.vcard(c), 600) }
                q?.let { Image(it.asImageBitmap(), t("QR code"), Modifier.fillMaxWidth().height(220.dp), contentScale = ContentScale.Fit) }
                Text(t("Anyone can scan this with their camera to add the contact."), fontSize = 11.sp, color = Handy.palette.textSecondary)
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, set: (String) -> Unit) {
    OutlinedTextField(value, set, Modifier.fillMaxWidth(), singleLine = true, label = { Text(t(label)) })
}

/** Saving cards into the phone's contacts, never twice. */
object CardContacts {
    /** The name someone with this card's phone or email is already saved under, if they are (needs read access). */
    fun existing(ctx: Context, c: CardReader.Card): String? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val cr = ctx.contentResolver
        fun first(uri: Uri, col: String): String? = runCatching { cr.query(uri, arrayOf(col), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        for (e in c.emails) if (e.isNotBlank()) first(Uri.withAppendedPath(ContactsContract.CommonDataKinds.Email.CONTENT_FILTER_URI, Uri.encode(e)), ContactsContract.CommonDataKinds.Email.DISPLAY_NAME)?.let { return it }
        for (p in c.phones) if (CardReader.digits(p).length >= 7) first(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(p)), ContactsContract.PhoneLookup.DISPLAY_NAME)?.let { return it }
        return null
    }

    /** The phone's own "new contact" screen, filled in, so the person checks it and taps Save (no permission needed). */
    /** The card's picture as the contact's photo (the iPhone's: 600 px, a light JPEG), so the person is recognised later. */
    fun photoBytes(front: Bitmap?): ByteArray? = front?.let { b ->
        val k = minOf(1f, 600f / maxOf(b.width, b.height))
        val s = if (k < 1f) Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) else b
        java.io.ByteArrayOutputStream().also { s.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray()
    }

    fun insertIntent(c: CardReader.Card, note: String, front: Bitmap? = null): Intent {
        val i = Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
        i.putExtra(ContactsContract.Intents.Insert.NAME, c.name)
        if (c.company.isNotEmpty()) i.putExtra(ContactsContract.Intents.Insert.COMPANY, c.company)
        if (c.title.isNotEmpty()) i.putExtra(ContactsContract.Intents.Insert.JOB_TITLE, c.title)
        if (note.isNotEmpty()) i.putExtra(ContactsContract.Intents.Insert.NOTES, note)
        val data = ArrayList<ContentValues>()
        c.phones.filter { it.isNotBlank() }.forEach { p -> data.add(ContentValues().apply {
            put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE); put(ContactsContract.CommonDataKinds.Phone.NUMBER, p)
            put(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_WORK) }) }
        c.emails.filter { it.isNotBlank() }.forEach { m -> data.add(ContentValues().apply {
            put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE); put(ContactsContract.CommonDataKinds.Email.ADDRESS, m)
            put(ContactsContract.CommonDataKinds.Email.TYPE, ContactsContract.CommonDataKinds.Email.TYPE_WORK) }) }
        if (c.website.isNotEmpty()) data.add(ContentValues().apply {
            put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE)
            put(ContactsContract.CommonDataKinds.Website.URL, if (c.website.startsWith("http")) c.website else "https://" + c.website) })
        if (c.address.isNotEmpty()) data.add(ContentValues().apply {
            put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE)
            put(ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS, c.address)
            put(ContactsContract.CommonDataKinds.StructuredPostal.TYPE, ContactsContract.CommonDataKinds.StructuredPostal.TYPE_WORK) })
        photoBytes(front)?.let { bytes -> data.add(ContentValues().apply {
            put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE); put(ContactsContract.CommonDataKinds.Photo.PHOTO, bytes) }) }
        i.putParcelableArrayListExtra(ContactsContract.Intents.Insert.DATA, data)
        return i
    }

    /** Saves straight into the phone's contacts (for Save all). True when it worked. */
    fun insert(ctx: Context, c: CardReader.Card, note: String, front: Bitmap? = null): Boolean {
        val ops = arrayListOf(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build())
        fun data(mime: String, vararg kv: Pair<String, Any>) {
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, mime).apply { kv.forEach { (k, v) -> withValue(k, v) } }.build()
        }
        val (given, family) = CardReader.nameParts(c.name)
        if (c.name.isNotBlank()) data(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME to given, ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME to family)
        if (c.company.isNotBlank() || c.title.isNotBlank()) data(ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
            ContactsContract.CommonDataKinds.Organization.COMPANY to c.company, ContactsContract.CommonDataKinds.Organization.TITLE to c.title)
        c.phones.filter { it.isNotBlank() }.forEach { data(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Phone.NUMBER to it,
            ContactsContract.CommonDataKinds.Phone.TYPE to ContactsContract.CommonDataKinds.Phone.TYPE_WORK) }
        c.emails.filter { it.isNotBlank() }.forEach { data(ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Email.ADDRESS to it,
            ContactsContract.CommonDataKinds.Email.TYPE to ContactsContract.CommonDataKinds.Email.TYPE_WORK) }
        if (c.website.isNotBlank()) data(ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Website.URL to c.website)
        if (c.address.isNotBlank()) data(ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.StructuredPostal.FORMATTED_ADDRESS to c.address)
        if (note.isNotBlank()) data(ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Note.NOTE to note)
        photoBytes(front)?.let { data(ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Photo.PHOTO to it) }
        return runCatching { ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops) }.isSuccess
    }
}

/** "Follow up with Jane Doe — met at HIMSS", at 10 in the morning N days from now (an ordinary inexact alarm). */
object FollowUp {
    fun set(ctx: Context, c: CardReader.Card, place: String, days: Int) {
        if (days <= 0) return
        val who = c.name.ifEmpty { c.company.ifEmpty { I18n.t("your new contact") } }
        val text = I18n.t("Follow up with") + " " + who + " — " + CardReader.metNote(place)
        val at = java.time.LocalDate.now().plusDays(days.toLong()).atTime(10, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val id = (who + at).hashCode()
        val pi = PendingIntent.getBroadcast(ctx, id, Intent(ctx, FollowUpReceiver::class.java).putExtra("text", text).putExtra("id", id)
            .putExtra("phone", c.phones.firstOrNull().orEmpty()), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ctx.getSystemService(AlarmManager::class.java)?.setWindow(AlarmManager.RTC_WAKEUP, at, 30 * 60_000L, pi)
    }
}

class FollowUpReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.createNotificationChannel(NotificationChannel("followups", I18n.t("Follow-ups"), NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(ctx, 7820, Intent(ctx, MainActivity::class.java).putExtra("route", "cards")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val text = intent.getStringExtra("text").orEmpty()
            val b = NotificationCompat.Builder(ctx, "followups").setSmallIcon(R.drawable.ic_notif).setContentTitle(I18n.t("Time to follow up"))
                .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true)
            intent.getStringExtra("phone")?.takeIf { it.isNotBlank() }?.let { p ->
                b.addAction(0, I18n.t("Call"), PendingIntent.getActivity(ctx, 7821, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + p.filter { it.isDigit() || it == '+' }))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
            }
            nm.notify(intent.getIntExtra("id", 7822), b.build())
        }
    }
}

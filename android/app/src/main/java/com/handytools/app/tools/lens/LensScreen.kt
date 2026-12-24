package com.handytools.app.tools.lens

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.handytools.app.tools.Share
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.NoteText
import com.handytools.app.ui.PowerToolPage
import kotlinx.coroutines.launch
import java.util.Locale
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Arrangement

/** Lens — grab text from a photo or paste it, then listen to it read aloud or boil it down to the
 *  gist. Merges the old OCR + read-aloud idea into one. OCR + TTS + gist run on every phone. */
@Composable
fun LensScreen() {
    PowerToolPage("lens") { LensContent() }
}

/** The reader itself (snap or paste, listen, gist), also shown inside See & Read's "Read text" so it never leaves the hub. */
@Composable
fun LensContent() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(TextFieldValue("")) }
    var working by remember { mutableStateOf(false) }
    var gist by remember { mutableStateOf("") }
    var speaking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val tts = remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(ctx) { }
        tts.value = engine
        onDispose { engine.stop(); engine.shutdown() }
    }

    fun usePhoto(uri: Uri?) {
        if (uri == null) return
        val bmp = com.handytools.app.SafeBitmap.decode(ctx, uri) ?: return
        working = true; gist = ""; error = null
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { working = false; text = TextFieldValue(com.handytools.app.tools.ReadingOrder.of(it)); if (it.text.isBlank()) error = "No readable text found in that image." }
            .addOnFailureListener { working = false; error = "Couldn't read text from that image. Try another photo." }
    }
    val picker = com.handytools.app.tools.rememberLinePhotos(busy = { working }) { uri -> usePhoto(uri) }
    val camera = com.handytools.app.ui.rememberCamera { usePhoto(it) }

    // Read a sentence at a time, so it can skip on, go back and say how long is left.
    val sentences = remember(text.text) { LensEngine.sentences(text.text) }
    var at by remember(text.text) { mutableStateOf(0) }
    fun listenTo(engine: TextToSpeech) = engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
        override fun onStart(id: String?) { id?.removePrefix("s")?.toIntOrNull()?.let { n -> ContextCompat.getMainExecutor(ctx).execute { at = n } } }
        override fun onDone(id: String?) { if (id == "s${sentences.size - 1}") ContextCompat.getMainExecutor(ctx).execute { speaking = false; at = 0 } }
        @Deprecated("Deprecated in Java") override fun onError(id: String?) { ContextCompat.getMainExecutor(ctx).execute { speaking = false } }
    })
    fun readFrom(n: Int) {
        val engine = tts.value ?: return
        if (sentences.isEmpty()) return
        engine.setLanguage(Locale.getDefault()); listenTo(engine)
        at = n.coerceIn(sentences.indices); speaking = true
        sentences.drop(at).forEachIndexed { i, s -> engine.speak(s, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "s${at + i}") }
    }
    fun speak() { if (speaking) { tts.value?.stop(); speaking = false } else readFrom(at) }

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun take(words: String?, none: String) { working = false; if (words.isNullOrBlank()) error = none else { error = null; gist = ""; text = TextFieldValue(words.trim()) } }
    /** A link becomes the page's own words; anything else goes in as it is. */
    fun usePasted() {
        working = true; error = null
        scope.launch {
            val w = com.handytools.app.tools.Pasted.words(ctx)
            if (w.isNullOrBlank()) { working = false; error = if (w == null) com.handytools.app.tools.Pasted.EMPTY else com.handytools.app.tools.Pasted.NO_WORDS; return@launch }
            if (com.handytools.app.tools.builder.TextTidy.pageLink(w) == null || w.trim().contains(Regex("\\s"))) { take(w, ""); return@launch }
            when (val o = com.handytools.app.tools.builder.ExtraSteps.apply(com.handytools.app.tools.builder.Step(com.handytools.app.tools.builder.Block.PAGE_TEXT), com.handytools.app.tools.builder.Payload.Words(w), false)) {
                is com.handytools.app.tools.builder.Outcome.Done -> take((o.value as? com.handytools.app.tools.builder.Payload.Words)?.text, com.handytools.app.I18n.t("No words found on that page."))
                is com.handytools.app.tools.builder.Outcome.Stopped -> { working = false; error = o.why }
                null -> { working = false; error = "That page couldn't be opened." }
            }
        }
    }
    val pdf = com.handytools.app.tools.rememberLineFiles(setOf(com.handytools.app.tools.builder.Kind.PDF), busy = { working }) { u ->
        if (u != null) { working = true; error = null; scope.launch {
            val w = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.handytools.app.tools.builder.BuilderInputs.pdfText(ctx, u)?.takeIf { it.isNotBlank() }
                    // A scan has pictures instead of words, so its pages are read.
                    ?: com.handytools.app.tools.builder.BuilderInputs.pdfPages(ctx, u, 20).map { com.handytools.app.tools.Pasted.wordsIn(ctx, it) }.filter { it.isNotBlank() }.joinToString("\n\n")
            }
            take(w, com.handytools.app.I18n.t("No words found in that PDF."))
        } }
    }

    var savingAudio by remember { mutableStateOf(false) }
    // Save as audio — synthesise the text to a real audio file that lands in the share sheet (a keepable file,
    // not a throwaway), so a label or page can be listened to later or sent on.
    fun saveAudio() {
        val engine = tts.value ?: return
        if (savingAudio) return
        engine.setLanguage(Locale.getDefault())
        val f = File(ctx.cacheDir, "Tenzy-read-${System.currentTimeMillis()}.wav")
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == "lens-save") ContextCompat.getMainExecutor(ctx).execute { savingAudio = false; com.handytools.app.tools.LookFirst.show(f, "audio/x-wav") }
            }
            override fun onError(id: String?) { ContextCompat.getMainExecutor(ctx).execute { savingAudio = false; error = "Couldn't save the audio on this phone." } }
        })
        savingAudio = true
        if (engine.synthesizeToFile(text.text, Bundle(), f, "lens-save") != TextToSpeech.SUCCESS) {
            savingAudio = false; error = "Couldn't save the audio on this phone."
        }
    }

    val hasText = text.text.trim().length >= 2

    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth()) {
        HCard(Modifier.fillMaxWidth().testTag("lens-text")) {
            Column(Modifier.padding(16.dp)) {
                BasicTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    decorationBox = { inner ->
                        if (text.text.isBlank()) Text(com.handytools.app.I18n.t("Type, paste a page link, or use a button below…"), color = Handy.palette.textSecondary)
                        inner()
                    })
            }
        }
        Spacer(Modifier.size(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HPrimaryButton("Photo", modifier = Modifier.weight(1f)) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            HSecondaryButton(com.handytools.app.I18n.t("Camera"), Modifier.weight(1f).testTag("tool-camera")) { camera() }
        }
        Spacer(Modifier.size(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton(com.handytools.app.I18n.t("Paste or link"), Modifier.weight(1f).testTag("lens-paste")) { usePasted() }
            HSecondaryButton("PDF", Modifier.weight(1f).testTag("lens-pdf")) { pdf.launch(arrayOf("application/pdf")) }
        }
        if (working) { Spacer(Modifier.size(12.dp)); Text(com.handytools.app.I18n.t("Reading the text…"), color = Handy.palette.textSecondary) }
        error?.let { Spacer(Modifier.size(12.dp)); Text(com.handytools.app.I18n.t(it), color = com.handytools.app.ui.HandyColors.Danger, style = MaterialTheme.typography.bodySmall) }

        if (hasText) {
            Spacer(Modifier.size(12.dp))
            if (speaking) Text(sentences.getOrElse(at) { "" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp).testTag("lens-now"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (speaking) HSecondaryButton(com.handytools.app.I18n.t("Back"), Modifier.weight(1f).testTag("lens-back"), enabled = at > 0) { readFrom(at - 1) }
                HPrimaryButton(if (speaking) "Stop" else "Listen", modifier = Modifier.weight(1f)) { speak() }
                if (speaking) HSecondaryButton(com.handytools.app.I18n.t("Skip"), Modifier.weight(1f).testTag("lens-skip"), enabled = at < sentences.size - 1) { readFrom(at + 1) }
            }
            if (sentences.isNotEmpty()) LensEngine.secondsLeft(sentences, at).let { s ->
                Text("${at + 1} / ${sentences.size} · ${s / 60}:${"%02d".format(s % 60)} " + com.handytools.app.I18n.t("left"), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.size(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton("Gist", modifier = Modifier.weight(1f)) { gist = LensEngine.gist(text.text) }
                HSecondaryButton(if (savingAudio) com.handytools.app.I18n.t("Saving…") else com.handytools.app.I18n.t("Save as audio"), modifier = Modifier.weight(1f)) { saveAudio() }
            }
            if (gist.isNotEmpty()) {
                Spacer(Modifier.size(12.dp))
                Column(Modifier.fillMaxWidth()) {
                    HCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(gist, style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.size(8.dp))
                            HSecondaryButton("Share") { Share.text(ctx, gist) }
                        }
                    }
                }
            }
        }
        // The phone's own AI, only where it has one: the same text in everyday words.
        var smart by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(Unit) { smart = com.handytools.app.tools.ai.OnDeviceAI.isAvailable() }
        if (smart && hasText) HSecondaryButton(com.handytools.app.I18n.t("In plain words"), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("lens-plain")) {
            working = true
            scope.launch {
                val said = com.handytools.app.tools.ai.OnDeviceAI.ask("Rewrite this in short everyday words. Keep every number, dose, date and warning exactly.", text.text.take(6000), 40_000)
                working = false; if (said.isNullOrBlank()) error = "That couldn't be put simply. Gist still works." else gist = said.trim()
            }
        }
    }
}

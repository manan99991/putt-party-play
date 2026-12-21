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
            .addOnSuccessListener { working = false; text = TextFieldValue(it.text); if (it.text.isBlank()) error = "No readable text found in that image." }
            .addOnFailureListener { working = false; error = "Couldn't read text from that image. Try another photo." }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> usePhoto(uri) }
    val camera = com.handytools.app.ui.rememberCamera { usePhoto(it) }

    fun speak() {
        val engine = tts.value ?: return
        engine.setLanguage(Locale.getDefault())
        if (speaking) { engine.stop(); speaking = false }
        else { engine.speak(text.text, TextToSpeech.QUEUE_FLUSH, null, "lens"); speaking = true }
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
                if (id == "lens-save") ContextCompat.getMainExecutor(ctx).execute { savingAudio = false; Share.file(ctx, f, "audio/x-wav") }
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
                        if (text.text.isBlank()) Text(com.handytools.app.I18n.t("Paste text, or snap a photo below…"), color = Handy.palette.textSecondary)
                        inner()
                    })
            }
        }
        Spacer(Modifier.size(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Photo", modifier = Modifier.weight(1f)) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            HSecondaryButton(com.handytools.app.I18n.t("Camera"), Modifier.weight(1f).testTag("tool-camera")) { camera() }
        }
        if (working) { Spacer(Modifier.size(12.dp)); Text(com.handytools.app.I18n.t("Reading the text…"), color = Handy.palette.textSecondary) }
        error?.let { Spacer(Modifier.size(12.dp)); Text(it, color = com.handytools.app.ui.HandyColors.Danger, style = MaterialTheme.typography.bodySmall) }

        if (hasText) {
            Spacer(Modifier.size(12.dp))
            Row(Modifier.fillMaxWidth()) {
                HPrimaryButton(if (speaking) "Stop" else "Listen", modifier = Modifier.fillMaxWidth()) { speak() }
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
        NoteText(com.handytools.app.I18n.t("Plain-English rewriting needs on-device Gemini Nano (Pixel 9, Galaxy S24+). Listen and Gist work on every phone."))
    }
}

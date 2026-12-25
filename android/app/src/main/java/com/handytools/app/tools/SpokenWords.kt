package com.handytools.app.tools

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.power.TranslateEngine
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.WorkProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Which language is spoken in a recording, from the ones this phone writes out by itself (the iPhone's SpokenLanguages). Kept per tool. */
object SpokenLanguage {
    /** [here] work now; [more] this phone fetches once when picked. */
    data class Can(val here: List<String>, val more: List<String>)
    /** A stand-in for the phone's answer, for the tests. */
    internal var stand: Can? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("spoken_language", 0)
    /** Null is the phone's own language. */
    fun of(ctx: Context, tool: String): String? = prefs(ctx).getString(tool, null)
    fun set(ctx: Context, tool: String, tag: String?) = prefs(ctx).edit().apply { if (tag == null) remove(tool) else putString(tool, tag) }.apply()
    fun name(tag: String): String = Locale.forLanguageTag(tag).let { it.getDisplayName(Locale.getDefault()) }.replaceFirstChar { it.uppercase() }

    suspend fun can(ctx: Context): Can {
        stand?.let { return it }
        // Android tells apps which languages it can do from version 13 on.
        if (Build.VERSION.SDK_INT < 33 || !PhoneSpeech.available(ctx)) return Can(emptyList(), emptyList())
        return withTimeoutOrNull(8_000) { withContext(Dispatchers.Main) { ask(ctx) } } ?: Can(emptyList(), emptyList())
    }

    @RequiresApi(33)
    private suspend fun ask(ctx: Context): Can = suspendCancellableCoroutine { c ->
        val r = PhoneSpeech.create(ctx)
        fun end(v: Can) { runCatching { r?.destroy() }; if (c.isActive) c.resume(v) }
        if (r == null) end(Can(emptyList(), emptyList()))
        else runCatching {
            r.checkRecognitionSupport(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), ctx.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(s: RecognitionSupport) { val here = s.installedOnDeviceLanguages.distinct(); end(Can(here, (s.supportedOnDeviceLanguages + s.pendingOnDeviceLanguages).distinct() - here.toSet())) }
                override fun onError(error: Int) = end(Can(emptyList(), emptyList()))
            })
        }.onFailure { end(Can(emptyList(), emptyList())) }
    }

    /** Android fetches the pack itself, once. */
    fun fetch(ctx: Context, tag: String) {
        if (stand != null || Build.VERSION.SDK_INT < 33) return
        runCatching { val r = PhoneSpeech.create(ctx) ?: return; r.triggerModelDownload(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)) }
    }
}

/** "Spoken language: German". Not there on a phone that can't be asked. */
@Composable
fun SpokenLanguageMenu(tool: String) {
    val ctx = LocalContext.current
    var can by remember { mutableStateOf(SpokenLanguage.Can(emptyList(), emptyList())) }
    LaunchedEffect(Unit) { can = SpokenLanguage.can(ctx) }
    if (can.here.isEmpty() && can.more.isEmpty()) return
    var now by remember { mutableStateOf(SpokenLanguage.of(ctx, tool)) }
    var open by remember { mutableStateOf(false) }
    var coming by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(I18n.t("Spoken language"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            Box {
                HTextButton((now?.let(SpokenLanguage::name) ?: I18n.t("This phone's language")) + " ▾", Modifier.testTag("spoken-language")) { open = true }
                DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp), containerColor = menuGround()) {
                    fun pick(tag: String?) { now = tag; SpokenLanguage.set(ctx, tool, tag); open = false; coming = tag != null && tag in can.more; if (coming) SpokenLanguage.fetch(ctx, tag!!) }
                    DropdownMenuItem(text = { Text(I18n.t("This phone's language")) }, onClick = { pick(null) })
                    can.here.sortedBy(SpokenLanguage::name).forEach { l -> DropdownMenuItem(text = { Text(SpokenLanguage.name(l)) }, onClick = { pick(l) }) }
                    can.more.sortedBy(SpokenLanguage::name).forEach { l -> DropdownMenuItem(text = { Text(SpokenLanguage.name(l) + " · " + I18n.t("one download")) }, onClick = { pick(l) }) }
                }
            }
        }
        if (coming) Text(I18n.t("Android is fetching this language, once. It's ready when the download in your notifications ends."), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
    }
}

/** The words of a recording in another language, on the phone (the iPhone's TranslateWords). */
@Composable
fun TranslateWords(text: String) {
    if (text.isBlank()) return
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var from by remember(text) { mutableStateOf<String?>(null) }
    var to by remember(text) { mutableStateOf<String?>(null) }
    var made by remember(text) { mutableStateOf<String?>(null) }
    var problem by remember(text) { mutableStateOf<String?>(null) }
    var busy by remember(text) { mutableStateOf(false) }
    var pack by remember(text) { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(text) { from = TranslateEngine.language(text) }
    val own = Locale.getDefault().language
    val choices = remember(from) { TranslateEngine.LANGS.filter { it.code != from }.sortedWith(compareBy({ it.code != own }, { it.name })) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            HSecondaryButton(to?.takeIf { made != null }?.let(TranslateEngine::name) ?: "Translate it", Modifier.fillMaxWidth().testTag("translate-words"), enabled = !busy) { open = true }
            DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp), containerColor = menuGround()) {
                choices.forEach { l -> DropdownMenuItem(text = { Text(l.name) }, onClick = {
                    open = false; to = l.code; busy = true; made = null; problem = null; pack = false
                    scope.launch {
                        try { made = TranslateEngine.translate(from ?: own, l.code, text) { pack = true } }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Throwable) { problem = "That didn't get translated. The language needs one download: check the internet connection and try again." }
                        busy = false
                    }
                }) }
            }
        }
        if (busy) WorkProgress(if (pack) "Getting the language, once…" else "Translating on your phone…")
        made?.let { m ->
            SelectionContainer { Text(m, Modifier.testTag("translated-words"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HSecondaryButton("Copy", Modifier.weight(1f)) { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Tenzy", m)) }
                HSecondaryButton("Share", Modifier.weight(1f)) { Share.text(ctx, m) }
            }
        }
        problem?.let { Text(I18n.t(it), style = MaterialTheme.typography.bodySmall, color = HandyColors.Danger) }
    }
}

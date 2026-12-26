package com.handytools.app.tools.power

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HTextButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import java.util.Locale

/** A language's name in that language, so each person can find their own button. */
fun nativeName(code: String): String = Locale.forLanguageTag(code).let { l -> l.getDisplayLanguage(l).replaceFirstChar { it.titlecase(l) }.ifBlank { code } }

/**
 * Face to face (the iPhone's): the phone lies flat between two people. The top half is turned to face the other person
 * and shows what you said in their language; the bottom half shows their reply in yours. Each half has its own mic.
 */
@Composable
fun FaceToFace(me: String, them: String, forMe: String?, forThem: String?, speaking: String?, problem: String?, onTalk: (String) -> Unit, onClose: () -> Unit) {
    com.handytools.app.ui.SolidDialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Half(them, forThem, speaking == "Them", speaking != null, Modifier.weight(1f).rotate(180f).background(Handy.palette.accentSoft), "face-them") { onTalk("Them") }
            Box(Modifier.weight(1f)) {
                Half(me, forMe, speaking == "You", speaking != null, Modifier.navigationBarsPadding(), "face-me") { onTalk("You") }
                Box(Modifier.align(Alignment.TopEnd).testTag("face-close")) { HTextButton(I18n.t("Close"), onClick = onClose) }
                problem?.let { Text(I18n.t(it), Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 14.dp, end = 90.dp), color = HandyColors.Danger, fontSize = 13.sp) }
            }
        }
    }
}

@Composable
private fun Half(code: String, text: String?, talking: Boolean, busy: Boolean, modifier: Modifier, tag: String, onTalk: () -> Unit) {
    Column(modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            val shown = if (talking) "…" else text ?: "…"
            Text(shown, Modifier.fillMaxWidth().testTag("$tag-text"), fontSize = if (shown.length > 90) 22.sp else if (shown.length > 40) 28.sp else 36.sp, lineHeight = 42.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground)
        }
        HPrimaryButton((if (talking) "● " else "") + nativeName(code), Modifier.fillMaxWidth().testTag("$tag-mic"), enabled = !busy || talking) { onTalk() }
    }
}

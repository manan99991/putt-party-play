package com.handytools.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.handytools.app.I18n

/** The pages lying over the app, in its own window: a phone's dialog window stops under the clock on some phones, and a strip of the page behind showed there. */
class FullPages {
    class Page { var content by androidx.compose.runtime.mutableStateOf<(@Composable () -> Unit)>({}); var dismiss: () -> Unit = {} }
    val open = androidx.compose.runtime.mutableStateListOf<Page>()
}
val LocalFullPages = androidx.compose.runtime.staticCompositionLocalOf<FullPages?> { null }

/** Draws [app] with any full page over it. The page under one can't be tapped and isn't read out. */
@Composable
fun FullPageHost(pages: FullPages, app: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(if (pages.open.isEmpty()) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics { }) { app() }
        pages.open.forEachIndexed { i, p ->
            androidx.activity.compose.BackHandler(i == pages.open.lastIndex) { p.dismiss() }
            Solid(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
                if (isAurora()) AuroraGround()
                Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) { p.content() }
            }
        }
    }
}

@Composable
private fun Solid(modifier: Modifier, content: @Composable () -> Unit) {
    val ground = if (isAurora()) Look.Navy else MaterialTheme.colorScheme.background
    val scheme = MaterialTheme.colorScheme.run { copy(surface = surface.compositeOver(ground)) }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) { Box(modifier.background(ground).testTag("solid")) { content() } }
}

/**
 * A page or card over the app that nothing shows through. On Aurora the page colour is clear (the aurora is drawn once,
 * under the whole app) and cards are see-through glass, so a plain Dialog let the page below show between its own words.
 * Every dialog in the app is one of these; PickersTest says so. [full]: it covers the whole screen.
 */
@Composable
fun SolidDialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), full: Boolean = !properties.usePlatformDefaultWidth, content: @Composable () -> Unit) {
    val pages = LocalFullPages.current
    if (full && pages != null) {
        val p = androidx.compose.runtime.remember { FullPages.Page() }
        androidx.compose.runtime.SideEffect { p.content = content; p.dismiss = onDismissRequest }
        androidx.compose.runtime.DisposableEffect(p) { pages.open += p; onDispose { pages.open -= p } }
        return
    }
    Dialog(onDismissRequest, properties) {
        SheetBars()
        if (full) Solid(Modifier.fillMaxSize()) { if (isAurora()) AuroraGround(); Box(Modifier.fillMaxSize().systemBarsPadding()) { content() } }
        else Solid(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)), content)
    }
}

/** The phone's buttons under a dialog or a sheet: light on a dark theme, on the sheet's own colour, never a white strip. */
@Composable
fun SheetBars() {
    val view = androidx.compose.ui.platform.LocalView.current; val dark = MaterialTheme.colorScheme.onBackground.luminance() > 0.5f
    androidx.compose.runtime.SideEffect {
        val w = generateSequence(view.parent) { it.parent }.filterIsInstance<androidx.compose.ui.window.DialogWindowProvider>().firstOrNull()?.window
            ?: (view as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@SideEffect
        @Suppress("DEPRECATION") w.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
        androidx.core.view.WindowCompat.getInsetsController(w, view).run { isAppearanceLightNavigationBars = !dark; isAppearanceLightStatusBars = !dark }
    }
}

/** A bar that fills from the left, with nothing drawn at its far end. */
@Composable
fun ThinBar(progress: () -> Float, modifier: Modifier = Modifier, color: Color = ProgressIndicatorDefaults.linearColor, trackColor: Color = ProgressIndicatorDefaults.linearTrackColor) =
    LinearProgressIndicator(progress, modifier, color, trackColor, gapSize = 0.dp, drawStopIndicator = {})

/** Something on its way, said in words beside the wheel: never an empty box. */
@Composable
fun Coming(words: String = "Opening it…", modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().padding(16.dp).testTag("coming"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
    CircularProgressIndicator(Modifier.size(22.dp), color = HandyColors.Accent, strokeWidth = 2.5.dp); Spacer(Modifier.width(12.dp))
    Text(I18n.t(words), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
}

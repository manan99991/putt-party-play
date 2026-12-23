package com.handytools.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/**
 * A page or card over the app that nothing shows through. On Aurora the page colour is clear (the aurora is drawn once,
 * under the whole app) and cards are see-through glass, so a plain Dialog let the page below show between its own words.
 * Every dialog in the app is one of these; SolidDialogTest says so. [full]: it covers the whole screen.
 */
@Composable
fun SolidDialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), full: Boolean = !properties.usePlatformDefaultWidth, content: @Composable () -> Unit) {
    val ground = if (isAurora()) Look.Navy else MaterialTheme.colorScheme.background
    val scheme = MaterialTheme.colorScheme.run { copy(surface = surface.compositeOver(ground)) }
    // Read here, outside: a dialog's own window isn't always told about the phone's bars (Android 15), and Save lay under them.
    val bars = androidx.compose.foundation.layout.WindowInsets.systemBars.asPaddingValues()
    Dialog(onDismissRequest, properties) {
        SheetBars(full && !properties.decorFitsSystemWindows)
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            if (full) Box(Modifier.fillMaxSize().background(ground).testTag("solid")) { if (isAurora()) AuroraGround()
                if (properties.decorFitsSystemWindows) content() else Box(Modifier.fillMaxSize().padding(bars).consumeWindowInsets(androidx.compose.foundation.layout.WindowInsets.systemBars)) { content() } }
            else Box(Modifier.background(ground, androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).testTag("solid")) { content() }
        }
    }
}

/** The phone's buttons under a dialog or a sheet: light on a dark theme, on the sheet's own colour, never a white strip. */
@Composable
fun SheetBars(full: Boolean = false) {
    val view = androidx.compose.ui.platform.LocalView.current; val dark = MaterialTheme.colorScheme.onBackground.luminance() > 0.5f
    fun set() {
        val w = generateSequence(view.parent) { it.parent }.filterIsInstance<androidx.compose.ui.window.DialogWindowProvider>().firstOrNull()?.window ?: (view as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return
        // A page over everything goes under the clock and the buttons too, so no strip of the page behind shows at its edges.
        if (full) {
            // The same place and size as the app's own window: that one already lies under the clock and the buttons.
            val app = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()?.window
            if (app != null && w.attributes.flags != app.attributes.flags) {
                w.attributes = android.view.WindowManager.LayoutParams().apply { copyFrom(app.attributes); type = w.attributes.type; token = w.attributes.token; windowAnimations = w.attributes.windowAnimations }
                (view.parent as? android.view.View)?.let { v -> v.layoutParams = v.layoutParams?.apply { width = app.decorView.width; height = app.decorView.height } }
            }
            @Suppress("DEPRECATION") w.statusBarColor = android.graphics.Color.TRANSPARENT
        }
        @Suppress("DEPRECATION") w.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
        androidx.core.view.WindowCompat.getInsetsController(w, view).run { isAppearanceLightNavigationBars = !dark; isAppearanceLightStatusBars = !dark }
    }
    androidx.compose.runtime.SideEffect { set() }
    // Once more when it is on the screen: the dialog sets its own size as it opens, after the line above.
    androidx.compose.runtime.LaunchedEffect(view, full) { if (full) { androidx.compose.runtime.withFrameNanos { }; set() } }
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

package com.handytools.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
    Dialog(onDismissRequest, properties) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            if (full) Box(Modifier.fillMaxSize().background(ground).testTag("solid")) { if (isAurora()) AuroraGround(); content() }
            else Box(Modifier.background(ground, androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).testTag("solid")) { content() }
        }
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

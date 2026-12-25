package com.handytools.app.tools.power

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.ui.HPrimaryButton
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.HandyColors

/** Drag the four corners onto the page: for a photo whose edges weren't found, or were found wrong (the iPhone's PageEdges). [done] gets the corners, or null for Cancel. */
@Composable
internal fun PageCorners(photo: Bitmap, start: List<PaperEdges.P>, done: (List<PaperEdges.P>?) -> Unit) {
    var at by remember(photo) { mutableStateOf(start) }
    val whole = listOf(PaperEdges.P(0f, 0f), PaperEdges.P(1f, 0f), PaperEdges.P(1f, 1f), PaperEdges.P(0f, 1f))
    val good = PaperEdges.fits(at); val names = listOf("Top left corner", "Top right corner", "Bottom right corner", "Bottom left corner")
    Column(Modifier.fillMaxWidth().testTag("page-corners"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(I18n.t("Drag the corners onto the page"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val k = minOf((maxWidth - 40.dp) / photo.width, 440.dp / photo.height); val w = k * photo.width; val h = k * photo.height
            val px = with(LocalDensity.current) { w.toPx() to h.toPx() }
            Box(Modifier.size(w, h)) {
                Image(photo.asImageBitmap(), null, Modifier.size(w, h), contentScale = ContentScale.FillBounds)
                Canvas(Modifier.size(w, h)) {
                    for (i in 0..3) { val a = at[i]; val b = at[(i + 1) % 4]; drawLine(if (good) HandyColors.Accent else HandyColors.Danger, Offset(a.x * size.width, a.y * size.height), Offset(b.x * size.width, b.y * size.height), 5f) }
                }
                at.forEachIndexed { i, p ->
                    Box(Modifier.offset(w * p.x - 27.dp, h * p.y - 27.dp).size(54.dp).testTag("corner-$i").semantics { contentDescription = I18n.t(names[i]) }
                        .pointerInput(photo, i) { detectDragGestures { c, by -> c.consume(); at = at.mapIndexed { n, q -> if (n != i) q else PaperEdges.P((q.x + by.x / px.first).coerceIn(0f, 1f), (q.y + by.y / px.second).coerceIn(0f, 1f)) } } },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(34.dp).background(HandyColors.Accent.copy(alpha = 0.3f), CircleShape).border(2.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) { Box(Modifier.size(8.dp).background(HandyColors.Accent, CircleShape)) }
                    }
                }
            }
        }
        HPrimaryButton("Use these edges", Modifier.testTag("corners-use"), enabled = good) { done(at) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton("Whole photo", Modifier.weight(1f).testTag("corners-whole")) { at = whole }
            HSecondaryButton("Cancel", Modifier.weight(1f)) { done(null) }
        }
    }
}

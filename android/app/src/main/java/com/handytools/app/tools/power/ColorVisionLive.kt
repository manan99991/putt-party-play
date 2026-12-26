package com.handytools.app.tools.power

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.seeread.rememberFrames
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy

/** What the camera sees with the colours put right as you point it, and the name of the one in the ring (the iPhone's live correction). */
@Composable
internal fun ColorVisionLive(type: Int, simulate: Boolean, onClose: () -> Unit) {
    val table = remember(type, simulate) { ColorVisionEngine.Live(type, simulate) }
    var seen by remember { mutableStateOf<Bitmap?>(null) }
    var frozen by remember { mutableStateOf(false) }
    val hold by rememberUpdatedState(frozen)
    val (granted, _) = rememberFrames { b -> if (!hold) seen = b }
    val shown = remember(seen, table) { seen?.let { table.of(it) } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 460.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
            if (shown != null) {
                Image(shown.asImageBitmap(), I18n.t("What the camera sees"), Modifier.fillMaxWidth().heightIn(max = 460.dp).testTag("cv-live"), contentScale = ContentScale.Fit)
                Box(Modifier.size(34.dp).border(3.dp, Color.White, CircleShape)); Box(Modifier.size(38.dp).border(1.dp, Color.Black, CircleShape))
            } else Text(I18n.t(if (granted) "Starting the camera…" else "Camera access is off. Allow it in Settings, or pick a photo."), color = Handy.palette.textSecondary)
        }
        seen?.let { b ->
            val c = ColorVisionEngine.middle(b); val (name, hex) = ColorTools.name(((c shr 16) and 255) / 255f, ((c shr 8) and 255) / 255f, (c and 255) / 255f)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Color(c)))
                Column { Text(I18n.t(name), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.testTag("cv-live-name")); Text(hex, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HSecondaryButton(if (frozen) "Live" else "Freeze", Modifier.weight(1f).testTag("cv-freeze"), enabled = seen != null) { frozen = !frozen }
            HSecondaryButton("Use a photo", Modifier.weight(1f)) { onClose() }
        }
    }
}

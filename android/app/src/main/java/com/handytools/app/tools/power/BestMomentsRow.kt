package com.handytools.app.tools.power

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Grab a still": the video's best moments side by side (never a sideways scroller), each with why it was picked — tap one and it
 * becomes the still. The same as the iPhone's still card.
 */
@Composable
fun BestMomentsRow(clip: Uri, use: (Bitmap) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var row by remember(clip) { mutableStateOf<List<Pair<MomentPick.Moment, Bitmap>>>(emptyList()) }
    var chosen by remember(clip) { mutableIntStateOf(0) }
    LaunchedEffect(clip) {
        row = withContext(Dispatchers.Default) {
            MomentFinder.moments(ctx, clip).mapNotNull { m -> MomentFinder.frameAt(ctx, clip, m.t, 360)?.let { m to it } }
        }
    }
    if (row.size < 2) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(I18n.t("Best moments"), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEachIndexed { n, (m, thumb) ->
                Column(Modifier.weight(1f).testTag("still-best-$n").clickable {
                    chosen = n
                    scope.launch { withContext(Dispatchers.IO) { MomentFinder.frameAt(ctx, clip, m.t) }?.let(use) }
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(thumb.asImageBitmap(), null, Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(8.dp))
                        .border(3.dp, if (n == chosen) HandyColors.Accent else Color.Transparent, RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                    Text(I18n.t(m.why.substringBefore(" · ")), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (n == chosen) HandyColors.Accent else Handy.palette.textSecondary)
                    Text("%d:%02d".format(m.t.toInt() / 60, m.t.toInt() % 60), fontSize = 11.sp, color = Handy.palette.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

package com.handytools.app.tools.power

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n
import com.handytools.app.tools.audio.AudioMath
import com.handytools.app.tools.builder.TextTidy
import com.handytools.app.ui.HChip
import com.handytools.app.ui.Handy

/**
 * The speeds, all in sight, the same on every page that has one and on the iPhone: a row to go faster, a row to go slower, a box for any other number, and
 * the new length before anything is made. [rate]: how many times as fast. [seconds]: how long it is now, 0 when that isn't known. [fps]: a video's pictures
 * a second, 0 when that isn't known. [most]: the fastest there is; sound can't be squeezed as far as a video.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedRows(rate: Double, seconds: Double, fps: Double = 0.0, most: Double = Speeds.MOST, video: Boolean = true, onRate: (Double) -> Unit) {
    val listed = Speeds.TIMES.any { Speeds.same(it, rate) || Speeds.same(1 / it, rate) } || Speeds.same(rate, 1.0)
    var own by remember { mutableStateOf(if (listed) "" else Speeds.number(if (rate < 1) 1 / rate else rate)) }
    var ownSlower by remember { mutableStateOf(!listed && rate < 1) }
    val small = MaterialTheme.typography.bodyMedium; val quiet = Handy.palette.textSecondary
    fun take(s: String, slower: Boolean) { Speeds.typed(s, slower, most)?.let(onRate) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (slower in listOf(false, true)) {
            Text(I18n.t(if (slower) "Slower" else "Faster"), style = small, fontWeight = FontWeight.SemiBold, color = quiet)
            // Large letters get two lines of three, never a row to push sideways.
            val across = if (LocalDensity.current.fontScale >= 1.3f) 3 else 6
            Speeds.TIMES.chunked(across).forEach { line -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                line.forEach { x -> val r = if (slower) 1 / x else x; val on = own.isEmpty() && Speeds.same(rate, r); val words = TextTidy.speedWords(r)
                    Surface(selected = on, onClick = { own = ""; onRate(r) }, modifier = Modifier.weight(1f).testTag("speed-${if (slower) "slower" else "faster"}-${Speeds.number(x)}").semantics { contentDescription = words },
                        shape = RoundedCornerShape(10.dp), color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, if (on) MaterialTheme.colorScheme.primary else Handy.palette.border)) {
                        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) { Text(Speeds.number(x) + "×", style = small, fontWeight = FontWeight.SemiBold, maxLines = 1) } } }
            } }
        }
        Text(I18n.t("Your own number"), style = small, fontWeight = FontWeight.SemiBold, color = quiet)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val label = I18n.t("Your own number")
            OutlinedTextField(own, { t -> own = t.filter { it.isDigit() || it == '.' || it == ',' }.take(5); take(own, ownSlower) }, Modifier.width(96.dp).testTag("speed-own").semantics { contentDescription = label },
                singleLine = true, placeholder = { Text("7") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            HChip("× faster", own.isNotEmpty() && !ownSlower) { ownSlower = false; take(own, false) }
            HChip("× slower", own.isNotEmpty() && ownSlower) { ownSlower = true; take(own, true) }
        }
        Text(TextTidy.speedWords(rate) + if (seconds > 0) " · ${AudioMath.clock(seconds)} → ${(seconds / rate).let { if (it < 0.95) AudioMath.clockTenths(it) else AudioMath.clock(it) }}" else "", Modifier.testTag("speed-length"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        val typed = own.replace(',', '.').toDoubleOrNull()
        val note = when {
            typed != null && typed > (if (ownSlower) 1 / Speeds.LEAST else most) -> I18n.f("From 10× slower to %@× faster.", Speeds.number(most))
            !video -> null
            rate > Speeds.SOUND -> I18n.t("At this speed the clip plays without sound.")
            fps > 0 -> if (Speeds.choppy(fps, rate)) I18n.f("This will look choppy: %@ pictures a second are left. A clip filmed in slow motion stays smooth.", Math.round(fps * rate).coerceAtLeast(1)) else null
            rate < 0.6 -> I18n.t("Clips filmed in slow motion stay smooth. A normal one looks choppy this slow.")
            else -> null
        }
        note?.let { Text(it, Modifier.testTag("speed-note"), style = small, color = quiet) }
    }
}

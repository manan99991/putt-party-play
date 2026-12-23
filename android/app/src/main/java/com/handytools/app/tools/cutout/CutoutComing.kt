package com.handytools.app.tools.cutout

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handytools.app.I18n
import com.handytools.app.ui.HCard
import com.handytools.app.ui.Handy
import com.handytools.app.ui.ThinBar
import com.handytools.app.ui.WorkClock
import kotlinx.coroutines.delay

/** How far Google's cut-out is, once: about 20 MB, fetched by Play services. */
object CutoutComing {
    var began by mutableLongStateOf(0L); private set
    var part by mutableFloatStateOf(0f); private set
    private var firstByte = 0L
    private var going = 0

    @Synchronized internal fun start() { if (going++ == 0) { began = System.currentTimeMillis(); part = 0f; firstByte = 0L } }
    @Synchronized internal fun stop() { if (going > 0 && --going == 0) began = 0L }
    /** For the tests: a download another test left going isn't this one. */
    @Synchronized internal fun forget() { going = 0; began = 0L; part = 0f; firstByte = 0L }
    internal fun at(p: Float) { if (p > 0f && firstByte == 0L) firstByte = System.currentTimeMillis(); part = p }

    /** A time only when there is something to work it out from; before that, how long it has been and how long it usually is. */
    internal fun words(now: Long): String = words(now - began, part, if (firstByte > 0) now - firstByte else 0)
    internal fun words(sofar: Long, part: Float, moving: Long): String {
        val left = if (part in 0.05f..0.99f && moving > 1_500) (moving * (1 - part) / part / 1000).toLong().coerceAtLeast(1) else null
        return when {
            left != null -> I18n.f("About %@ left", WorkClock.clock(left))
            sofar > 150_000 -> I18n.f("%@ so far. Slower than usual; it carries on.", WorkClock.clock(sofar / 1000))
            else -> I18n.f("%@ so far. Usually one to two minutes.", WorkClock.clock(sofar / 1000))
        }
    }
}

/** The better cut-out on its way: how far, how long, and that nobody has to sit and wait. */
@Composable
fun CutoutComingCard(rough: Boolean, modifier: Modifier = Modifier) {
    if (CutoutComing.began == 0L) return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    HCard(modifier.fillMaxWidth().testTag("cutout-coming")) {
        Column(Modifier.padding(12.dp)) {
            Text(I18n.t(if (rough) "A better cut-out is on its way" else "Getting the cut-out ready (once)…"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Spacer(Modifier.height(8.dp))
            ThinBar(progress = { CutoutComing.part }, Modifier.fillMaxWidth().height(6.dp))
            Spacer(Modifier.height(6.dp))
            Text(CutoutComing.words(now), fontSize = 13.sp, color = Handy.palette.textSecondary, modifier = Modifier.testTag("cutout-time"))
            Text(I18n.t(if (rough) "Use this one now, or leave this page or Tenzy. You'll be told when it's ready." else "You can leave this page or Tenzy. You'll be told when it's ready."), fontSize = 13.sp, color = Handy.palette.textSecondary)
        }
    }
}

package com.handytools.app.tools.power

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln

/** The speeds there are, and what they mean for a video's pictures: the same as on the iPhone. Pure, tested. */
object Speeds {
    /** As offered, both ways. */
    val TIMES = listOf(1.5, 2.0, 3.0, 4.0, 5.0, 10.0)
    /** What can be asked for: 10x slower to 100x faster. Sound can't be squeezed further than [SOUND]; a faster video plays without. */
    const val LEAST = 0.1
    const val MOST = 100.0
    const val SOUND = 32.0
    /** More pictures a second than this and phones, chats and TVs start skipping them unevenly. */
    const val SHOWN = 62.0
    fun ok(rate: Double) = rate in LEAST - 1e-6..MOST + 1e-6
    fun same(a: Double, b: Double) = a > 0 && b > 0 && abs(ln(a / b)) < 0.004
    fun number(d: Double): String = String.format(java.util.Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')
    /** A number typed for the box: a comma counts as a point, and what can't be made is brought to the nearest that can. */
    fun typed(s: String, slower: Boolean, most: Double): Double? = s.replace(',', '.').trim(' ', 'x', '×').toDoubleOrNull()?.takeIf { it > 0 }?.let { (if (slower) 1 / it else it).coerceIn(LEAST, most) }

    /** Every how many pictures one is kept: all of them up to 60 a second, then an even one in so many, so faster is never uneven. */
    fun every(fps: Double, rate: Double, most: Double = SHOWN): Int = ceil(fps * rate / most - 1e-6).toInt().coerceAtLeast(1)
    /** How many different pictures a second are left when a clip is slowed: under about 20 it looks like steps. */
    fun choppy(fps: Double, rate: Double) = rate < 1 && fps * rate < 20 - 1e-6
}

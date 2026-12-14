package com.handytools.app.tools.power

import kotlin.math.PI
import kotlin.math.sin

/** Flashlight+'s extras that aren't the LED (the iPhone's TorchExtras): the emergency siren and the auto-off choices. Pure. */
object TorchExtras {
    val autoOffChoices = listOf(0, 5, 15, 60)

    /**
     * A rising-and-falling siren as 16-bit mono samples, made on the phone: one sweep low → high → low per [sweep]
     * seconds; loops cleanly because it starts and ends at the low note. A touch of square edge cuts through noise.
     */
    fun siren(seconds: Double = 2.0, rate: Int = 22050, low: Double = 650.0, high: Double = 1550.0, sweep: Double = 1.0): ShortArray {
        val n = maxOf(1, (seconds * rate).toInt())
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val pos = (t % sweep) / sweep
            val tri = if (pos < 0.5) pos * 2 else (1 - pos) * 2
            val f = low + (high - low) * tri
            phase += 2 * PI * f / rate
            if (phase > 2 * PI) phase -= 2 * PI
            val v = (sin(phase) * 1.4).coerceIn(-1.0, 1.0)
            out[i] = (v * 0.9 * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /** How many times the signal crosses zero going up in a window: twice the window's length × frequency, roughly. */
    fun pitch(s: ShortArray, from: Int, to: Int, rate: Int): Double {
        var ups = 0
        for (i in from + 1 until to) if (s[i - 1] < 0 && s[i] >= 0) ups++
        return ups * rate.toDouble() / (to - from)
    }
}

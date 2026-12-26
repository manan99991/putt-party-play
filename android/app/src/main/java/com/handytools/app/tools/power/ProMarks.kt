package com.handytools.app.tools.power

import kotlin.math.abs

/** What the viewfinder can show over the picture (the iPhone's Peaking and Zebras): red where it is sharp, stripes where it is too bright. Pure, unit-tested. */
object ProMarks {
    const val RED = 0xFFFF2020.toInt()
    const val STRIPE = 0xCCFF33E6.toInt()

    /** The marks for a [w] × [h] picture, see-through where there are none. */
    fun of(px: IntArray, w: Int, h: Int, sharp: Boolean, bright: Boolean): IntArray {
        val out = IntArray(w * h); val light = IntArray(w * h); val top = IntArray(w * h)
        for (i in px.indices) { val p = px[i]; val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255; light[i] = (r * 3 + g * 6 + b) / 10; top[i] = maxOf(r, g, b) }
        if (bright) for (y in 0 until h) for (x in 0 until w) if (top[y * w + x] >= 245 && (x + y) % 8 < 4) out[y * w + x] = STRIPE
        // Sharp: the light jumps from one dot to the next. A soft edge takes several dots over the same step.
        if (sharp) for (y in 1 until h - 1) for (x in 1 until w - 1) { val i = y * w + x
            if (maxOf(abs(light[i + 1] - light[i]), abs(light[i + w] - light[i])) >= 48) out[i] = RED }
        return out
    }
}

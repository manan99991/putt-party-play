package com.handytools.app.tools

import android.content.Context

/** When something couldn't be made because there's no room left for it, that's what is said: a fine video was called "protected or damaged" on a full phone. */
object PhoneRoom {
    private const val LEAST = 100L * 1024 * 1024
    const val FULL = "Your phone is full, so there was no room to make it. Free up some space and try again."
    fun full(free: Long) = free < LEAST
    /** [other], unless the phone is full. */
    fun why(ctx: Context, other: String): String = if (full(runCatching { ctx.cacheDir.usableSpace }.getOrDefault(Long.MAX_VALUE))) FULL else Trouble.take() ?: other
}

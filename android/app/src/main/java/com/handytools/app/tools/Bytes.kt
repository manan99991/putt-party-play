package com.handytools.app.tools

/**
 * Sizes the way upload forms, mail and the phone itself count them (24 Dec: "under 200 KB" let through 201.6, as a KB was 1,000 in one place and 1,024
 * in another). One rule for what is promised and what is shown: 1 KB is 1,000 bytes and 1 MB is 1,000,000. Pure, tested.
 */
object Bytes {
    const val KB = 1_000L
    const val MB = 1_000_000L
    /** [mb] megabytes in bytes; 0.2 is 200 KB. */
    fun of(mb: Double): Long = Math.round(mb * MB)
    /** "201 KB", "8.8 MB". Rounded up at the last digit shown, so nothing over a limit is ever shown as just under it. */
    fun said(bytes: Long): String {
        if (bytes < KB) return "$bytes B"
        val (unit, name) = when { bytes < MB -> KB to "KB"; bytes < 1_000 * MB -> MB to "MB"; else -> 1_000 * MB to "GB" }
        val v = bytes.toDouble() / unit
        if (name == "KB") return Math.ceil(v).toLong().let { if (it >= 1000) "1 MB" else "$it KB" }
        val up = Math.ceil(v * 10 - 1e-9) / 10
        return (if (up == Math.floor(up)) up.toLong().toString() else String.format(java.util.Locale.getDefault(), "%.1f", up)) + " " + name
    }
}

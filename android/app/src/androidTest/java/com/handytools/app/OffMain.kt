package com.handytools.app

/**
 * Who measures the screen from another thread than the phone's own (24 Dec: "performMeasureAndLayout called during measure layout" while a locked PDF's
 * page was drawn). Looks at every thread but the main one a few hundred times a second and keeps each different stack that is measuring.
 */
class OffMain : AutoCloseable {
    @Volatile private var on = true; private val seen = java.util.Collections.synchronizedMap(LinkedHashMap<String, Int>()); @Volatile var looks = 0; private set
    private val main = android.os.Looper.getMainLooper().thread
    private val eye = Thread({ while (on) { looks++
        val g = arrayOfNulls<Thread>(400); val n = Thread.currentThread().threadGroup!!.let { var t = it; while (t.parent != null) t = t.parent; t.enumerate(g) }
        for (i in 0 until n) { val t = g[i] ?: continue; if (t === main || t === Thread.currentThread() || t.state == Thread.State.WAITING || t.state == Thread.State.TIMED_WAITING) continue
            val s = t.stackTrace; if (s.none { "easureAndLayout" in it.methodName }) continue
            val k = t.name + ": " + s.filter { "compose" in it.className || "handytools" in it.className }.joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName }.take(900); seen[k] = (seen[k] ?: 0) + 1 }
        Thread.sleep(2) } }, "off-main-eye").also { it.priority = Thread.MAX_PRIORITY; it.start() }
    /** Each different stack and how often it was seen, said in the log. */
    fun said(where: String): Map<String, Int> { val m = synchronized(seen) { LinkedHashMap(seen) }; android.util.Log.i("NEWWORK", "NEWWORK|off main|$where: $looks looks, ${m.values.sum()} times measuring off the main thread"); m.entries.take(6).forEach { (k, n) -> android.util.Log.i("NEWWORK", "NEWWORK|off main|$where|$n x $k") }; return m }
    override fun close() { on = false; eye.join(2000) }
}

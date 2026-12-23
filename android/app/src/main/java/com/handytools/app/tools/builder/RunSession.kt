package com.handytools.app.tools.builder

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.handytools.app.I18n
import com.handytools.app.tools.KeepGoing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One run of a Build-your-own or ready-made tool. It belongs to the app, not to the page: leaving the page, or the app,
 * doesn't stop it, and coming back shows it still going or done. A note says it's ready only if the person left the app.
 */
internal class RunSession(private val app: Context, private val toolId: String, private val name: String) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val key = "run-$toolId"

    private var working by mutableStateOf(false)
    var busy: Boolean
        get() = working
        set(now) {
            val was = working
            working = now
            if (now && !was) { busySince = System.currentTimeMillis(); KeepGoing.begin(app, key) }
            // A moment's grace: opening a file ends, then the run itself begins.
            if (was && !now) scope.launch { delay(400); if (!working) ended() }
        }
    /** When the current run began, for the running clock under it. */
    var busySince by mutableStateOf(System.currentTimeMillis()); private set
    var message by mutableStateOf<String?>(null)
    var result by mutableStateOf<Payload?>(null)
    /** The photo a fun result was made from, so other looks can be tried on it with one tap. */
    var source by mutableStateOf<Bitmap?>(null)
    var look by mutableStateOf("")
    /** A collage's or a photos GIF's photos, so its result can switch looks without picking them again. */
    var joined by mutableStateOf<List<Bitmap>>(emptyList())
    /** The last single run's input and tool, so "Try another look" can run it again with one choice changed. */
    var runInput by mutableStateOf<Payload?>(null)
    var runTool by mutableStateOf<Chain?>(null)
    var picks by mutableStateOf<Map<String, String>>(emptyMap())
    var batch by mutableStateOf<List<BatchItem>>(emptyList())
    /** What each step of the last single run did, and where it stood after the last finished one, so a stopped run can go on. */
    var lines by mutableStateOf<List<ChainRunner.Line>>(emptyList())
    var point by mutableStateOf<ChainRunner.Checkpoint?>(null)
    private var work: kotlinx.coroutines.Job? = null
    /** Starts a single run that [stop] can end. */
    fun work(after: suspend () -> Unit = {}, what: suspend CoroutineScope.() -> Unit) { work = scope.launch { what(); after() } }
    /** A finer cut-out is on its way; what is shown was made without it. */
    var coming by mutableStateOf(false)
    val stoppable: Boolean get() = working && work?.isActive == true
    fun stop() {
        val w = work ?: return
        work = null; w.cancel(); RunProgress.end()
        message = "Stopped."; lines = point?.lines.orEmpty(); busy = false
    }
    var progress by mutableStateOf("")
    /** What each result of a many-at-once run is called in the list: a photo, or a file. */
    var noun by mutableStateOf("Photo")
    /** What was handed over when the page opened, so coming back doesn't start it again. */
    private var handedOver: Any? = null

    private fun ended() {
        KeepGoing.end(key)
        val ready = result != null || batch.isNotEmpty()
        if (!ready && message == null) return
        if (!KeepGoing.onScreen()) ToolReminders.post(app, key.hashCode(), I18n.t(name),
            I18n.t(if (ready) "It's ready. Tap to see it." else "It couldn't finish. Tap to see why."), toolId, null)
    }

    /** Something new was handed over: whatever was going stops first, so two runs never write to one page. */
    fun handOver(given: Any): Boolean {
        if (handedOver == given) return false
        handedOver = given
        if (working) scope.coroutineContext.cancelChildren()
        return true
    }
    /** The page closed: a run still going carries on; anything else is forgotten. */
    fun closed() { if (!working) drop() }
    private fun drop() { all.remove(toolId, this); KeepGoing.end(key); scope.cancel() }

    companion object {
        private val all = java.util.concurrent.ConcurrentHashMap<String, RunSession>()
        fun of(ctx: Context, chain: Chain): RunSession = all.getOrPut(chain.id) { RunSession(ctx.applicationContext, chain.id, chain.name) }
        fun going(id: String): Boolean = all[id]?.busy == true
    }
}

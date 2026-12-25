package com.handytools.app.tools.power

import com.handytools.app.tools.SavedList
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.handytools.app.HandyApp
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.Permissions
import com.handytools.app.R
import com.handytools.app.tools.bin.AppBin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Plays a mix of up to three sleep sounds at once, each at its own level (the iPhone's NoisePlayer). The sounds are
 * synthesised on an audio thread; changing the mix glides levels (no clicks) and a slot changes sound only once its
 * old one has faded. The sleep timer fades the last minute and stops. The last mix is remembered for next time.
 * It keeps playing with the screen locked: [RestService] holds a media-playback foreground notification with Stop.
 */
object RestAudio {
    private const val RATE = 44100
    val layers = MutableStateFlow<List<NoiseSynth.Layer>>(emptyList())
    val playing = MutableStateFlow(false)
    val volume = MutableStateFlow(0.7f)
    val timerMinutes = MutableStateFlow(0)
    /** Seconds left on the sleep timer while it runs. */
    val remaining = MutableStateFlow<Int?>(null)
    /** A one-line note after the mix changes on its own (a fourth sound swapped one out). */
    val note = MutableStateFlow<String?>(null)

    private val n = NoiseSynth.MAX_LAYERS
    private val kinds = IntArray(n) { -1 }
    private val gains = FloatArray(n)
    private val sounding = IntArray(n) { -1 }
    private val current = FloatArray(n)
    private val states = Array(n) { NoiseSynth.State() }
    @Volatile private var master = 0.7f
    @Volatile private var fade = 1f
    @Volatile private var running = false
    private var loaded = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null
    private var appCtx: Context? = null

    fun load(ctx: Context) {
        appCtx = ctx.applicationContext
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("rest", 0)
        layers.value = NoiseSynth.decode(p.getString("mix", "") ?: "")
        volume.value = p.getFloat("volume", 0.7f); master = volume.value
        sync()
    }

    val title: String get() = layers.value.joinToString(" + ") { I18n.t(it.kind.title) }
    fun isOn(k: NoiseSynth.Kind) = layers.value.any { it.kind == k }

    fun toggle(ctx: Context, k: NoiseSynth.Kind) {
        val (l, gone) = NoiseSynth.toggle(layers.value, k)
        note.value = gone?.let { I18n.t(it.title) + " " + I18n.t("made way — a mix holds three sounds.") }
        layers.value = l; sync(ctx)
        if (l.isEmpty()) scope.launch { delay(400); if (layers.value.isEmpty()) stop(ctx) }
        else if (!playing.value) start(ctx)
    }

    fun remove(ctx: Context, k: NoiseSynth.Kind) {
        layers.value = layers.value.filter { it.kind != k }; sync(ctx)
        if (layers.value.isEmpty()) scope.launch { delay(400); if (layers.value.isEmpty()) stop(ctx) }
    }

    fun setLevel(ctx: Context, k: NoiseSynth.Kind, v: Float) {
        layers.value = layers.value.map { if (it.kind == k) it.copy(level = v.toDouble().coerceIn(0.05, 1.0)) else it }; sync(ctx)
    }

    fun setVolume(ctx: Context, v: Float) {
        volume.value = v.coerceIn(0f, 1f); master = volume.value
        ctx.getSharedPreferences("rest", 0).edit().putFloat("volume", volume.value).apply()
    }

    /** One tap on a ready-made mix plays it (tap it again to stop). */
    fun play(ctx: Context, m: NoiseSynth.Mix) {
        note.value = null
        if (NoiseSynth.isMix(layers.value, m) && playing.value) { stop(ctx); return }
        layers.value = m.layers.map { NoiseSynth.Layer(it.first, it.second) }; sync(ctx)
        if (!playing.value) start(ctx)
    }

    fun playPause(ctx: Context) {
        if (playing.value) { stop(ctx); return }
        if (layers.value.isEmpty()) { layers.value = listOf(NoiseSynth.Layer(NoiseSynth.Kind.BROWN, 0.8)); sync(ctx) }
        start(ctx)
    }

    /** Give each sound a stable slot so changing one never restarts the others. */
    @Synchronized private fun sync(ctx: Context? = null) {
        val wanted = layers.value.take(n)
        for (s in 0 until n) if (kinds[s] >= 0 && wanted.none { it.kind.ordinal == kinds[s] }) kinds[s] = -1
        for (l in wanted) {
            val id = l.kind.ordinal
            val slot = (0 until n).firstOrNull { kinds[it] == id } ?: (0 until n).firstOrNull { kinds[it] == -1 } ?: continue
            gains[slot] = l.level.toFloat(); kinds[slot] = id
        }
        (ctx ?: appCtx)?.getSharedPreferences("rest", 0)?.edit()?.putString("mix", NoiseSynth.encode(layers.value))?.apply()
    }

    fun start(ctx: Context) {
        if (running || layers.value.isEmpty()) return
        appCtx = ctx.applicationContext
        running = true; fade = 1f
        playing.value = true
        RestService.ensure(ctx)
        thread(isDaemon = true, name = "tenzy-rest") { audioLoop() }
        if (timerMinutes.value > 0) setTimer(ctx, timerMinutes.value)
    }

    fun stop(ctx: Context? = null) {
        running = false
        timerJob?.cancel(); timerJob = null; remaining.value = null
        playing.value = false
    }

    fun setTimer(ctx: Context, minutes: Int) {
        timerMinutes.value = minutes
        timerJob?.cancel(); timerJob = null; remaining.value = null; fade = 1f
        if (minutes <= 0 || !playing.value) return
        // Counted against the clock (not ticks), so it stays right when the phone sleeps.
        val end = SystemClock.elapsedRealtime() + minutes * 60_000L
        timerJob = scope.launch {
            while (true) {
                val left = ((end - SystemClock.elapsedRealtime()) / 1000).toInt()
                if (left <= 0) break
                remaining.value = left
                if (left < 60) fade = left / 60f      // the last minute fades out
                delay(1000)
            }
            remaining.value = null
            stop(ctx); timerMinutes.value = 0
        }
    }

    private fun audioLoop() {
        val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val frames = (minBuf / 4).coerceAtLeast(2048)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(frames * 4).setTransferMode(AudioTrack.MODE_STREAM).build()
        }.getOrNull()
        if (track == null || runCatching { track.play() }.isFailure) {
            running = false; playing.value = false; track?.release()
            note.value = I18n.t("Couldn't start the sound. Another app may be using the speaker — try again."); return
        }
        // every slot fades in from silence
        for (s in 0 until n) { sounding[s] = -1; current[s] = 0f }
        val buf = ShortArray(frames * 2)
        val f = FloatArray(2)
        val all = NoiseSynth.Kind.entries
        while (running) {
            for (s in 0 until n) if (sounding[s] != kinds[s] && current[s] < 0.0005f) {
                sounding[s] = kinds[s]; if (kinds[s] >= 0) states[s].reset()
            }
            val g = master * fade
            for (i in 0 until frames) {
                var l = 0f; var r = 0f
                for (s in 0 until n) {
                    val pk = sounding[s]
                    if (pk < 0) continue
                    val target = if (kinds[s] == pk) gains[s] else 0f
                    current[s] += (target - current[s]) * 0.0004f      // ~50 ms glide: no clicks
                    states[s].frame(all[pk], RATE.toDouble(), f)
                    l += f[0] * current[s]; r += f[1] * current[s]
                }
                buf[2 * i] = (tanh(l.toDouble()) * g * Short.MAX_VALUE).toInt().toShort()
                buf[2 * i + 1] = (tanh(r.toDouble()) * g * Short.MAX_VALUE).toInt().toShort()
            }
            if (runCatching { track.write(buf, 0, buf.size) }.isFailure) break
        }
        runCatching { track.stop() }; runCatching { track.release() }
    }
}

/**
 * The night recorder (the iPhone's NightRecorder): listens with the screen locked and keeps only the loud moments —
 * snoring, talking, the cat — as short clips with their time and peak. Everything stays on the phone.
 */
object NightRecorder {
    data class Event(val id: String, val millis: Long, val seconds: Double, val peakDB: Double, val file: String)

    val armed = MutableStateFlow(false)
    val capturing = MutableStateFlow(false)
    val db = MutableStateFlow(0.0)
    val baseline = MutableStateFlow(35.0)
    val events = MutableStateFlow<List<Event>>(emptyList())
    /** Why listening stopped by itself (the microphone couldn't be opened), shown on the page. */
    val error = MutableStateFlow<String?>(null)
    @Volatile private var running = false

    fun dir(ctx: Context) = File(ctx.filesDir, "Rest").also { it.mkdirs() }
    private fun index(ctx: Context) = File(dir(ctx), "events.json")

    fun load(ctx: Context) { events.value = read(ctx) }

    fun read(ctx: Context): List<Event> = SavedList.read(index(ctx), this::one)
    private fun one(o: JSONObject) = Event(o.getString("id"), o.getLong("date"), o.getDouble("seconds"), o.getDouble("peakDB"), o.getString("file"))

    private fun save(ctx: Context, list: List<Event>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("date", it.millis).put("seconds", it.seconds).put("peakDB", it.peakDB).put("file", it.file)) }
        SavedList.write(index(ctx), a, this::one)
        events.value = list
    }

    fun add(ctx: Context, e: Event) = save(ctx, read(ctx) + e)

    fun file(ctx: Context, e: Event) = File(dir(ctx), e.file)

    /** Into Recently deleted, with its sound file. */
    fun delete(ctx: Context, e: Event) {
        AppBin.keep(ctx, "nightClip", java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(e.millis) + " · ${e.seconds.toInt()} s",
            index(ctx), "id", e.id, listOf(file(ctx, e)))
        save(ctx, read(ctx).filter { it.id != e.id })
    }

    fun clearAll(ctx: Context) { read(ctx).forEach { delete(ctx, it) } }

    /** Asks only once the person taps Start (the screen asks for the microphone first). */
    fun start(ctx: Context): Boolean {
        if (running) return true
        if (ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        running = true; armed.value = true; error.value = null
        RestService.ensure(ctx)
        val app = ctx.applicationContext
        thread(isDaemon = true, name = "tenzy-night") { listen(app) }
        return true
    }

    fun stop() { running = false }

    @SuppressLint("MissingPermission")
    private fun listen(ctx: Context) {
        val rate = 22050
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching { AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(minBuf, 8192) * 2) }.getOrNull()
        val busy = I18n.t("Couldn't open the microphone. Another app may be using it — close it and try again.")
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { rec?.release(); running = false; armed.value = false; error.value = busy; return }
        if (runCatching { rec.startRecording() }.isFailure || rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            rec.release(); running = false; armed.value = false; error.value = busy; return
        }
        val det = SoundEventDetector()
        val chunk = ShortArray(rate / 10)            // a tenth of a second per level reading
        val started = SystemClock.elapsedRealtime()
        // A short look-back, so a clip starts with the moment that set it off, not after it.
        val back = ArrayDeque<ShortArray>()
        var out: RandomAccessFile? = null; var outFile: File? = null; var outStart = 0L; var bytes = 0L
        while (running) {
            val got = rec.read(chunk, 0, chunk.size)
            if (got <= 0) { if (got < 0) break else continue }
            var sum = 0.0
            for (i in 0 until got) { val v = chunk[i] / 32768.0; sum += v * v }
            val rms = sqrt(sum / got)
            val level = (20.0 * log10(if (rms < 1e-6) 1e-6 else rms) + 94.0).coerceIn(0.0, 120.0)
            db.value = level; baseline.value = det.baselineDB
            val piece = chunk.copyOf(got)
            val t = (SystemClock.elapsedRealtime() - started) / 1000.0
            when (det.feed(level, t)) {
                SoundEventDetector.Change.START -> {
                    val f = File(dir(ctx), "rest-${System.currentTimeMillis()}.wav")
                    out = runCatching { RandomAccessFile(f, "rw").also { it.setLength(0); it.write(Wav.header(rate, 0)) } }.getOrNull()
                    outFile = f; outStart = System.currentTimeMillis() - (back.size * 100L); bytes = 0
                    out?.let { o -> back.forEach { b -> val bb = Wav.le(b); o.write(bb); bytes += bb.size } }
                    capturing.value = out != null
                }
                SoundEventDetector.Change.STOP -> {
                    val o = out; val f = outFile; val ev = det.events.lastOrNull()
                    if (o != null && f != null && ev != null) {
                        runCatching { o.seek(0); o.write(Wav.header(rate, bytes)); o.close() }
                        add(ctx, Event(java.util.UUID.randomUUID().toString(), outStart, ev.end - ev.start, ev.peakDB, f.name))
                    }
                    out = null; outFile = null; capturing.value = false
                }
                SoundEventDetector.Change.NONE -> {}
            }
            out?.let { o -> val bb = Wav.le(piece); runCatching { o.write(bb) }; bytes += bb.size }
            back.addLast(piece); while (back.size > 5) back.removeFirst()
        }
        // Stopped mid-moment: keep what was heard.
        val o = out; val f = outFile
        if (o != null && f != null) {
            runCatching { o.seek(0); o.write(Wav.header(rate, bytes)); o.close() }
            add(ctx, Event(java.util.UUID.randomUUID().toString(), outStart, bytes / 2.0 / rate, db.value, f.name))
        }
        runCatching { rec.stop() }; rec.release()
        capturing.value = false; armed.value = false; running = false
    }

    // playing a clip back
    private var player: MediaPlayer? = null
    val playingId = MutableStateFlow<String?>(null)
    fun play(ctx: Context, e: Event) {
        stopPlayback()
        player = runCatching { MediaPlayer().apply { setDataSource(file(ctx, e).absolutePath); prepare(); setOnCompletionListener { stopPlayback() }; start() } }.getOrNull()
        playingId.value = if (player != null) e.id else null
    }
    fun stopPlayback() { runCatching { player?.stop(); player?.release() }; player = null; playingId.value = null }
}

/**
 * Keeps Sleep Sounds and the night recorder going with the screen locked: a foreground service (media playback while a
 * sound plays, microphone while the recorder listens) whose notification shows what's on, with a Stop button. It ends
 * by itself once neither is on. Started only from a tap in the app.
 */
class RestService : Service() {
    companion object {
        private const val STOP = "stop"
        private const val NOTE_ID = 7360
        fun ensure(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, RestService::class.java)) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { RestAudio.stop(this); NightRecorder.stop(); NightRecorder.stopPlayback() }
        show()
        if (!watching) {
            watching = true
            scope.launch {
                combine(RestAudio.playing, NightRecorder.armed, RestAudio.remaining, RestAudio.layers, NightRecorder.capturing) { a, b, _, _, _ -> a || b }
                    .collect { on -> if (on) show() else { ServiceCompat.stopForeground(this@RestService, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() } }
            }
        }
        return START_NOT_STICKY
    }

    private var lastType = -1
    private fun show() {
        val open = PendingIntent.getActivity(this, 7361, Intent(this, MainActivity::class.java).putExtra("route", "rest")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 7362, Intent(this, RestService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val playing = RestAudio.playing.value; val rec = NightRecorder.armed.value
        val title = when {
            playing && rec -> I18n.t("Sleep sounds and the night recorder are on")
            rec -> I18n.t("Night recorder is listening")
            else -> I18n.t("Sleep sounds")
        }
        val left = RestAudio.remaining.value
        val line = listOfNotNull(
            RestAudio.title.takeIf { playing && it.isNotEmpty() },
            left?.let { I18n.t("fades out in") + " " + (if (it >= 60) "${it / 60} min" else "$it s") },
            I18n.t("Recording a loud moment…").takeIf { NightRecorder.capturing.value },
        ).joinToString(" · ")
        val n = NotificationCompat.Builder(this, HandyApp.CH_TOOLS).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title).setContentText(line).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(open).addAction(0, I18n.t("Stop"), stop).build()
        var type = 0
        if (Build.VERSION.SDK_INT >= 29) {
            if (playing || !rec) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (rec && Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (type != lastType) {
            runCatching { ServiceCompat.startForeground(this, NOTE_ID, n, type) }.onFailure { stopSelf() }
            lastType = type
        } else runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTE_ID, n) }
    }

    override fun onDestroy() { scope.coroutineContext[Job]?.cancel(); super.onDestroy() }
}

/** The nightly "time to wind down" nudge (the iPhone's RestNight bedtime). Tapping it opens Sleep Sounds. */
object Bedtime {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("rest", 0)
    fun on(ctx: Context) = prefs(ctx).getBoolean("bed.on", false)
    fun hour(ctx: Context) = prefs(ctx).getInt("bed.hour", 22)
    fun minute(ctx: Context) = prefs(ctx).getInt("bed.minute", 0)

    fun set(ctx: Context, on: Boolean, hour: Int, minute: Int) {
        prefs(ctx).edit().putBoolean("bed.on", on).putInt("bed.hour", hour).putInt("bed.minute", minute).apply()
        arm(ctx)
    }

    private fun pi(ctx: Context, still: Boolean = false) = PendingIntent.getBroadcast(ctx, if (still) 7366 else 7363, Intent(ctx, BedtimeReceiver::class.java).setAction(BedtimeReceiver.NUDGE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun arm(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pi(ctx)); am.cancel(pi(ctx, still = true))
        if (!on(ctx)) return
        val at = RestNight.nextBedtime(hour(ctx), minute(ctx)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // Its twin rings on a phone lying still too; the first to come tells, the other is quiet.
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx, still = true)) }
        am.setWindow(AlarmManager.RTC_WAKEUP, at, 5 * 60_000L, pi(ctx))
    }
    fun notifyOnce(ctx: Context) {
        val now = System.currentTimeMillis(); val last = prefs(ctx).getLong("bed.told", 0L)
        if (!com.handytools.app.tools.notice.Booking.fresh(last, now)) return
        prefs(ctx).edit().putLong("bed.told", now).apply(); notify(ctx)
    }

    fun notify(ctx: Context, test: Boolean = false) {
        if (!Permissions.canPostNotifications(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel("rest", I18n.t("Sleep Sounds"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(ctx, 7364, Intent(ctx, MainActivity::class.java).putExtra("route", "rest")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = (if (test) I18n.t("Test run") + " · " else "") + I18n.t("Time to wind down")
        runCatching {
            nm.notify(7365, NotificationCompat.Builder(ctx, "rest").setSmallIcon(R.drawable.ic_notif).setContentTitle(title)
                .setContentText(I18n.t("Tap to start your sleep sound and the night recorder.")).setContentIntent(open).setAutoCancel(true).build())
        }
    }
}

class BedtimeReceiver : BroadcastReceiver() {
    companion object { const val NUDGE = "com.tenzy.rest.BEDTIME" }
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching { if (intent.action == NUDGE && Bedtime.on(ctx)) Bedtime.notifyOnce(ctx); Bedtime.arm(ctx) }
    }
}

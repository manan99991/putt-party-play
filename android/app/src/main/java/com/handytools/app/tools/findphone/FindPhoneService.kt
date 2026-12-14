package com.handytools.app.tools.findphone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.app.AlarmManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.handytools.app.HandyApp
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.R
import com.handytools.app.tools.power.FlTorch
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.sin

/** Settings shared by the screen and the service. */
object FindPhoneSettings {
    private const val P = "findphone"
    fun prefs(ctx: Context) = ctx.getSharedPreferences(P, 0)
    fun claps(ctx: Context) = prefs(ctx).getBoolean("claps", true)
    fun whistle(ctx: Context) = prefs(ctx).getBoolean("whistle", true)
    fun sensitivity(ctx: Context) = prefs(ctx).getFloat("sens", 1f).toDouble()
    /** 0 = until I stop it (the default since 14 Dec). */
    fun hours(ctx: Context) = prefs(ctx).getInt("hours", 0)
    /** Always ready: once turned on, it turns itself back on whenever Tenzy is opened, until it's turned off. */
    fun alwaysReady(ctx: Context) = prefs(ctx).getBoolean("alwaysReady", true)
    fun wantOn(ctx: Context) = prefs(ctx).getBoolean("wantOn", false)
    fun setWantOn(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("wantOn", on).apply()
    /** One quiet note at 8 PM when it's off. Off until the person turns it on. */
    fun remindEvening(ctx: Context) = prefs(ctx).getBoolean("remindEvening", false)
    fun lastRang(ctx: Context): String? = prefs(ctx).getString("lastRang", null)
    fun flash(ctx: Context) = prefs(ctx).getBoolean("flash", true)
    fun guardPickup(ctx: Context) = prefs(ctx).getBoolean("guardPickup", false)
    fun guardUnplug(ctx: Context) = prefs(ctx).getBoolean("guardUnplug", false)
}

/**
 * Phone safety's listener (twin of iOS FindPhone; was "Find My Phone" until 14 Dec). A foreground service of type microphone, so it keeps hearing with
 * the screen locked; the ongoing notification says it's listening and has a Turn off button. On a clap pattern or a
 * whistle it rings on the alarm stream (heard on silent), buzzes and strobes the light until "Found it". Phone Guard
 * rings if the phone is picked up or unplugged, and only the screen lock (PIN, pattern or fingerprint) stops it.
 * Everything is heard on the phone; nothing is recorded or kept.
 */
class FindPhoneService : Service() {

    enum class Mode { OFF, LISTENING, TESTING, HEARD_TEST, RINGING }

    companion object {
        private val _mode = MutableStateFlow(Mode.OFF)
        val mode: StateFlow<Mode> = _mode
        private val _reason = MutableStateFlow<String?>(null)
        /** "claps", "whistle", "moved" or "unplugged". */
        val reason: StateFlow<String?> = _reason
        private val _until = MutableStateFlow<Long?>(null)
        val until: StateFlow<Long?> = _until
        /** True only while the alarm is actually sounding: the "Here I am!" card shows on this, never on the mode alone. */
        private val _ringingNow = MutableStateFlow(false)
        val ringingNow: StateFlow<Boolean> = _ringingNow
        /** Why listening stopped when nobody turned it off. Shown on the page and as a notification: never silent. */
        private val _stopNote = MutableStateFlow<String?>(null)
        val stopNote: StateFlow<String?> = _stopNote
        private val _lastRang = MutableStateFlow<String?>(null)
        val lastRang: StateFlow<String?> = _lastRang
        fun loadLastRang(ctx: Context) { if (_lastRang.value == null) _lastRang.value = FindPhoneSettings.lastRang(ctx) }

        private const val ACTION_START = "start"
        private const val ACTION_TEST = "test"
        private const val ACTION_STOP = "stop"
        private const val ACTION_FOUND = "found"
        private const val NOTE_ID = 7301

        fun start(ctx: Context, test: Boolean = false) {
            val i = Intent(ctx, FindPhoneService::class.java).setAction(if (test) ACTION_TEST else ACTION_START)
            ContextCompat.startForegroundService(ctx, i)
        }
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, FindPhoneService::class.java).setAction(ACTION_STOP)) }
        /** "Turn off": the person's choice, so Always ready won't turn it back on. */
        fun turnOff(ctx: Context) { FindPhoneSettings.setWantOn(ctx, false); stop(ctx) }
        /** Tenzy came to the front (MainActivity.onResume): Always ready turns it back on. A microphone service may only
         *  start while the app is in front (Android 14), and this is called only then. */
        fun appResumed(ctx: Context) {
            if (_mode.value == Mode.OFF && FindPhoneSettings.alwaysReady(ctx) && FindPhoneSettings.wantOn(ctx) &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                runCatching { start(ctx) }
            }
            FindPhoneNudge.arm(ctx, _mode.value == Mode.OFF)
        }
        /** UI tests and the screen's debug line: the alarm stream's level and max. */
        fun alarmLevel(ctx: Context): Pair<Int, Int> {
            val am = ctx.getSystemService(AudioManager::class.java) ?: return 0 to 0
            return am.getStreamVolume(AudioManager.STREAM_ALARM) to am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        }
        /** Stop ringing and keep listening. The screen checks the lock first for a guard alarm. */
        fun found(ctx: Context) { ctx.startService(Intent(ctx, FindPhoneService::class.java).setAction(ACTION_FOUND)) }
        fun isThief(r: String?) = r == "moved" || r == "unplugged"
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var record: AudioRecord? = null
    private var reader: Thread? = null
    @Volatile private var paused = false
    private var track: AudioTrack? = null
    private var torch: FlTorch? = null
    private var strobeOn = false
    private var sensors: SensorManager? = null
    private var baseline: FloatArray? = null
    private var movedRun = 0
    private var wasPlugged = false
    private var batteryWatch: BroadcastReceiver? = null
    private val boost = VolumeBoost()
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private var silencedNoted = false
    private var misses = 0

    private val stopper = Runnable {
        FindPhoneSettings.setWantOn(this, false)
        stopAll()
        tell(I18n.t("Phone safety turned off at the time you picked."))
    }
    /** Every second while ringing: still sounding? A call or another app can stop it; try again, and after three misses
     *  stop showing "Here I am!". */
    private val heartbeat = object : Runnable {
        override fun run() {
            if (_mode.value != Mode.RINGING) return
            val t = track
            if (t == null || t.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching { t?.play() }
                misses = if (track?.playState == AudioTrack.PLAYSTATE_PLAYING) 0 else misses + 1
            }
            _ringingNow.value = track?.playState == AudioTrack.PLAYSTATE_PLAYING
            if (misses >= 3) {
                silence(); backToListening()
                _lastRang.value = (_lastRang.value ?: "") + " · " + I18n.t("the sound was stopped by another app")
                return
            }
            main.postDelayed(this, 1000)
        }
    }
    private val ringStop = Runnable { silence(); backToListening() }
    private val buzzer = object : Runnable {
        override fun run() {
            vibrate(500)
            main.postDelayed(this, 1200)
        }
    }
    private val strobe = object : Runnable {
        override fun run() {
            strobeOn = !strobeOn
            torch?.set(strobeOn)
            main.postDelayed(this, 120)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START, ACTION_TEST -> {
                if (intent.action == ACTION_START) FindPhoneSettings.setWantOn(this, true)
                begin(test = intent.action == ACTION_TEST)
            }
            ACTION_FOUND -> { silence(); backToListening() }
            ACTION_STOP -> stopAll()
            else -> stopAll()   // restarted by the system with no command: don't listen unasked
        }
        return START_NOT_STICKY
    }

    private fun micGranted() = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun begin(test: Boolean) {
        if (!micGranted()) { stopAll(); return }
        _mode.value = if (test) Mode.TESTING else Mode.LISTENING
        _reason.value = null
        _stopNote.value = null
        goForeground()
        startListening()
        main.removeCallbacks(stopper)
        val h = FindPhoneSettings.hours(this)
        if (!test && h > 0) {
            _until.value = System.currentTimeMillis() + h * 3_600_000L
            main.postDelayed(stopper, h * 3_600_000L)
        } else _until.value = null
        if (!test) armGuard()
        FindPhoneNudge.arm(this, false)
    }

    private fun goForeground() {
        val open = PendingIntent.getActivity(this, 7301, Intent(this, MainActivity::class.java)
            .putExtra("route", "findphone").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val off = PendingIntent.getService(this, 7302, Intent(this, FindPhoneService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, HandyApp.CH_TOOLS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t("Phone safety is on"))
            .setContentText(I18n.t("Clap 3 times or whistle and your phone rings."))
            .setOngoing(true).setContentIntent(open)
            .addAction(0, I18n.t("Turn off"), off)
            .build()
        ServiceCompat.startForeground(this, NOTE_ID, n,
            if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
    }

    @SuppressLint("MissingPermission")
    private fun startListening() {
        stopListening()
        val rate = 44_100
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        if (minBuf <= 0) { stopAll(); return }
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, maxOf(minBuf, 8192) * 2)
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            rec?.release()
            lost(I18n.t("The microphone isn't available right now. Open Phone safety to turn it back on."))
            return
        }
        val sens = FindPhoneSettings.sensitivity(this)
        val claps = if (FindPhoneSettings.claps(this)) PhoneFinder.Claps(rate.toDouble(), sensitivity = sens) else null
        val whistle = if (FindPhoneSettings.whistle(this)) PhoneFinder.Whistle(rate.toDouble(), sens) else null
        record = rec
        paused = false
        rec.startRecording()
        watchSilencing(rec)
        reader = Thread {
            val buf = FloatArray(4410)
            while (record === rec) {
                val n = rec.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                if (n <= 0) {
                    if (n < 0) {
                        // The microphone went away under us (not stopped by Tenzy): say so, never stop silently.
                        if (record === rec) main.post { lost(I18n.t("The microphone isn't available right now. Open Phone safety to turn it back on.")) }
                        break
                    } else continue
                }
                if (paused) continue
                val x = if (n == buf.size) buf.copyOf() else buf.copyOf(n)
                val byClap = claps?.feed(x) ?: false
                val byWhistle = whistle?.feed(x) ?: false
                if (byClap || byWhistle) {
                    paused = true
                    main.post { heard(if (byClap) "claps" else "whistle") }
                }
            }
        }.apply { isDaemon = true; name = "findphone-ear"; start() }
    }

    /** Android 10+: when a call or another app takes the microphone, this app's recording is silenced (it hears zeros, no
     *  error). Say so on the page and in a notification, and clear it once the microphone is back. */
    private fun watchSilencing(rec: AudioRecord) {
        if (Build.VERSION.SDK_INT < 29) return
        val am = getSystemService(AudioManager::class.java) ?: return
        recordingCallback?.let { runCatching { am.unregisterAudioRecordingCallback(it) } }
        val cb = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
                val mine = configs.firstOrNull { it.clientAudioSessionId == rec.audioSessionId } ?: return
                if (mine.isClientSilenced) {
                    if (!silencedNoted) {
                        silencedNoted = true
                        val why = I18n.t("A call or another app is using the microphone. Phone safety listens again when it's done.")
                        _stopNote.value = why
                        tell(why)
                    }
                } else if (silencedNoted) {
                    silencedNoted = false
                    _stopNote.value = null
                    runCatching { getSystemService(NotificationManager::class.java).cancel(NOTE_ID + 2) }
                }
            }
        }
        recordingCallback = cb
        runCatching { am.registerAudioRecordingCallback(cb, main) }
    }

    /** Listening ended without anyone turning it off: off, with the reason on the page and in a notification. */
    private fun lost(why: String) {
        if (_mode.value == Mode.OFF) return
        stopAll()
        _stopNote.value = why
        tell(why)
    }

    /** A notification that opens Phone safety; only when Tenzy isn't on screen (the page says it already). */
    private fun tell(body: String) {
        if (!com.handytools.app.ui.DoneNotice.away()) return
        if (!com.handytools.app.Permissions.canPostNotifications(this)) return
        val open = PendingIntent.getActivity(this, 7305, Intent(this, MainActivity::class.java)
            .putExtra("route", "findphone").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(this, HandyApp.CH_TOOLS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t("Phone safety stopped listening")).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTE_ID + 2, n) }
    }

    private fun stopListening() {
        recordingCallback?.let { cb -> runCatching { getSystemService(AudioManager::class.java)?.unregisterAudioRecordingCallback(cb) } }
        recordingCallback = null
        silencedNoted = false
        val rec = record
        record = null
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        reader = null
    }

    private fun heard(how: String) {
        when (_mode.value) {
            Mode.TESTING -> { _mode.value = Mode.HEARD_TEST; stopListening(); chime(); return }
            Mode.LISTENING -> {}
            else -> return
        }
        _mode.value = Mode.RINGING
        _reason.value = how
        val whenText = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        val what = when (how) {
            "claps" -> I18n.t("heard claps")
            "whistle" -> I18n.t("heard a whistle")
            "moved" -> I18n.t("Someone picked up your phone.")
            else -> I18n.t("Someone unplugged your phone.")
        }
        val line = I18n.t("Last rang at") + " " + whenText + " · " + what
        _lastRang.value = line
        FindPhoneSettings.prefs(this).edit().putString("lastRang", line).apply()
        ring()
        // Bring the phone's screen up with the "Found it" page and a loud notification.
        val open = PendingIntent.getActivity(this, 7303, Intent(this, MainActivity::class.java)
            .putExtra("route", "findphone").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val body = when (how) {
            "moved" -> I18n.t("Someone picked up your phone.")
            "unplugged" -> I18n.t("Someone unplugged your phone.")
            "claps" -> I18n.t("Tenzy heard you clap.") + " " + I18n.t("Tap to stop the ringing.")
            else -> I18n.t("Tenzy heard you whistle.") + " " + I18n.t("Tap to stop the ringing.")
        }
        val b = NotificationCompat.Builder(this, HandyApp.CH_ALARM)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t("Here I am!")).setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(open).setAutoCancel(true)
        if (!isThief(how)) {
            val found = PendingIntent.getService(this, 7304, Intent(this, FindPhoneService::class.java).setAction(ACTION_FOUND), PendingIntent.FLAG_IMMUTABLE)
            b.addAction(0, I18n.t("Found it"), found)
        }
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTE_ID + 1, b.build()) }
    }

    /** A rising-falling siren on the alarm stream (plays on silent and Do Not Disturb's alarms), looped, from the
     *  phone's own speaker even with Bluetooth connected, with the alarm volume at full until it stops. */
    private fun ring() {
        silenceSound()
        val am = getSystemService(AudioManager::class.java)
        if (am != null) {
            val cur = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = boost.begin(cur, max)
            boost.saved?.let { FindPhoneSettings.prefs(this).edit().putInt("volRestore", it).apply() }
            runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, target, 0) }
        }
        track = siren(seconds = 2.0, low = 1100.0, high = 2600.0, loop = true)?.also { t ->
            val speaker = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            if (speaker != null) runCatching { t.setPreferredDevice(speaker) }
            runCatching { t.setVolume(1f) }
            runCatching { t.play() }
        }
        _ringingNow.value = track?.playState == AudioTrack.PLAYSTATE_PLAYING
        misses = 0
        main.removeCallbacks(heartbeat)
        main.postDelayed(heartbeat, 1000)
        if (FindPhoneSettings.flash(this)) {
            if (torch == null) torch = runCatching { FlTorch(this) }.getOrNull()
            if (torch?.hasFlash == true) main.post(strobe)
        }
        main.post(buzzer)
        main.removeCallbacks(ringStop)
        // A minute at most, then back to listening; a guard alarm keeps going for 5 minutes.
        main.postDelayed(ringStop, if (isThief(_reason.value)) 300_000L else 60_000L)
    }

    private fun chime() {
        val t = siren(seconds = 0.35, low = 1200.0, high = 1600.0, loop = false)
        t?.play()
        vibrate(200)
        main.postDelayed({ runCatching { t?.release() } }, 800)
    }

    private fun siren(seconds: Double, low: Double, high: Double, loop: Boolean): AudioTrack? {
        val rate = 44_100
        val n = (seconds * rate).toInt()
        val pcm = ShortArray(n)
        var ph = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val f = low + (high - low) * (if (t < 0.5) t * 2 else (1 - t) * 2)
            ph += 2 * PI * f / rate
            val edge = minOf(1.0, i / 400.0, (n - i) / 400.0)
            pcm[i] = (sin(ph) * 0.9 * edge * Short.MAX_VALUE).toInt().toShort()
        }
        return runCatching {
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
            t.write(pcm, 0, n)
            if (loop) t.setLoopPoints(0, n, -1)
            t
        }.getOrNull()
    }

    private fun vibrate(ms: Long) {
        val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        // As an alarm, so it buzzes on silent and through Do Not Disturb's alarms.
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        @Suppress("DEPRECATION")
        runCatching { v?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE), attrs) }
    }

    private fun silenceSound() { runCatching { track?.stop() }; runCatching { track?.release() }; track = null }

    private fun silence() {
        silenceSound()
        _ringingNow.value = false
        main.removeCallbacks(heartbeat)
        val am = getSystemService(AudioManager::class.java)
        if (am != null) {
            val back = boost.end(am.getStreamVolume(AudioManager.STREAM_ALARM))
            if (back != null) runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, back, 0) }
        }
        FindPhoneSettings.prefs(this).edit().remove("volRestore").apply()
        main.removeCallbacks(buzzer)
        main.removeCallbacks(strobe)
        main.removeCallbacks(ringStop)
        if (strobeOn) { torch?.set(false); strobeOn = false }
        runCatching { getSystemService(NotificationManager::class.java).cancel(NOTE_ID + 1) }
    }

    private fun backToListening() {
        if (_mode.value != Mode.RINGING) return
        _mode.value = Mode.LISTENING
        _reason.value = null
        startListening()
        armGuard()
    }

    // ---- Phone Guard ----

    private val motion = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (_mode.value != Mode.LISTENING) return
            val g = floatArrayOf(e.values[0] / 9.81f, e.values[1] / 9.81f, e.values[2] / 9.81f)
            val b = baseline ?: run { baseline = g; return }
            movedRun = if (PhoneFinder.moved(b[0].toDouble(), b[1].toDouble(), b[2].toDouble(), g[0].toDouble(), g[1].toDouble(), g[2].toDouble())) movedRun + 1 else 0
            if (movedRun >= 3) { movedRun = 0; sensors?.unregisterListener(this); paused = true; heard("moved") }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
    private val armGuardLater = Runnable {
        baseline = null; movedRun = 0
        val sm = getSystemService(SensorManager::class.java)
        sensors = sm
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(motion, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    private fun plugged(): Boolean {
        val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }

    /** Waits 10 seconds (time to put the phone down), then takes how it's lying as the resting position. */
    private fun armGuard() {
        disarmGuard()
        if (FindPhoneSettings.guardUnplug(this)) {
            wasPlugged = plugged()
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (_mode.value != Mode.LISTENING) return
                    if (i.action == Intent.ACTION_POWER_DISCONNECTED && wasPlugged) { paused = true; heard("unplugged") }
                    wasPlugged = i.action == Intent.ACTION_POWER_CONNECTED
                }
            }
            batteryWatch = r
            val f = IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED) }
            ContextCompat.registerReceiver(this, r, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        if (FindPhoneSettings.guardPickup(this)) main.postDelayed(armGuardLater, 10_000)
    }

    private fun disarmGuard() {
        main.removeCallbacks(armGuardLater)
        sensors?.unregisterListener(motion); sensors = null; baseline = null
        batteryWatch?.let { runCatching { unregisterReceiver(it) } }; batteryWatch = null
    }

    private fun stopAll() {
        disarmGuard()
        silence()
        stopListening()
        main.removeCallbacks(stopper)
        _until.value = null
        _reason.value = null
        _mode.value = Mode.OFF
        _stopNote.value = null
        FindPhoneNudge.arm(this, true)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        disarmGuard(); silence(); stopListening(); main.removeCallbacksAndMessages(null)
        if (_mode.value != Mode.OFF) {
            // Ended by the system, not by the person: never silently.
            _mode.value = Mode.OFF; _until.value = null; _reason.value = null
            val why = I18n.t("The microphone isn't available right now. Open Phone safety to turn it back on.")
            _stopNote.value = why
            tell(why)
            FindPhoneNudge.arm(this, true)
        }
        super.onDestroy()
    }
}

/** The 8 PM reminder (14 Dec): when Phone safety is off and the person asked for it, one quiet note the next evening, by
 *  an ordinary inexact alarm (no exact-alarm permission). Tapping it opens Phone safety. */
object FindPhoneNudge {
    private const val REQ = 7306
    fun arm(ctx: Context, isOff: Boolean) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(ctx, REQ, Intent(ctx, FindPhoneNudgeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        if (isOff && FindPhoneSettings.remindEvening(ctx)) runCatching { am.set(AlarmManager.RTC_WAKEUP, FindNudge.next(System.currentTimeMillis()), pi) }
    }
    fun post(ctx: Context) {
        if (!com.handytools.app.Permissions.canPostNotifications(ctx)) return
        val open = PendingIntent.getActivity(ctx, REQ, Intent(ctx, MainActivity::class.java)
            .putExtra("route", "findphone").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, HandyApp.CH_TOOLS)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t("Phone safety is off"))
            .setContentText(I18n.t("Turn it on before you put your phone down tonight."))
            .setSilent(true).setContentIntent(open).setAutoCancel(true).build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(REQ, n) }
    }
}

class FindPhoneNudgeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (FindPhoneService.mode.value == FindPhoneService.Mode.OFF && FindPhoneSettings.remindEvening(ctx)) FindPhoneNudge.post(ctx)
    }
}

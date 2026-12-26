package com.handytools.app.tools.reclaim

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.handytools.app.I18n
import com.handytools.app.MainActivity
import com.handytools.app.R

/**
 * Keeps Free up gigabytes going at full speed after the person leaves Tenzy (25 Dec, Manan: every long job finishes
 * whether the app is open or not). A foreground service of type mediaProcessing (Android 15+, dataSync before), so
 * Android doesn't freeze the work; its ongoing notification shows the bar and time left and opens the page. A partial
 * wake lock keeps the CPU awake while the screen is off, released the moment the run ends. The work itself is the same
 * coroutine as in the app (ReclaimJob), so it runs at the same speed.
 */
class ReclaimService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                   else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        runCatching { ServiceCompat.startForeground(this, ID, note(), type) }.onFailure { stopSelf(); return START_NOT_STICKY }
        if (lock == null) lock = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tenzy:reclaim")?.apply { acquire(6 * 60 * 60_000L) }
        h.removeCallbacksAndMessages(null)
        h.post(object : Runnable {
            override fun run() {
                if (!ReclaimJob.state.running && !com.handytools.app.tools.audio.AudioJobs.anyRunning()) { stopSelf(); return }
                runCatching { getSystemService(NotificationManager::class.java)?.notify(ID, note()) }
                h.postDelayed(this, 2_000)
            }
        })
        return START_NOT_STICKY
    }

    private fun note(): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t("Free up gigabytes"), NotificationManager.IMPORTANCE_LOW))
        val s = ReclaimJob.state
        val audio = if (!s.running) com.handytools.app.tools.audio.AudioJobs.runningOne() else null
        if (audio != null) return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t("Working on it")).setProgress(1000, (audio.progress * 1000).toInt(), audio.progress <= 0f)
            .setContentIntent(PendingIntent.getActivity(this, audio.tool.hashCode(), Intent(this, MainActivity::class.java).putExtra("route", audio.tool)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).setOnlyAlertOnce(true).build()
        val open = PendingIntent.getActivity(this, "reclaim".hashCode(),
            Intent(this, MainActivity::class.java).putExtra("route", "reclaim").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t("Free up gigabytes"))
            .setContentText(I18n.t("%d of %d done").replaceFirst("%d", s.current.toString()).replaceFirst("%d", s.total.toString()) + " · " + s.leftLine)
            .setProgress(1000, (s.progress * 1000).toInt(), s.progress <= 0f)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).build()
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        runCatching { lock?.takeIf { it.isHeld }?.release() }; lock = null
        super.onDestroy()
    }

    companion object {
        const val ID = 7201
        const val CHANNEL = "reclaim-run"
        fun start(ctx: Context) { runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, ReclaimService::class.java)) } }
        fun stop(ctx: Context) { runCatching { ctx.stopService(Intent(ctx, ReclaimService::class.java)) } }
    }
}

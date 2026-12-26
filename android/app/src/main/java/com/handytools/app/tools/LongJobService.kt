package com.handytools.app.tools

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
import com.handytools.app.tools.reclaim.ReclaimJob

/**
 * 26 Dec owner rule: every long job runs to the end at the same pace whether Tenzy is open or not. KeepGoing starts this
 * service with the first job and stops it with the last, so every job that uses KeepGoing (Free up gigabytes, Shrink
 * Videos and Photos, every audio job including meeting notes, video making) gets it, not just one tool.
 * Keeps Free up gigabytes going at full speed after the person leaves Tenzy (25 Dec, Manan: every long job finishes
 * whether the app is open or not). A foreground service of type mediaProcessing (Android 15+, dataSync before), so
 * Android doesn't freeze the work; its ongoing notification shows the bar and time left and opens the page. A partial
 * wake lock keeps the CPU awake while the screen is off, released the moment the run ends. The work itself is the same
 * coroutine as in the app (ReclaimJob), so it runs at the same speed.
 */
class LongJobService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                   else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        runCatching { ServiceCompat.startForeground(this, ID, note(), type) }.onFailure { stopSelf(); return START_NOT_STICKY }
        if (lock == null) lock = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tenzy:longjob")?.apply { acquire(6 * 60 * 60_000L) }
        h.removeCallbacksAndMessages(null)
        h.post(object : Runnable {
            override fun run() {
                if (!KeepGoing.busy()) { stopSelf(); return }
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
        if (!s.running) return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(I18n.t("Working on it")).setProgress(0, 0, true)
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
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
        const val ID = 7210
        const val CHANNEL = "reclaim-run"
        fun start(ctx: Context) { runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, LongJobService::class.java)) } }
        fun stop(ctx: Context) { runCatching { ctx.stopService(Intent(ctx, LongJobService::class.java)) } }
    }
}

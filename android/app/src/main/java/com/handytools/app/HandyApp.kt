package com.handytools.app

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Bundle
import androidx.core.view.doOnPreDraw
import com.handytools.app.billing.BillingManager
import com.handytools.app.data.AppDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class HandyApp : Application() {

    lateinit var db: AppDb; private set
    lateinit var billing: BillingManager; private set
    /** The store reviewers' way in: opens the tools for a while, never the subscription. */
    lateinit var reviewer: com.handytools.app.billing.ReviewerAccess; internal set
    private var deferredInitDone = false

    /** The phone's language changed while Tenzy was open: its words change too. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        I18n.load(this)
    }

    override fun onCreate() {
        super.onCreate()
        // 26 Dec: before anything reads saved data, a new version keeps a copy of it and runs its migrations (DataGuard).
        com.handytools.app.data.DataGuard.onLaunch(this)
        instance = this
        // Tenzy's own reader for the safety check, on a quiet thread: the word lists decide until it's there.
        com.handytools.app.tools.builder.SafetyReader.start()
        // Load UI translations before any screen renders (small file; falls back to English on any error).
        I18n.load(this)
        // First thing: capture any uncaught exception to a local report so crashes become readable
        // stack traces instead of a bare "the app has a bug" dialog.
        CrashReporter.install(this)
        db = AppDb.get(this)
        // Pre-warm Room off the main thread so the first DB read never blocks UI.
        CoroutineScope(Dispatchers.IO).launch { db.openHelper.writableDatabase.close() }
        billing = BillingManager(this)
        reviewer = com.handytools.app.billing.ReviewerAccess(java.io.File(noBackupFilesDir, "reviewer"))
        createChannels()
        // A long press on Tenzy's icon: the four jobs people open it for.
        CoroutineScope(Dispatchers.IO).launch { runCatching { IconShortcuts.set(this@HandyApp) } }
        // Tool reminders are lost when the app is updated or force-stopped; put them back (cheap: reads one small file).
        // The diary question and the bedtime nudge are booked again at every launch, before anything else takes a place on the alarm list.
        CoroutineScope(Dispatchers.IO).launch { runCatching { com.handytools.app.tools.health.HealthTools.book(this@HandyApp) }; runCatching { com.handytools.app.tools.autoruns.Autoruns.sync(this@HandyApp) }; runCatching { com.handytools.app.tools.builder.ToolReminders.resync(this@HandyApp); com.handytools.app.tools.builder.PhotoWatch.arm(this@HandyApp) } }
        // What a removed tool left behind (its alarms and alerts) is cleared, and nothing it saved is touched.
        CoroutineScope(Dispatchers.IO).launch { runCatching { com.handytools.app.tools.notice.OldMedicines.settle(this@HandyApp) } }
        // Alarm tool removed (its exact-alarm / full-screen-intent permissions are reserved for
        // dedicated alarm-clock apps). No alarm rescheduling on launch.
        scheduleDeferredInit()
    }

    /**
     * The billing connection is deferred until after the first frame so cold start
     * stays under 800ms. No network on the main thread before first draw.
     */
    private fun scheduleDeferredInit() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                if (deferredInitDone) return
                activity.window.decorView.doOnPreDraw {
                    if (!deferredInitDone) {
                        deferredInitDone = true
                        // MEASURE: cold-start timing ends here (first frame drawn). CI fills in
                        // Macrobenchmark StartupTimingMetric before/after numbers.
                        // Subscription-only: nothing else to start.
                        billing.start()
                    }
                }
            }
            override fun onActivityStarted(activity: Activity) { runCatching { com.handytools.app.tools.KeptPages.back() } }
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                // A job still going gets its line in the notifications, once Tenzy is really away.
                android.os.Handler(mainLooper).postDelayed({ runCatching { com.handytools.app.tools.KeptPages.left() } }, 1_500)
                // What the widgets show may have changed while Tenzy was open.
                CoroutineScope(Dispatchers.IO).launch { runCatching { Widgets.refresh(this@HandyApp) } }
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_TOOLS, getString(R.string.channel_tools), NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALARM, getString(R.string.channel_alarm), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // we play audio ourselves on the ALARM stream
                enableVibration(true)
            }
        )
    }

    companion object {
        const val CH_TOOLS = "tools"
        const val CH_ALARM = "alarm"
        lateinit var instance: HandyApp; private set
    }
}

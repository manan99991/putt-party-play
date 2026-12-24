package com.handytools.app

import android.app.Activity
import android.content.Context
import com.google.android.play.core.review.ReviewManagerFactory
import java.lang.ref.WeakReference

/**
 * Google Play's own "Rate Tenzy" card (the iPhone's RatingAsk, 9 Dec — Manan): after the person's 1st result they keep
 * (save or share), then the 10th, 20th, 30th and every tenth after, and right after they subscribe to Pro. Only Play's
 * own card is used and Play decides whether it actually shows (it limits how often, and never for someone who already
 * rated), so nobody is nagged. Never on launch, never mid-task. The milestone rule is pure, so it's unit-tested.
 */
object RatingAsk {
    private const val PREFS = "rating"
    @Volatile private var activity: WeakReference<Activity>? = null

    /** True when the `made`-th kept result is a milestone that hasn't been asked at yet. */
    fun shouldAsk(made: Int, lastAskedAt: Int): Boolean = made > lastAskedAt && (made == 1 || (made >= 10 && made % 10 == 0))

    fun attach(a: Activity) { activity = WeakReference(a) }
    fun detach(a: Activity) { if (activity?.get() === a) activity = null }

    /** A result was saved or shared. Counts it, and asks at a milestone. */
    fun keptSomething(ctx: Context) {
        com.handytools.app.tools.Handed.over()
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val made = p.getInt("made", 0) + 1
        p.edit().putInt("made", made).apply()
        if (!shouldAsk(made, p.getInt("askedAt", 0))) return
        p.edit().putInt("askedAt", made).apply()
        ask(2_000)
    }

    /** They just subscribed: Play's card follows the "Welcome to Pro" moment. */
    fun subscribed() = ask(2_500)

    private fun ask(delayMs: Long) {
        val a = activity?.get() ?: return
        if (a.intent?.getStringExtra("route") != null) return   // never over a CI screenshot or QA route
        a.window?.decorView?.postDelayed({
            val act = activity?.get() ?: return@postDelayed
            if (act.isFinishing || act.isDestroyed) return@postDelayed
            runCatching {
                val m = ReviewManagerFactory.create(act)
                m.requestReviewFlow().addOnCompleteListener { t -> if (t.isSuccessful) runCatching { m.launchReviewFlow(act, t.result) } }
            }
        }, delayMs)
    }
}

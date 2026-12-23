package com.handytools.app.tools.health

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.handytools.app.BuildConfig
import com.handytools.app.I18n
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HSecondaryButton
import com.handytools.app.ui.Handy
import com.handytools.app.ui.SUPPORT_EMAIL

/**
 * Something people ask Tenzy for that this Android version doesn't have. Wherever a job can be typed (Home, Describe it,
 * My stuff) they get a plain "not yet" and a way to ask for it, never a tool or an ordinary reminder that would look
 * like the real thing. Words only, so it's unit-tested.
 */
enum class NotYet(val title: String, val line: String) {
    MEDICINES("Medicine reminders aren't available on Android yet", "Please use another app for your doses, so none is missed."),
    MOOD("A mood diary isn't available on Android yet", "Nothing was made. You can ask for it below."),
    SLEEP("Sleep sounds aren't available on Android yet", "Nothing was made. You can ask for it below.");

    companion object {
        private const val PILL = "(medicines?|medications?|meds|pills?|tablets?|capsules?|antibiotics?|vitamins?|insulin|inhaler|doses?|eye ?drops|injections?|tylenol|ibuprofen|advil|aspirin)"
        private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)
        private val meds = listOf(
            r("^\\W*$PILL\\W*$"),
            r("\\b$PILL('s)? (reminders?|tracker|tracking|alarms?|alerts?|schedule|log|refills?|organi[sz]er|box|times?|diary)\\b"),
            r("\\b(reminders?|alarms?|alerts?|schedule) (for|about|of|to take) (\\w+'?s? ){0,3}$PILL\\b"),
            // "take my pills", "give Mum her 8pm tablets": swallowing them, not photographing, buying or fetching them.
            r("\\b(take|taking|took|taken|give|giving|swallow) (?!(a |the |some )?(photo|picture|pic|screenshot|scan|video)s?\\b)(?:[\\w'’.-]+ ){0,4}?$PILL\\b"),
            r("\\b(miss|missed|forget|forgot|refill|track|log|count|manage) (?:[\\w'’.-]+ ){0,3}?$PILL\\b"),
        )
        private val mood = listOf(
            r("^\\W*(moods?|diary|journal|my diary)\\W*$"),
            r("\\bmood (diary|journal|tracker|tracking|log|calendar|check)\\b"),
            r("\\b(track|log|record|note|save|write down|remember) (?:[\\w'’]+ ){0,3}?(moods?|feelings|how i feel|how i felt)\\b"),
            r("\\b(keep|write|start|daily|private|gratitude) (?:[\\w'’]+ ){0,2}?(diary|journal)\\b"),
            r("\\bhow (was|did) my day( go)?\\b"),
        )
        private val sleep = listOf(
            r("^\\W*(sleep|sleeping|insomnia|snoring|snore)\\W*$"),
            r("\\bsleep(ing)? (sounds?|timer|noises?|music|tracker|tracking|recorder|better|log)\\b"),
            r("\\b(white|pink|brown) noise\\b"), r("\\bsnor(e|es|ing)\\b"), r("\\bnight recorder\\b"),
            r("\\b(fall|falling|get|getting|help me|help|sound|sounds|music|noise) (?:[\\w'’]+ ){0,3}?(asleep|to sleep|sleep)\\b"),
            r("\\b(track|record|monitor) (?:[\\w'’]+ ){0,3}?(sleep|sleeping|asleep)\\b"),
            r("\\b(relaxing|calming|rain|ocean|wave|fan) (sounds?|noises?)\\b"),
        )
        /** Cleaning a hiss or a snore out of a recording, or a sound under a video, is a job Tenzy does. */
        private val audioJob = r("\\b(remove|clean|reduce|cut|get rid|take out|strip|add|put|mix)\\b")

        /** What was asked for that isn't here, or null. */
        fun of(asked: String, on: Boolean = HealthTools.ON): NotYet? {
            if (on) return null
            val t = asked.trim().replace(Regex("\\s+"), " ")
            return when {
                t.isEmpty() -> null
                meds.any { it.containsMatchIn(t) } -> MEDICINES
                mood.any { it.containsMatchIn(t) } -> MOOD
                sleep.any { it.containsMatchIn(t) } && !audioJob.containsMatchIn(t) -> SLEEP
                else -> null
            }
        }
    }
}

/** Says it isn't here yet, and offers the usual way to tell the developer (an email the person sends themselves). */
@Composable
fun NotYetCard(what: NotYet, asked: String) {
    val ctx = LocalContext.current
    HCard(Modifier.fillMaxWidth().testTag("not-yet")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(I18n.t(what.title), style = MaterialTheme.typography.titleSmall)
            Text(I18n.t(what.line), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
            HSecondaryButton("Tell the developer", Modifier.fillMaxWidth().testTag("not-yet-tell")) {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL?subject=" + Uri.encode("Tenzy Android ${BuildConfig.VERSION_NAME}: please add this") +
                        "&body=" + Uri.encode(asked))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }
}

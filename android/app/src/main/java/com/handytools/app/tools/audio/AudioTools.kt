package com.handytools.app.tools.audio

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.handytools.app.I18n.t
import com.handytools.app.ui.HCard
import com.handytools.app.ui.HTool
import com.handytools.app.ui.Handy
import com.handytools.app.ui.HandyColors
import com.handytools.app.ui.PowerToolPage

private val AUDIO = Color(0xFF8B5CF6)

/** The iPhone's audio tools on Android: one tile each in Home's Audio tab (Meeting Notes in Words), same ids as the iPhone. */
val AUDIO_TOOLS = listOf(
    HTool("audioedit", "Trim & Fade", "Cut the silences and fade the ends", 0, 0,
        listOf("audio editor","edit audio","trim audio","cut audio","shorten audio","crop audio","fade","fade in","fade out","silence","remove silence","cut silence","dead air","gap"),
        about = "Keep the part you want, cut the long pauses, make it sound even.", tint = AUDIO, vicon = Icons.Outlined.ContentCut),
    HTool("ringtone", "Ringtone", "From any song or clip you have", 0, 0,
        listOf("ringtone","ring tone","ringtones","custom ringtone","make a ringtone","phone ringtone","song to ringtone","alarm sound","notification sound"),
        about = "The best 30 seconds of any song or video, set as your ringtone.", tint = AUDIO, vicon = Icons.Outlined.NotificationsActive),
    HTool("audiomix", "Join & Speed", "Join clips, change the speed", 0, 0,
        listOf("join audio","merge audio","combine audio","join clips","stitch","append","speed up audio","slow down audio","playback speed","faster","slower","2x","lecture speed"),
        about = "Join recordings into one, or play a lecture faster or slower without the chipmunk effect.", tint = AUDIO, vicon = Icons.Outlined.Speed),
    HTool("audioclean", "Audio Cleanup", "Less noise, clearer voices", 0, 0,
        listOf("audio cleanup","clean up audio","clean audio","noise reduction","reduce noise","background noise","remove noise","hiss","hum","rumble","clearer","clearer voice","voice clarity","boost volume","normalize audio","even out volume","louder","noisy recording"),
        about = "Push down hiss, cut rumble and hum, and bring a quiet clip up to an even level.", tint = AUDIO, vicon = Icons.Outlined.AutoFixHigh),
    HTool("audiocompress", "Compress Audio", "Small enough to email", 0, 0,
        listOf("compress audio","shrink audio","smaller audio","audio too big","file too large","email a recording","reduce audio size","make smaller","bitrate","voice memo size"),
        about = "Make a recording small enough to email or message.", tint = AUDIO, vicon = Icons.Outlined.Compress),
    HTool("audioconvert", "Audio Convert", "For when it won't play somewhere", 0, 0,
        listOf("audio convert","audio converter","audio format","convert audio","extract audio","audio from video","video to audio","m4a","wav","ogg","opus","aac","mp3 to m4a","change audio format","sound file","audio file","music file"),
        about = "Swap audio between M4A, WAV and OGG — one file or a batch — picked by what it's for.", tint = AUDIO, vicon = Icons.Outlined.SwapHoriz),
    HTool("audiotags", "Name My Audio", "Names a song or recording and gives it a cover", 0, 0,
        listOf("album art","cover art","song info","song title","artist","album","id3","tags","rename song","music tags","metadata","artwork","name a recording"),
        about = "Listens to a recording and names it from what's said, with a cover made from its sound.", tint = AUDIO, vicon = Icons.Outlined.LibraryMusic),
    HTool("soundboard", "Change a Voice", "Chipmunk, robot, giant, alien and more", 0, 0,
        listOf("soundboard","voice changer","change my voice","change voice","robot voice","alien voice","monster voice","chipmunk","helium","giant","deep voice","funny voice","voice effect","voice fx","disguise","prank"),
        about = "Record or pick a voice and hear it as a chipmunk, a robot, a giant and more.", tint = AUDIO, vicon = Icons.Outlined.TheaterComedy),
    HTool("meetingnotes", "Meeting Notes", "What was said, and who does what", 0, 0,
        listOf("meeting notes","meeting","meeting minutes","minutes","recap","meeting recap","action items","meeting recording","record a meeting","call notes","interview","standup","stand-up","follow-up email","follow up email"),
        about = "A recorded meeting as a summary, the to-dos and a follow-up email. On your phone.", tint = Color(0xFF06B6D4), vicon = Icons.Outlined.Groups),
    HTool("speechnotes", "Notes from Speech", "Live notes, or notes from a recording", 0, 0,
        listOf("notes from speech","dictation","transcribe","transcript","speech","voice notes","meeting notes","record a meeting","summary","minutes"),
        about = "Talk and take notes, or turn a meeting recording into notes.", tint = Color(0xFF06B6D4), vicon = Icons.Outlined.RecordVoiceOver),
    HTool("audiostudio", "Audio Editor", "Trim, ringtone, join, clean up", 0, 0,
        listOf("audio editor","edit audio","trim","ringtone","join","speed","cleanup","fade","cut silence","merge audio"),
        about = "Trim, make a ringtone, join or speed up, and clean up a recording.", tint = AUDIO, vicon = Icons.Outlined.Tune),
)

/** Tools that are only a menu of jobs (Audio Editor, Notes from Speech): each job has its own tile, so the menu has none. */
val AUDIO_HUBS: Set<String> = setOf("audiostudio", "speechnotes")

/** One job inside a hub: what it's for and what you get, as the iPhone's ToolHub.Job. */
data class HubJob(val route: String, val title: String, val line: String, val gets: String)

fun hubJobs(hub: String): List<HubJob> = when (hub) {
    "speechnotes" -> listOf(
        HubJob("voice", "Talk and take notes", "Speak and watch the words appear, with a summary at the end.", "Notes kept on your phone"),
        HubJob("meetingnotes", "Notes from a meeting recording", "Pick a recording or a video of a meeting.", "Summary, to-dos and an email"),
    )
    "audiostudio" -> listOf(
        HubJob("audioedit", "Trim and fade", "Keep just the part you want, fade it in and out, cut long silences.", "A clean M4A or WAV, heard first"),
        HubJob("ringtone", "Make a ringtone", "Choose up to 30 seconds of any song or video.", "A ringtone in your sound settings"),
        HubJob("audiomix", "Join clips or change speed", "Join recordings into one, or play them faster or slower.", "One file, heard before saving"),
        HubJob("audioclean", "Make it clearer", "Remove hum and hiss, and bring a quiet recording up to an even volume.", "Clearer, before and after"),
    )
    else -> emptyList()
}

/** A hub's page: one big card per job, each opening that job's full tool. */
@Composable
fun AudioHubScreen(hub: String, open: (String) -> Unit) {
    val ctx = LocalContext.current
    PowerToolPage(hub) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t("What would you like to do?"), style = MaterialTheme.typography.bodyMedium, color = Handy.palette.textSecondary)
            hubJobs(hub).forEach { j ->
                val art = remember(j.route) { ctx.resources.getIdentifier("art_" + (if (j.route == "voice") "voicenotes" else j.route), "drawable", ctx.packageName) }
                HCard(Modifier.fillMaxWidth(), onClick = { open(j.route) }) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (art != 0) Image(painterResource(art), null, Modifier.size(44.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(t(j.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text(t(j.line), style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
                            Text("↳ " + t(j.gets), style = MaterialTheme.typography.bodySmall, color = HandyColors.Accent)
                        }
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = Handy.palette.textSecondary)
                    }
                }
            }
            // Notes from Speech: the latest five from both, each opening on its own page.
            if (hub == "speechnotes") SavedNotesList(null, most = 5)
        }
    }
}

/** A recording or video handed to one audio tool from "What to do with this" (a share from another app, or Home). */
object AudioInbox {
    private var waiting: Pair<String, Pair<android.net.Uri, String>>? = null
    fun give(route: String, file: Pair<android.net.Uri, String>) { waiting = route to file }
    /** The file waiting for [route], once. */
    fun take(route: String): Pair<android.net.Uri, String>? = waiting?.takeIf { it.first == route }?.second?.also { waiting = null }
}

/** Every audio tool that can take this recording or video, as one tap each — so none is hidden from a shared file. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun OpenInAudioTool(uri: android.net.Uri) {
    val ctx = LocalContext.current
    val open = com.handytools.app.LocalOpenTool.current ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Text(t("Or open it in a sound tool"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AUDIO_TOOLS.filter { it.route !in AUDIO_HUBS }.forEach { tool ->
            com.handytools.app.ui.HChip(com.handytools.app.ui.HomeShelves.jobName(tool.route) ?: tool.name, false) {
                if (busy) return@HChip
                busy = true
                scope.launch {
                    val local = takeLocal(ctx, uri)
                    busy = false
                    if (local != null) { AudioInbox.give(tool.route, local); open(tool.route) }
                }
            }
        }
    }
}

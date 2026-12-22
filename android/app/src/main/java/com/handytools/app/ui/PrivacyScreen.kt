package com.handytools.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The privacy policy, written to be read: what stays, what leaves, in two lists. Same text is hosted at PRIVACY_URL. */
@Composable
fun PrivacyScreen() {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = HandyTokens.Gutter)) {
        Spacer(Modifier.height(HandyTokens.Space8))
        BackArrow(Modifier.offset(x = (-12).dp))
        Text(com.handytools.app.I18n.t("Privacy"), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(HandyTokens.Space4))
        Text(com.handytools.app.I18n.t("Short version: your photos, files, recordings and words stay on this phone."), style = MaterialTheme.typography.bodyLarge, color = Handy.palette.textSecondary)
        Spacer(Modifier.height(HandyTokens.Space24))
        val t = com.handytools.app.I18n::t

        Block(t("Stays on your phone"), true, listOf(
            t("Photos, videos, PDFs and files you open, and the results, until you save or share them yourself"),
            t("Scans, receipts, warranties, invoices, notes and what's in your Vault"),
            t("Voice recordings and what was said in them"),
            t("Medicines, mood notes, reminders and your settings"),
            t("The list Search My Photos makes so it can find your pictures"),
        ), t("Kept in the app's private storage. Deleting the app deletes it. We have no server and can't see it."))

        Block(t("Never sent to us"), true, listOf(
            t("Your name or email. There is no account"),
            t("What you do in the app. We keep no usage records"),
            t("Your contacts, location, photos or recordings"),
        ), null)

        Block(t("What Google's parts send"), false, listOf(
            t("Reading text, finding faces and objects, and translating use Google ML Kit. The work happens on your phone. ML Kit tells Google the phone model, app version, an installation ID and how well it ran, to fix and improve it."),
            t("Measuring with the camera runs on Google Play Services for AR (ARCore), provided by Google and governed by the Google Privacy Policy. It can send Google device IDs and how it was used."),
            t("Neither sends your photos, words or recordings."),
        ), null)

        Block(t("No ads"), true, listOf(
            t("No ads, free or Pro. No ad code and no advertising ID."),
        ), null)

        Block(t("Payments"), false, listOf(t("Pro is \$2.99 a month or \$29.99 a year, each with a 7-day free trial, billed by Google Play. We never see your card.")), null)
        Block(t("Permissions"), false, listOf(
            t("Each one is asked for by the tool that needs it."),
            t("Camera: scanning, codes, measuring, Pro Camera, Identify, Color Vision and taking a photo in a tool."),
            t("Microphone: recording, dictation, the tuner, Hearing Boost, the sound meter, the Sleep Sounds night recorder, and Find My Phone's whistle while it's on."),
            t("Photos and videos: finding duplicates, big files, screenshots and today's papers. Everything else uses the picker."),
            t("Contacts: Contacts, Business Cards, birthdays and the weekly copy. Location: compass, GPS Dashboard, Where I Parked and Wi-Fi tools, only while you use them."),
            t("NFC: reading tags in Codes. Notifications: only the reminders you turn on."),
        ), null)
        Block(t("Network use"), false, listOf(
            t("A web page is downloaded only when you give Tenzy its link, or ask Price Watch to keep an eye on it."),
            t("The speed test downloads a test file from Cloudflare when you tap start, so Cloudflare sees your IP address."),
            t("Translation languages are downloaded from Google the first time you use them."),
            t("Device scans and phone-to-phone transfers stay on your own Wi-Fi."),
        ), null)
        Block(t("Not medical advice"), false, listOf(t("Tenzy is not a medical device and does not diagnose, treat, cure or prevent any medical condition. Ask your doctor or pharmacist.")), null)
        Block(t("Children"), false, listOf(t("Tenzy isn't for children under 13 and doesn't knowingly collect anything from them.")), null)
        OpenSourceCredits()
        Text("Questions: $SUPPORT_EMAIL · Last updated December 21, 2026", style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary)
        Spacer(Modifier.height(HandyTokens.Space32))
    }
}

@Composable
private fun Block(title: String, checks: Boolean, lines: List<String>, note: String?) {
    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
    Spacer(Modifier.height(HandyTokens.Space8))
    lines.forEach {
        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
            if (checks) Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp).padding(top = 2.dp), tint = HandyColors.Accent)
            else Icon(Icons.Outlined.Block, null, Modifier.size(18.dp).padding(top = 2.dp), tint = Handy.palette.textSecondary)
            Spacer(Modifier.width(HandyTokens.Space8))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(HandyTokens.Space24))
}

/** LGPL (14 Dec): say Tenzy uses FFmpeg, how, where its source is, and show the licence itself. */
@Composable
private fun OpenSourceCredits() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val version = androidx.compose.runtime.remember { com.handytools.app.tools.power.LegacyVideo.version() }
    Block(com.handytools.app.I18n.t("Open-source credits"), false, listOfNotNull(
        com.handytools.app.I18n.t("Old videos (DVD, WMV, Flash and more) are played with FFmpeg 7.1 (ffmpeg.org), licensed under the LGPL 2.1 and used unchanged as separate libraries. Its source: ffmpeg.org/releases/ffmpeg-7.1.tar.xz. Ask us for the exact build settings."),
        version,
    ), null)
    Text(com.handytools.app.I18n.t(if (open) "Hide the licence" else "Read the licence"), color = HandyColors.Accent, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = HandyTokens.Space16).clickable { open = !open })
    if (open) {
        val text = androidx.compose.runtime.remember { runCatching { ctx.assets.open("licenses/FFmpeg-LGPL-2.1.txt").bufferedReader().readText() }.getOrDefault("") }
        Text(text, style = MaterialTheme.typography.bodySmall, color = Handy.palette.textSecondary, modifier = Modifier.padding(bottom = HandyTokens.Space24))
    }
}



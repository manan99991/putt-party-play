package com.handytools.app.tools

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Shared helpers to hand a file or text to the Android share sheet. */
object Share {
    private fun uri(ctx: Context, file: File) =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)

    /** The address other pages and apps can open [file] at. */
    fun address(ctx: Context, file: File): android.net.Uri = uri(ctx, file)

    /**
     * What's handed over is a copy made at the tap, under the same name: the app that takes it reads it later, and Tenzy may have
     * added a row to the sheet, or cleared its working files, by then. A very big file is linked instead of copied, so a tap never
     * waits. Yesterday's copies are cleared.
     */
    fun steady(ctx: Context, file: File): File {
        val dir = File(ctx.cacheDir, "sent")
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.deleteRecursively() }
        if (file.path.startsWith(dir.path + File.separator)) return file
        val to = File(File(dir, System.nanoTime().toString()).also { it.mkdirs() }, file.name)
        return runCatching {
            if (file.length() > 30_000_000L) runCatching { android.system.Os.link(file.path, to.path) }.getOrElse { return file } else file.copyTo(to)
            to.takeIf { it.length() == file.length() } ?: file
        }.getOrDefault(file)
    }

    private var openedAt = 0L
    /** Opens the share sheet. A second tap while it's coming up doesn't stack another; if it can't open, that's said, never silence. */
    private fun open(ctx: Context, make: () -> Intent) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - openedAt < 700) return
        openedAt = now
        runCatching { ctx.startActivity(Intent.createChooser(make(), com.handytools.app.I18n.t("Share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
            openedAt = 0L
            android.util.Log.w("Share", "couldn't open the share sheet", it)
            android.widget.Toast.makeText(ctx, com.handytools.app.I18n.t("That couldn't be made ready to send. Free some space on your phone and try again."), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun file(ctx: Context, file: File, mime: String) {
        com.handytools.app.RatingAsk.keptSomething(ctx)
        open(ctx) {
            check(file.length() > 0) { "nothing in ${file.name}" }
            Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri(ctx, steady(ctx, file))).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun files(ctx: Context, files: List<File>, mime: String) {
        if (files.size == 1) { file(ctx, files[0], mime); return }
        com.handytools.app.RatingAsk.keptSomething(ctx)
        open(ctx) {
            Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { uri(ctx, steady(ctx, it)) }))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun text(ctx: Context, text: String) {
        open(ctx) { Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text) }
    }

    /**
     * Opens email, the SMS app or WhatsApp already filled in with the text and files, so sending is one tap.
     * Returns false when that app isn't there (no email app, WhatsApp not installed); the caller then falls back to
     * the normal share menu so the person is never stuck.
     */
    fun sendTo(ctx: Context, kind: String, recipients: List<String>, subject: String, text: String?, files: List<File>, mime: String): Boolean {
        val i = Intent(if (files.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).setType(if (files.isEmpty()) "text/plain" else mime)
        if (files.size > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { uri(ctx, steady(ctx, it)) }))
        else if (files.size == 1) i.putExtra(Intent.EXTRA_STREAM, uri(ctx, steady(ctx, files[0])))
        if (!text.isNullOrEmpty()) i.putExtra(Intent.EXTRA_TEXT, text)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        when (kind) {
            "mail" -> {
                i.putExtra(Intent.EXTRA_EMAIL, recipients.toTypedArray()).putExtra(Intent.EXTRA_SUBJECT, subject)
                i.selector = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:"))   // email apps only
            }
            "message" -> {
                val sms = android.provider.Telephony.Sms.getDefaultSmsPackage(ctx) ?: return false
                i.setPackage(sms).putExtra("address", recipients.joinToString(";"))
                if (!text.isNullOrEmpty()) i.putExtra("sms_body", text)
            }
            "whatsapp" -> {
                // Plain WhatsApp, or WhatsApp Business when that's the one installed; neither means the share menu.
                val pm = ctx.packageManager
                val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { p -> runCatching { pm.getPackageInfo(p, 0) }.isSuccess } ?: return false
                i.setPackage(pkg)
            }
            else -> return false
        }
        return try {
            ctx.startActivity(i)
            // No "did it arrive?" prompt after WhatsApp: the share just delivers (standing rule, 5 Dec).
            true
        } catch (_: Exception) { false }
    }
}

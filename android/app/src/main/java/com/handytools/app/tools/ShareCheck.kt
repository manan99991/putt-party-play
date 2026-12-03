package com.handytools.app.tools

import android.content.Context
import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.handytools.app.I18n

/**
 * WhatsApp never tells the sender whether a file arrived, so after a share to it Tenzy asks when the person comes
 * back — "Did it arrive?" — and "No" sends it again through the full share menu (any app, WhatsApp Business too),
 * the same check the iPhone does. [pending] holds the share; [asking] is true once the person is back in Tenzy.
 */
object ShareCheck {
    private var pending: Intent? = null
    private var left = false
    var asking by mutableStateOf(false)
        private set

    /** Remember a share that was just handed to WhatsApp. */
    fun started(sent: Intent) { pending = Intent(sent).apply { `package` = null; selector = null }; left = false; asking = false }

    fun onPause() { if (pending != null) left = true }
    fun onResume() { if (pending != null && left) { left = false; asking = true } }

    fun arrived() { pending = null; asking = false }

    /** Send it again through the normal share menu so the person can pick a different app or WhatsApp again. */
    fun again(ctx: Context) {
        val i = pending
        pending = null; asking = false
        if (i != null) runCatching {
            ctx.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
}

@Composable
fun ShareCheckDialog() {
    if (!ShareCheck.asking) return
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = { ShareCheck.arrived() },
        title = { Text(I18n.t("Did it arrive in WhatsApp?")) },
        text = { Text(I18n.t("WhatsApp doesn't tell Tenzy when a file was sent. If it isn't in the chat, send it again.")) },
        confirmButton = { TextButton(onClick = { ShareCheck.arrived() }) { Text(I18n.t("Yes, it arrived")) } },
        dismissButton = { TextButton(onClick = { ShareCheck.again(ctx) }) { Text(I18n.t("No, send again")) } },
    )
}

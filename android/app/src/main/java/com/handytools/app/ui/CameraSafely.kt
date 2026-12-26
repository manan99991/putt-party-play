package com.handytools.app.ui

import android.content.Context
import android.widget.Toast
import com.handytools.app.I18n

/** Starting the camera. On a phone where it's missing, busy or blocked, this says so instead of closing the app. */
fun cameraSafely(ctx: Context, start: () -> Unit) = Runnable {
    runCatching(start).onFailure {
        android.util.Log.w("Tenzy", "camera didn't start: ${it.javaClass.simpleName}")
        Toast.makeText(ctx, I18n.t("The camera couldn't start. Close other apps that use it and try again."), Toast.LENGTH_LONG).show()
    }
}

package com.handytools.app

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/** A photograph of the whole screen, small enough to keep, in the app's own files (the device workflow collects them). */
object Shots {
    fun save(name: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val b = inst.uiAutomation.takeScreenshot() ?: return
        val s = Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 720, 720 * b.height / b.width, true)
        File(File(inst.targetContext.filesDir, "shots").also { it.mkdirs() }, "$name.jpg").outputStream().use { s.compress(Bitmap.CompressFormat.JPEG, 84, it) }
    }
}

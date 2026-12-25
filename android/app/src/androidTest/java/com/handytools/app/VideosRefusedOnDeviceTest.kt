package com.handytools.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Cleaner when photos may be seen and videos may not. The workflow takes the permission away before Tenzy starts (doing it while it runs ends the app), on Android 14. */
@RunWith(AndroidJUnit4::class)
class VideosRefusedOnDeviceTest {
    @get:Rule val watch = object : org.junit.rules.TestWatcher() { override fun failed(e: Throwable?, d: org.junit.runner.Description) { runCatching { Shots.save("failed-" + d.methodName) } } }
    private val inst = InstrumentationRegistry.getInstrumentation(); private lateinit var h: Hands
    @Before fun up() { h = Hands() }
    @After fun down() { h.close() }
    private fun may(p: String) = ContextCompat.checkSelfPermission(h.ctx, p) == PackageManager.PERMISSION_GRANTED

    @Test fun itSaysVideosWerentCheckedAndHowToAllowThem() {
        assertEquals("photos yes, videos no", true to false, may(Manifest.permission.READ_MEDIA_IMAGES) to may(Manifest.permission.READ_MEDIA_VIDEO))
        h.open("cleanup"); Thread.sleep(3000); h.shot("refused-page"); assertFalse("still refused", may(Manifest.permission.READ_MEDIA_VIDEO))
        h.tap("Scan photos"); assertTrue(h.until(90, "Videos weren't checked")); assertFalse("never called checked", h.says("0 videos")); h.shot("refused-said")
        h.realSettings = true; h.tap("Open settings"); assertTrue("Android's page for Tenzy", h.ui.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.pkg("com.android.settings")), 15_000) == true); Thread.sleep(1500); h.shot("refused-settings"); assertTrue(h.says("Permissions")); h.ui.pressBack()
    }
}

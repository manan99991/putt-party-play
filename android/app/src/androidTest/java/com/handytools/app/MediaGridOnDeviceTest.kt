package com.handytools.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.ui.HandyTheme
import com.handytools.app.ui.MediaGrid
import com.handytools.app.ui.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * "When I slide my fingers on here, why are multiple files not selected?" (Manan, 26 Dec): Tenzy's own grid, one slide of a finger
 * across six photos picks all six, and sliding back unpicks. Pictures of each step are saved to look at.
 */
@RunWith(AndroidJUnit4::class)
class MediaGridOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String) {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "moments").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun count() = rule.onNodeWithTag("media-count").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()

    @Test fun slideAcrossSixPicksSix() {
        val items = (1..24).map { MediaItem(Uri.parse("content://tenzy.test/photo/$it"), video = it % 5 == 0, screenshot = false, bytes = it * 1000L, seconds = 7) }
        var used: List<Uri> = emptyList()
        rule.setContent { HandyTheme { MediaGrid(items, 20, photos = true, videos = true, modifier = Modifier.fillMaxSize()) { used = it } } }
        rule.waitForIdle(); shot("android-media-grid-open")
        val cells = rule.onAllNodesWithTag("media-cell").fetchSemanticsNodes().map { it.boundsInRoot }
        val grid = rule.onNodeWithTag("media-grid").fetchSemanticsNode().boundsInRoot
        // Reading order: first row 0..3, second row 4..7. From the first cell across, down to the second cell of the next row = six.
        val a = cells[0]; val b = cells[5]
        rule.onNodeWithTag("media-grid").performTouchInput {
            val start = Offset(a.left + a.width * 0.15f - grid.left, a.center.y - grid.top)
            down(start)
            moveTo(start + Offset(a.width * 0.6f, 0f))                     // sideways first: that's a pick, not a scroll
            moveTo(Offset(b.left + b.width * 0.85f - grid.left, b.center.y - grid.top))
            up()
        }
        rule.waitForIdle(); shot("android-media-grid-six-picked")
        assertEquals("one slide across six picked", "6", count())
        // Back over the last two unpicks them.
        val c = cells[4]
        rule.onNodeWithTag("media-grid").performTouchInput {
            val start = Offset(b.left + b.width * 0.85f - grid.left, b.center.y - grid.top)
            down(start); moveTo(start - Offset(b.width * 0.6f, 0f)); moveTo(Offset(c.left + c.width * 0.15f - grid.left, c.center.y - grid.top)); up()
        }
        rule.waitForIdle(); shot("android-media-grid-slide-back")
        assertEquals("sliding back unpicks", "4", count())
    }
}

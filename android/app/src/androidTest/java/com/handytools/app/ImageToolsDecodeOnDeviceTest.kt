package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 20 Dec (Manan: "support almost all image/video/other file types — a message like 'not supported' only for the very
 * rare"): the owner hit a standard PNG dead-ending with "can't decode". The File Viewer path was fixed first; this gate
 * proves the WHOLE class — every tool that turns a picked image Uri into a working bitmap actually produces REAL output
 * (a non-empty, non-recycled bitmap, or non-empty bytes), for PNG + JPG + WebP + HEIC + GIF, off a real content:// URI.
 * It asserts the OUTPUT of each tool's own decode entry point, not that a screen opened — a tool that silently returns
 * null here is a dead-end, and fails the build.
 *
 * Fixtures are tiny real images in androidTest assets/files (never anyone's own photos). The emulator (API 30
 * google_apis) decodes HEVC/HEIF, so HEIC is asserted like the rest.
 */
@RunWith(AndroidJUnit4::class)
class ImageToolsDecodeOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = inst.targetContext

    /** PNG, JPEG, WebP, HEIC and an animated GIF — the formats a user most commonly hands a tool. */
    private val formats = listOf("img.png", "img.jpg", "img.webp", "img.heic", "img.gif")

    private fun fixture(name: String): File {
        val dir = File(ctx.cacheDir, "imgfixtures").apply { mkdirs() }
        val f = File(dir, name)
        inst.context.assets.open("files/$name").use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    private fun content(name: String): Uri =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", fixture(name))

    private fun assertReal(tag: String, b: Bitmap?) {
        assertNotNull("$tag returned null — a valid image dead-ended", b)
        assertTrue("$tag produced an empty bitmap", b!!.width > 0 && b.height > 0)
        assertTrue("$tag bitmap was recycled before use", !b.isRecycled)
        android.util.Log.i("IMGDECODE", "IMGDECODE| $tag -> ${b.width}x${b.height}")
    }

    // ---- the shared decoder both entry points of SafeBitmap ----

    @Test fun safeBitmapDecodeProducesARealBitmapForEveryFormat() {
        for (n in formats) assertReal("SafeBitmap.decode $n", SafeBitmap.decode(ctx, content(n), 2000))
    }

    @Test fun safeBitmapDecodeBytesProducesARealBitmapForEveryFormat() {
        for (n in formats) assertReal("SafeBitmap.decodeBytes $n", SafeBitmap.decodeBytes(ctx, content(n), 2000))
    }

    // ---- the stragglers that used to call raw BitmapFactory.decodeStream ----

    @Test fun animateLoadsEveryFormatToARealBitmap() {
        for (n in formats) {
            val out = com.handytools.app.tools.animate.AnimateRender.load(ctx, listOf(content(n)), 1200)
            assertTrue("Animate dropped $n (empty list)", out.isNotEmpty())
            assertReal("AnimateRender.load $n", out[0])
        }
    }

    @Test fun captureImagesLoadsEveryFormatToARealBitmap() {
        for (n in formats) assertReal("CaptureImages.load $n", com.handytools.app.tools.power.CaptureImages.load(ctx, content(n), 1600))
    }

    @Test fun translateEngineLoadsEveryFormatToARealBitmap() {
        for (n in formats) assertReal("TranslateEngine.loadBitmap $n", com.handytools.app.tools.power.TranslateEngine.loadBitmap(ctx, content(n), 1600))
    }

    @Test fun mediaEngineLoadsEveryFormatToARealBitmap() {
        for (n in formats) assertReal("MediaEngine.loadImage $n", com.handytools.app.tools.power.MediaEngine.loadImage(ctx, content(n), 2560)?.bitmap)
    }

    @Test fun photoDaysDecodesEveryFormatToARealBitmap() {
        for (n in formats) assertReal("PhotoDays.small $n", com.handytools.app.tools.autoruns.PhotoDays.small(ctx, content(n), 512))
    }

    @Test fun audioTagsCoverFromPhotoProducesRealArtForEveryFormat() {
        for (n in formats) {
            val bytes = com.handytools.app.tools.audio.AudioNamer.coverFromPhoto(ctx, content(n))
            assertNotNull("AudioNamer.coverFromPhoto $n returned null — a valid cover image dead-ended", bytes)
            assertTrue("AudioNamer.coverFromPhoto $n produced empty bytes", bytes!!.isNotEmpty())
            // The bytes must be a real, decodable square JPEG — assert the OUTPUT, not just that we got something.
            assertReal("AudioNamer.coverFromPhoto(decoded) $n", BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        }
    }

    @Test fun findPhoneRendersALockScreenWithEveryFormat() {
        for (n in formats) {
            val photo = SafeBitmap.decode(ctx, content(n), 2000)
            assertReal("FindPhone photo decode $n", photo)
            val img = com.handytools.app.tools.findphone.LostScreen.render(
                "(555) 010-0000", "If found please call", photo, 360, 640, "If found, please call"
            )
            assertReal("LostScreen.render with $n", img)
        }
    }

    // ---- File Viewer's shared decode path (the first fix) — kept here so HEIC is covered too ----

    @Test fun fileViewerDecodesEveryFormatToARealBitmap() {
        for (n in formats) assertReal("FileViewer.decodeImageSmart $n", com.handytools.app.tools.power.FileViewer.decodeImageSmart(ctx, content(n)))
    }
}

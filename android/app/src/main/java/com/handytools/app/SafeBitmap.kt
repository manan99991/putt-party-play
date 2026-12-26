package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build

/**
 * One safe way to turn a picked image Uri into a Bitmap. Full-resolution camera photos are tens of
 * megapixels; decoding them raw is the single biggest crash source in the image tools (an
 * OutOfMemoryError, which ordinary `catch (Exception)` does NOT catch). This always downsamples to a
 * sane working size and swallows any decode failure — including OOM — by returning null, so a bad or
 * huge image degrades gracefully instead of taking down the app.
 *
 * It also fixes the "can't decode a perfectly valid PNG/JPG" dead-end: BitmapFactory.decodeStream
 * returns null for valid images on content-URI streams that don't support mark/reset. The byte-based
 * path here (decodeByteArray) is immune to that, and ImageDecoder is the HEIC-aware last resort. A
 * common image (PNG/JPG/WebP/HEIC/GIF) must never dead-end.
 *
 * Use [decode] in almost every case — it returns an upright, EXIF-oriented bitmap. Use [decodeBytes]
 * only when the caller applies its own (flip-aware) EXIF rotation afterwards, so it isn't rotated twice.
 */
object SafeBitmap {

    /** Decode [uri] downsampled so its longest edge is roughly [maxEdge]px, upright (EXIF-oriented). Null on any failure. */
    fun decode(ctx: Context, uri: Uri, maxEdge: Int = 2560): Bitmap? {
        // Preferred path on API 28+: ImageDecoder with a software allocator and a target size — it is
        // HEIC-aware, memory-friendly, and applies EXIF orientation itself.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val src = ImageDecoder.createSource(ctx.contentResolver, uri)
                return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    val w = info.size.width; val h = info.size.height
                    val longest = maxOf(w, h)
                    if (longest > maxEdge && longest > 0) {
                        val s = maxEdge.toFloat() / longest
                        decoder.setTargetSize((w * s).toInt().coerceAtLeast(1), (h * s).toInt().coerceAtLeast(1))
                    }
                }
            } catch (_: Throwable) { /* fall through to the BitmapFactory path */ }
        }
        // Fallback: robust byte-based BitmapFactory (immune to the mark/reset dead-end), then rotate to
        // match ImageDecoder's orientation. Final last resort: ImageDecoder on the same bytes.
        val b = decodeBytes(ctx, uri, maxEdge)
        if (b != null) return orientToExif(ctx, uri, b)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return try {
                val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
                // ImageDecoder already applies EXIF orientation, so no manual rotate here.
                runCatching {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))) { d, _, _ ->
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.isMutableRequired = true
                    }
                }.getOrNull()
            } catch (_: Throwable) { null } catch (_: OutOfMemoryError) { null }
        }
        return null
    }

    /**
     * Robust byte-based decode, downsampled so the longest edge is roughly [maxEdge]px, WITHOUT applying
     * EXIF orientation. For callers that apply their own (flip-aware) rotation afterwards so the image
     * isn't rotated twice. Immune to the decodeStream mark/reset dead-end. Null only when the bytes
     * aren't a decodable image, or on OOM.
     */
    fun decodeBytes(ctx: Context, uri: Uri, maxEdge: Int = 2560): Bitmap? {
        return try {
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / sample > maxEdge) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: tiff(bytes, maxEdge)   // 26 Dec: TIFF, which the phone's readers don't take
        } catch (_: Throwable) { null } catch (_: OutOfMemoryError) { null }
    }

    /** A TIFF read by Tenzy itself (TiffLite), as an Android picture. Null when it isn't one it can read. */
    fun tiff(bytes: ByteArray, maxEdge: Int): Bitmap? = if (!com.handytools.app.tools.power.TiffLite.isTiff(bytes)) null else
        com.handytools.app.tools.power.TiffLite.decode(bytes, maxEdge)?.let { p -> runCatching { Bitmap.createBitmap(p.argb, p.width, p.height, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true) }.getOrNull() }

    /**
     * BitmapFactory ignores EXIF orientation while ImageDecoder (the primary path) applies it. Rotate
     * the BitmapFactory result to match, so a fallback decode returns an upright bitmap too — otherwise
     * a portrait photo with an EXIF rotation tag would render sideways on older devices or whenever the
     * primary ImageDecoder path isn't taken. Flips (mirror) are rare; rotationDegrees covers 0/90/180/270.
     */
    private fun orientToExif(ctx: Context, uri: Uri, b: Bitmap): Bitmap {
        val deg = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use {
                androidx.exifinterface.media.ExifInterface(it).rotationDegrees
            } ?: 0
        }.getOrDefault(0)
        if (deg == 0) return b
        return try {
            val m = android.graphics.Matrix().apply { postRotate(deg.toFloat()) }
            Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
        } catch (_: Throwable) { b } catch (_: OutOfMemoryError) { b }
    }
}

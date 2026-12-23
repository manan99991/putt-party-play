package com.handytools.app

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.tools.cutout.Cutout
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The order the cut-out goes in, with stand-ins for Google's part: a download is waited for, people never wait, and each ending is told as it is. */
@RunWith(AndroidJUnit4::class)
class CutoutOnDeviceTest {
    private val pic = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
    private class Fake(var here: Boolean, val arrives: Boolean = true, val somebody: Bitmap? = null, val subject: () -> Bitmap?) : Cutout.Parts {
        var early = false; var asked = 0; var fetched = 0
        override suspend fun here() = here
        override suspend fun fetch(progress: (Float) -> Unit): Boolean { fetched++; for (i in 1..4) { delay(20); progress(i / 4f) }; here = arrives; return arrives }
        override suspend fun subject(photo: Bitmap): Bitmap? { asked++; if (!here) early = true; return subject() }
        var crude: Bitmap? = null; override suspend fun rough(photo: Bitmap): Bitmap? = crude
        override suspend fun person(photo: Bitmap): Bitmap? = somebody
    }
    private fun run(f: Fake, p: (Float) -> Unit = {}) = runBlocking { Cutout.run(f, pic, p) }

    @Test fun aCatWaitsForTheDownloadAndIsThenCutOut() { val seen = ArrayList<Float>(); val f = Fake(here = false) { pic }; assertEquals(Cutout.Result.Cut(pic), run(f) { seen += it }); assertFalse("never tried before it had arrived", f.early); assertEquals(listOf(.25f, .5f, .75f, 1f), seen) }
    @Test fun aPersonDoesNotWait() { val f = Fake(here = false, somebody = pic) { null }; assertEquals(Cutout.Result.Cut(pic, shipped = true), run(f)); assertEquals(0, f.asked) }
    @Test fun noDownloadIsSaidSo() = assertEquals(Cutout.Result.NotDownloaded, run(Fake(here = false, arrives = false) { pic }))
    @Test fun withoutTheDownloadAPetIsRough() = assertEquals(Cutout.Result.Cut(pic, shipped = true, rough = true), run(Fake(here = false, arrives = false) { null }.also { it.crude = pic }))
    @Test fun crumbsGo() { val m = floatArrayOf(.9f, .9f, 0f, .8f,  .9f, .9f, 0f, 0f,  0f, 0f, 0f, .9f); Cutout.biggest(m, 4); assertEquals(listOf(.9f, .9f, 0f, 0f, .9f, .9f, 0f, 0f, 0f, 0f, 0f, 0f), m.toList()) }
    @Test fun nothingThereIsSaidSo() = assertEquals(Cutout.Result.Nothing, run(Fake(here = true) { null }))
    @Test fun aFaultIsNotNothing() = assertEquals(Cutout.Result.Failed, run(Fake(here = true) { error("stopped") }))
    @Test fun aFaultIsTriedAgain() { var n = 0; assertEquals(Cutout.Result.Cut(pic), run(Fake(here = true) { if (n++ == 0) error("stopped") else pic })) }
    @Test fun eachEndingHasItsOwnWords() { val said = listOf(Cutout.Result.Nothing, Cutout.Result.NotDownloaded, Cutout.Result.Failed).map { Cutout.message(it) }; assertEquals(3, said.toSet().size); assertTrue(said.none { it.isNullOrBlank() }) }
}

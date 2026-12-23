package com.handytools.app.tools.cutout

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One way to lift someone or something off its background, for every tool that needs it (the iPhone has its own subject lift).
 *
 * Google's cut-out does people, pets and things, but its model is a download, made once by Play services. Asking for it only
 * means "asked": before this was written the tools took that for "here", ran at once, got nothing back and said there was
 * nobody in the photo. So the download is followed to its end, with its progress, and three endings are told apart: nothing
 * to cut out, not downloaded yet, and it went wrong. People don't wait for it: the person finder that ships inside Tenzy
 * cuts them out, and the download carries on for next time.
 */
object Cutout {
    sealed class Result {
        /** [shipped] when Tenzy's own person finder made it, not Google's cut-out. */
        data class Cut(val bitmap: Bitmap, val shipped: Boolean = false, /** Not a person and no download: the best the phone could do. */ val rough: Boolean = false) : Result()
        object Nothing : Result()
        object NotDownloaded : Result()
        object Failed : Result()
    }

    const val NOTHING = "Couldn't find a person, pet or thing to cut out. Try a photo where it stands clear of the background."
    const val NOT_DOWNLOADED = "Cutting out pets and things needs a one-time download from Google that hasn't finished. People work without it. Connect to the internet and try again."
    const val ROUGH = "Cut out without Google's download, so the edge may be a little rough."
    const val FAILED = "Cutting out stopped halfway. Try again."
    fun message(r: Result): String? = when (r) { is Result.Cut -> null; Result.Nothing -> NOTHING; Result.NotDownloaded -> NOT_DOWNLOADED; Result.Failed -> FAILED }

    /** The parts that need Google or a photo, apart so the order they're used in can be tested without either. */
    interface Parts {
        suspend fun here(): Boolean
        /** Fetches it and waits until it is really on the phone. */
        suspend fun fetch(progress: (Float) -> Unit): Boolean
        suspend fun subject(photo: Bitmap): Bitmap?
        suspend fun person(photo: Bitmap): Bitmap?
        /** Whatever stands out, when it's nobody and there is no download. */
        suspend fun rough(photo: Bitmap): Bitmap? = null
    }

    /** [whole]: left where it stood, in a picture as big as [photo], for putting something else behind it. Otherwise cut close round it. */
    suspend fun of(ctx: Context, photo: Bitmap, whole: Boolean = false, progress: (Float) -> Unit = {}): Result = run(parts(ctx, whole), photo, progress).also { android.util.Log.i("NEWWORK", "NEWWORK|cutout|" + if (it is Result.Cut) "cut out by ${if (it.shipped) "Tenzy's person finder" else "Google"}" else it.javaClass.simpleName) }
    internal fun google(ctx: Context): Parts = Google(ctx.applicationContext)
    /** A stand-in for Google's part, for the tests. */
    internal var stand: Parts? = null
    private fun parts(ctx: Context, whole: Boolean = false): Parts = stand ?: if (whole) Google(ctx.applicationContext, whole = true) else google(ctx)

    /** What can be shown without waiting: Google's when it's here, else a person by Tenzy's own finder, else whatever stands out, roughly.
     *  Null when there is nothing to show until the download comes. */
    suspend fun first(ctx: Context, photo: Bitmap, whole: Boolean = false): Result? {
        val p = parts(ctx, whole)
        if (quiet { p.here() } == true) return run(p, photo)
        quiet { p.person(photo) }?.let { later.launch { quiet { p.fetch {} } }; return Result.Cut(it, shipped = true) }
        return quiet { p.rough(photo) }?.let { Result.Cut(it, shipped = true, rough = true) }
    }
    /** Told by [now] when what it gave can be bettered once the download is here. Put it in the coroutine's context, then [wait] and run again. */
    class Roughly : kotlin.coroutines.AbstractCoroutineContextElement(Roughly) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<Roughly>
        @Volatile var yes = false
    }

    /** For a step in the middle of a job: the best there is this moment, never waiting for the download. */
    suspend fun now(ctx: Context, photo: Bitmap, whole: Boolean = false): Result {
        val r = first(ctx, photo, whole)
        if (r == null || (r as? Result.Cut)?.rough == true) {
            val told = kotlin.coroutines.coroutineContext[Roughly]
            if (told != null) told.yes = true else later.launch { quiet { parts(ctx).fetch {} } }
        }
        return r ?: Result.NotDownloaded
    }

    /** Follows the download to its end, with [CutoutComing] telling how far it is. Android keeps Tenzy awake for it when the person leaves. */
    suspend fun wait(ctx: Context): Boolean {
        CutoutComing.start(); val end = System.currentTimeMillis() + patience
        return try { com.handytools.app.tools.KeepGoing.during(ctx.applicationContext) {
            // Nobody is held up by this, so it isn't given up after the first silence: on a phone with the Play Store the first 75 seconds went
            // unanswered, and asked again the 20 MB were there in 21.
            var came = quiet { parts(ctx).fetch { CutoutComing.at(it) } } == true
            var rest = 10_000L
            while (!came && System.currentTimeMillis() < end) { delay(rest); rest = minOf(rest * 2, 60_000L); came = quiet { parts(ctx).fetch { CutoutComing.at(it) } } == true }
            came
        } } finally { CutoutComing.stop() }
    }
    /** How long it keeps asking. */
    internal var patience = 300_000L

    private val later = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    internal suspend fun run(parts: Parts, photo: Bitmap, progress: (Float) -> Unit = {}): Result {
        suspend fun person() = quiet { parts.person(photo) }
        if (quiet { parts.here() } != true) {
            person()?.let { later.launch { quiet { parts.fetch {} } }; return Result.Cut(it, shipped = true) }
            if (quiet { parts.fetch(progress) } != true) return quiet { parts.rough(photo) }?.let { Result.Cut(it, shipped = true, rough = true) } ?: Result.NotDownloaded
        }
        var went = false
        repeat(2) {
            try { val b = parts.subject(photo); went = true; if (b != null) return Result.Cut(b) else return@repeat }
            catch (e: CancellationException) { throw e } catch (_: Throwable) { }
        }
        person()?.let { return Result.Cut(it, shipped = true) }
        return if (went) Result.Nothing else Result.Failed
    }

    private suspend fun <T> quiet(work: suspend () -> T): T? = try { work() } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }

    /** The see-through edge gone; null for a speck (that isn't a subject). */
    fun trim(b: Bitmap): Bitmap? {
        val w = b.width; val h = b.height; val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 12) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        return if (x1 - x0 < 12 || y1 - y0 < 12) null else Bitmap.createBitmap(b, x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    private class Google(private val ctx: Context, private val whole: Boolean = false) : Parts {
        private fun cut(b: Bitmap): Bitmap? = trim(b)?.let { if (whole) b else it }

        private fun client() = SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())

        override suspend fun here(): Boolean = client().let { seg ->
            try { withTimeoutOrNull(8_000) { ModuleInstall.getClient(ctx).areModulesAvailable(seg).await().areModulesAvailable() } ?: false } finally { runCatching { seg.close() } }
        }

        override suspend fun fetch(progress: (Float) -> Unit): Boolean {
            val seg = client(); val modules = ModuleInstall.getClient(ctx)
            var end = CompletableDeferred<Boolean>(); var moved = System.currentTimeMillis()
            val watch = InstallStatusListener { u ->
                u.progressInfo?.let { if (it.totalBytesToDownload > 0) { moved = System.currentTimeMillis(); progress((it.bytesDownloaded.toFloat() / it.totalBytesToDownload).coerceIn(0f, 1f)) } }
                android.util.Log.i("NEWWORK", "NEWWORK|cutout|state ${u.installState}, error ${u.errorCode}, ${u.progressInfo?.bytesDownloaded} of ${u.progressInfo?.totalBytesToDownload}")
                when (u.installState) {
                    InstallState.STATE_COMPLETED -> end.complete(true)
                    InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> end.complete(false)
                }
            }
            return try {
                // The first request often goes unheard while Play services wakes up or updates itself: on a phone with the Play Store it
                // sat for 50 seconds, and asked again the 20 MB were there in two. So it is asked again after every 15 quiet seconds.
                var word = true
                for (turn in 1..4) {
                    val asked = try { withTimeoutOrNull(15_000) { modules.installModules(ModuleInstallRequest.newBuilder().addApi(seg).setListener(watch).build()).await() } }
                        catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.i("NEWWORK", "NEWWORK|cutout|no answer: ${e.message?.take(90)}"); delay(5_000); null }
                    if (asked?.areModulesAlreadyInstalled() == true) return true
                    if (word) { progress(0f); word = false }
                    moved = System.currentTimeMillis()
                    // As long as it moves it may take its time.
                    while (System.currentTimeMillis() - moved < 15_000) withTimeoutOrNull(1_000) { end.await() }?.let { if (it) return true else { end = CompletableDeferred(); delay(3_000L shl turn); moved = 0 } }          // it said no: asked again after 6, 12, 24 seconds, not at once
                    if (quiet { here() } == true) return true
                    runCatching { modules.unregisterListener(watch) }
                }
                false
            } finally { runCatching { modules.unregisterListener(watch) }; runCatching { seg.close() } }
        }

        override suspend fun subject(photo: Bitmap): Bitmap? = client().let { seg ->
            try { seg.process(InputImage.fromBitmap(photo, 0)).await().foregroundBitmap?.let { b -> withContext(Dispatchers.Default) { cut(b) } } } finally { runCatching { seg.close() } }
        }

        /**
         * The person finder inside the app. It takes a cat's face for a person and then keeps the whole picture, so it is only
         * believed where a real face is found on what it kept.
         */
        override suspend fun person(photo: Bitmap): Bitmap? = find(photo, onlyPeople = true)
        override suspend fun rough(photo: Bitmap): Bitmap? = find(photo, onlyPeople = false)
        private suspend fun find(photo: Bitmap, onlyPeople: Boolean): Bitmap? = Segmentation.getClient(SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build()).let { seg ->
            try {
                val m = seg.process(InputImage.fromBitmap(photo, 0)).await()
                withContext(Dispatchers.Default) {
                    val conf = m.buffer.also { it.rewind() }.asFloatBuffer(); val mw = m.width; val mh = m.height
                    val sure = FloatArray(mw * mh).also { conf.get(it) }
                    if (!onlyPeople) { biggest(sure, mw); if (sure.count { it > 0.5f }.let { it < sure.size * 0.05 || it > sure.size * 0.85 }) return@withContext null }
                    else if (!somebody(sure)) return@withContext null
                    if (onlyPeople) { val faces = com.handytools.app.tools.power.ScrubberEngine.detectFaces(photo)
                    if (faces.none { f -> f.width() > photo.width * 0.03 && sure[(f.centerY() * mh / photo.height).coerceIn(0, mh - 1) * mw + (f.centerX() * mw / photo.width).coerceIn(0, mw - 1)] > 0.6f }) return@withContext null }
                    val w = photo.width; val h = photo.height; val px = IntArray(w * h); photo.getPixels(px, 0, w, 0, 0, w, h)
                    for (y in 0 until h) { val my = y * mh / h * mw; for (x in 0 until w) { val i = y * w + x; px[i] = (edge(sure[my + x * mw / w]) shl 24) or (px[i] and 0xFFFFFF) } }
                    cut(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888))
                }
            } finally { runCatching { seg.close() } }
        }
    }

    /** Is there a person in it: a good part of the picture is surely one, and what's surely one isn't most of what's only maybe one. */
    internal fun somebody(sure: FloatArray): Boolean {
        if (sure.isEmpty()) return false
        val yes = sure.count { it > 0.9f }; val maybe = sure.count { it > 0.3f }
        return yes >= sure.size * 0.03 && yes >= maybe * 0.6 && yes < sure.size * 0.97
    }

    /** Keeps the largest piece that hangs together; crumbs of background go. */
    internal fun biggest(sure: FloatArray, w: Int) {
        val h = sure.size / w; val of = IntArray(sure.size); var id = 0; var best = 0; var most = 0; val todo = IntArray(sure.size)
        for (s in sure.indices) if (of[s] == 0 && sure[s] > 0.5f) {
            id++; var n = 0; var top = 0; todo[top++] = s; of[s] = id
            while (top > 0) { val i = todo[--top]; n++; val x = i % w; val y = i / w
                if (x > 0 && of[i - 1] == 0 && sure[i - 1] > 0.5f) { of[i - 1] = id; todo[top++] = i - 1 }
                if (x < w - 1 && of[i + 1] == 0 && sure[i + 1] > 0.5f) { of[i + 1] = id; todo[top++] = i + 1 }
                if (y > 0 && of[i - w] == 0 && sure[i - w] > 0.5f) { of[i - w] = id; todo[top++] = i - w }
                if (y < h - 1 && of[i + w] == 0 && sure[i + w] > 0.5f) { of[i + w] = id; todo[top++] = i + w } }
            if (n > most) { most = n; best = id }
        }
        for (i in sure.indices) if (of[i] != best) sure[i] = 0f
    }

    /** How solid a spot is for how sure the finder is: clear of the background, with a soft edge. */
    internal fun edge(sure: Float): Int = (((sure - 0.45f) / 0.35f).coerceIn(0f, 1f) * 255f).toInt()
}

package com.handytools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.animate.AnimatePlan
import com.handytools.app.tools.animate.AnimateRender
import com.handytools.app.tools.builder.Chain
import com.handytools.app.tools.builder.ChainRunner
import com.handytools.app.tools.builder.ChainTemplates
import com.handytools.app.tools.builder.Outcome
import com.handytools.app.tools.builder.Payload
import com.handytools.app.tools.builder.TextTidy
import com.handytools.app.tools.studio.CelebrateThemes
import com.handytools.app.tools.studio.CelebrateVideo
import com.handytools.app.tools.studio.Reels
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.sin

/**
 * Build your own's Android parity, made for real on an emulator with made-up pictures, clips and sounds (never a
 * real photo): Celebrate's decorated video and the ready-made tools ported from the iPhone. Each test checks the
 * OUTPUT a person gets, not just that something ran.
 */
@RunWith(AndroidJUnit4::class)
class BuilderParityOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("BPARITY", "BPARITY|$s")
    private val shots: File get() = File(ctx.filesDir, "celebrate").also { it.mkdirs() }
    private fun save(b: Bitmap, name: String) = File(shots, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    /** A made-up, busy picture: stripes and a disc. */
    private fun picture(hue: Float, w: Int = 720, h: Int = 1280): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val n = 16
        for (i in 0 until n) { p.color = Color.HSVToColor(floatArrayOf((hue + i * 22f) % 360f, 0.55f, 0.55f)); c.drawRect(0f, i * h / n.toFloat(), w.toFloat(), (i + 1) * h / n.toFloat(), p) }
        p.color = Color.rgb(120, 110, 100); c.drawCircle(w / 2f, h * 0.45f, w * 0.2f, p)
        return b
    }
    private fun pictureUri(hue: Float): Uri {
        val f = File(ctx.cacheDir, "bp-picture-${System.nanoTime()}.png")
        f.outputStream().use { picture(hue).compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }

    /** A made-up clip with sound: two still pictures made into a short reel with Tenzy's own music. */
    private fun clipWithSound(): File = runBlocking {
        val clips = listOf(Uri.fromFile(Reels.photoClip(ctx, pictureUri(10f))!!), Uri.fromFile(Reels.photoClip(ctx, pictureUri(190f))!!))
        Reels.make(ctx, clips, "party", 6.0) ?: throw AssertionError("the test clip couldn't be made")
    }

    private data class Info(val w: Int, val h: Int, val seconds: Double)
    private fun info(f: File): Info = MediaMetadataRetriever().run {
        setDataSource(f.absolutePath)
        val w = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
        val h = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
        val rot = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val d = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() / 1000.0
        release()
        if (rot % 180 != 0) Info(h, w, d) else Info(w, h, d)
    }
    private fun hasSound(f: File): Boolean {
        val x = MediaExtractor(); x.setDataSource(f.absolutePath)
        val yes = (0 until x.trackCount).any { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        x.release(); return yes
    }
    private fun frame(f: File, t: Double): Bitmap = MediaMetadataRetriever().run {
        setDataSource(f.absolutePath)
        val b = getFrameAtTime((t * 1e6).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)!!
        release(); Bitmap.createScaledBitmap(b, 270, 480, true)
    }
    /** How different two same-sized pictures are in a band (0…1 down the picture): mean channel difference, 0…255. */
    private fun diff(a: Bitmap, b: Bitmap, top: Float = 0f, bottom: Float = 1f): Double {
        var sum = 0.0; var n = 0
        for (y in (a.height * top).toInt() until (a.height * bottom).toInt() step 2) for (x in 0 until a.width step 2) {
            val p = a.getPixel(x, y); val q = b.getPixel(x, y)
            sum += (abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q))) / 3.0; n++
        }
        return sum / n
    }
    private fun count(b: Bitmap, top: Float, bottom: Float, test: (Int, Int, Int) -> Boolean): Int {
        var n = 0
        for (y in (b.height * top).toInt() until (b.height * bottom).toInt()) for (x in 0 until b.width) { val c = b.getPixel(x, y); if (test(Color.red(c), Color.green(c), Color.blue(c))) n++ }
        return n
    }

    @Test fun aChristmasVideoKeepsItsSizeLengthAndSoundAndIsDecorated() {
        val src = clipWithSound()
        val before = info(src)
        val theme = CelebrateThemes.theme("christmas")!!
        var lastProgress = 0.0
        val out = runBlocking {
            CelebrateVideo.make(ctx, Uri.fromFile(src), theme, 1.0, CelebrateVideo.Caption("Merry Christmas")) { p -> lastProgress = p }
        } ?: throw AssertionError("the decorated video wasn't made")
        val after = info(out)
        assertEquals("same width", before.w, after.w); assertEquals("same height", before.h, after.h)
        assertEquals("same length", before.seconds, after.seconds, 0.4)
        assertTrue("the sound was lost", hasSound(out))
        assertTrue("progress never moved ($lastProgress)", lastProgress > 0.3)
        val a = frame(src, 2.0); val b = frame(out, 2.0)
        save(b, "christmas-2s.png"); save(frame(out, 4.5), "christmas-4.5s.png")
        // Fairy lights across the top and the greeting under them; the whole frame carries glow, bokeh and snow.
        val topDiff = diff(a, b, 0f, 0.25f); val allDiff = diff(a, b)
        // The words are white with a dark edge: many more near-white pixels near the top than in the clip.
        val white = { r: Int, g: Int, bl: Int -> r > 225 && g > 225 && bl > 225 }
        val whiteBefore = count(a, 0.05f, 0.3f, white); val whiteAfter = count(b, 0.05f, 0.3f, white)
        log("christmas ${after.w}x${after.h} ${after.seconds}s top=$topDiff all=$allDiff white $whiteBefore→$whiteAfter")
        assertTrue("the top isn't decorated (diff $topDiff)", topDiff > 12)
        assertTrue("the frame isn't decorated (diff $allDiff)", allDiff > 4)
        assertTrue("no greeting at the top (white $whiteBefore → $whiteAfter)", whiteAfter > whiteBefore + 300)
    }

    @Test fun theBuilderStepDecoratesForDiwaliWithLampsAlongTheBottom() {
        val src = clipWithSound()
        val tool = ChainTemplates.all.first { it.id == "video-celebrate" }
        val diwali = tool.copy(steps = tool.steps.map { it.copy(settings = it.settings + ("theme" to "diwali")) })
        val r = runBlocking { ChainRunner.run(diwali, Payload.Clip(Uri.fromFile(src))) }
        assertTrue("the step stopped: ${(r as? Outcome.Stopped)?.why}", r is Outcome.Done)
        val out = File(((r as Outcome.Done).value as Payload.Clip).uri.path!!)
        assertTrue(hasSound(out))
        val a = frame(src, 1.5); val b = frame(out, 1.5)
        save(b, "diwali-step-1.5s.png")
        val warm = { r0: Int, g: Int, bl: Int -> r0 > 200 && g in 90..215 && bl < 140 }
        val lampsBefore = count(a, 0.85f, 1f, warm); val lampsAfter = count(b, 0.85f, 1f, warm)
        log("diwali step lamps $lampsBefore→$lampsAfter")
        assertTrue("no warm lamps along the bottom ($lampsBefore → $lampsAfter)", lampsAfter > lampsBefore + 200)
        // "Happy Diwali" sits at the top (no face in a made-up clip): bright letters there.
        val bright = { r0: Int, g: Int, bl: Int -> r0 > 225 && g > 225 && bl > 225 }
        assertTrue("no greeting", count(b, 0.05f, 0.3f, bright) > count(a, 0.05f, 0.3f, bright) + 200)
    }

    @Test fun everyCelebrationDrawsItsDecorations() {
        val base = Bitmap.createBitmap(270, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(70, 70, 80)) }
        val sheet = Bitmap.createBitmap(270 * 9, 480 * 6, Bitmap.Config.ARGB_8888)
        val sc = Canvas(sheet)
        CelebrateThemes.themes.forEachIndexed { i, t ->
            // Two moments, so a theme whose decorations come and go (fireworks, the sleigh) shows something at one of them.
            val one = CelebrateVideo.still(base, t, 1.7, null); val two = CelebrateVideo.still(base, t, 3.1, null)
            val d = maxOf(diff(base, one), diff(base, two))
            log("theme ${t.id} diff=${"%.1f".format(d)}")
            assertTrue("${t.id} drew nothing (diff $d)", d > 1.5)
            sc.drawBitmap(one, (i % 9) * 270f, (i / 9) * 480f, null)
        }
        save(Bitmap.createScaledBitmap(sheet, sheet.width / 2, sheet.height / 2, true), "all-celebrations.png")
        // A typed celebration nobody listed still gets its own look, with the emoji from its words.
        val custom = CelebrateThemes.resolve("Go team 🏏 cricket night")
        assertTrue(diff(base, CelebrateVideo.still(base, custom, 2.0, CelebrateVideo.Caption(custom.greeting))) > 3)
    }

    @Test fun theWordsAreDrawnReadablyInEveryFont() {
        for ((id, _) in CelebrateVideo.fonts) {
            val img = CelebrateVideo.captionImage(CelebrateVideo.Caption("Happy Birthday Sam", font = id), 1080)
            assertNotNull(id, img); img!!
            assertTrue("$id is ${img.width} wide", img.width in 300..1080 + 200)
            // Transparent round the letters, solid in them.
            assertEquals(0, Color.alpha(img.getPixel(1, 1)))
        }
        // Long words wrap inside the frame instead of running off it.
        val long = CelebrateVideo.captionImage(CelebrateVideo.Caption("Congratulations on your graduation, we are so proud of you"), 720)!!
        assertTrue("${long.width}", long.width <= 720 + 2 * (720 * 0.085f * 0.6f).toInt() + 2)
        assertTrue("it should wrap onto more lines (${long.height})", long.height > 720 * 0.085f * 2.2f)
    }

    @Test fun photosBecomeAFlipbook() {
        val photos = listOf(picture(0f, 600, 800), picture(120f, 600, 800), picture(240f, 600, 800))
        val s = AnimatePlan.settingsFor(photos.map { it.width to it.height }, AnimatePlan.Style.FLIPBOOK)
        assertEquals("portrait", s.format.id)
        val out = AnimateRender.render(photos, s, File(ctx.cacheDir, "animate")) ?: throw AssertionError("the flipbook wasn't made")
        val i = info(out)
        log("flipbook ${i.w}x${i.h} ${i.seconds}s")
        assertEquals(s.format.width, i.w); assertEquals(s.format.height, i.h)
        assertTrue("too short (${i.seconds})", i.seconds > 1.0)
        assertTrue(ChainTemplates.all.first { it.id == "photos-flipbook" }.flipbook)
    }

    // ---- The ready-made tools ported from the iPhone, run on made-up input.

    private fun run(id: String, input: Payload): Payload {
        val r = runBlocking { ChainRunner.run(ChainTemplates.all.first { it.id == id }, input) }
        if (r is Outcome.Stopped) throw AssertionError("$id stopped: ${r.why}")
        return (r as Outcome.Done).value
    }
    private fun page(lines: List<String>, w: Int = 1200, size: Float = 54f): Bitmap {
        val b = Bitmap.createBitmap(w, 140 + lines.size * (size * 1.5f).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = size }
        lines.forEachIndexed { i, l -> c.drawText(l, 50f, 100f + i * size * 1.5f, p) }
        return b
    }

    @Test fun copyTheWordsFromAPhoto() {
        val out = run("photo-words", Payload.Pic(page(listOf("Gate B12 closes at 7:40", "Bring your boarding pass")))) as Payload.Words
        log("photo-words: ${out.text.replace("\n", " / ")}")
        assertTrue(out.text, out.text.contains("Gate B12") && out.text.contains("boarding pass"))
    }

    @Test fun aChatScreenshotIsCheckedForScams() {
        val chat = page(listOf("URGENT: your bank account is suspended.", "Verify now or lose access today:", "http://secure-bank-verify.example-login.top/x", "Send the code we texted you."))
        val out = run("chat-scam", Payload.Pic(chat)) as Payload.Words
        log("chat-scam: ${out.text.lines().first()}")
        assertTrue(out.text, out.text.startsWith("Likely a scam") || out.text.startsWith("Suspicious"))
        assertTrue(out.text, out.text.lines().size >= 2)
    }

    @Test fun whiteboardTasksAreListedForEmail() {
        val board = page(listOf("Sam to send the report by Friday.", "Ana will book the room for Monday.", "Lunch was great."))
        val c = ChainTemplates.all.first { it.id == "whiteboard-email" }
        assertEquals("mail", c.finish?.kind)
        val out = run("whiteboard-email", Payload.Pic(board)) as Payload.Words
        log("whiteboard-email: ${out.text.replace("\n", " / ")}")
        assertTrue(out.text, out.text.lines().any { it.contains("send the report") } && out.text.lines().any { it.contains("book the room") })
        assertTrue("not a task", out.text.lines().none { it.contains("Lunch") })
    }

    @Test fun anIdIsWatermarkedAndShrunkUnderHalfAMegabyte() {
        val id = picture(30f, 2400, 1500)
        val out = run("id-portal", Payload.Pic(id)) as Payload.Doc
        log("id-portal ${out.bytes.size} bytes ${out.ext}")
        assertTrue("${out.bytes.size} bytes", out.bytes.size <= 512 * 1024)
        assertEquals("jpg", out.ext)
        val pic = android.graphics.BitmapFactory.decodeByteArray(out.bytes, 0, out.bytes.size)
        // The watermark is burned in: the picture is no longer just the stripes.
        val small = Bitmap.createScaledBitmap(pic, 480, 300, true); val plain = Bitmap.createScaledBitmap(id, 480, 300, true)
        assertTrue("no watermark", diff(plain, small) > 3)
    }

    @Test fun aScannedPageBecomesAPdfUnderOneMegabyte() {
        val out = run("doc-portal", Payload.Pic(picture(200f, 2480, 3508))) as Payload.Doc
        log("doc-portal ${out.bytes.size} bytes")
        assertEquals("pdf", out.ext)
        assertTrue(String(out.bytes.copyOfRange(0, 5)) == "%PDF-")
        assertTrue("${out.bytes.size} bytes", out.bytes.size <= 1_048_576)
    }

    @Test fun anEmailSignatureBecomesAContact() {
        val sig = "Priya  Shah\nDesign Lead,  Studio Nine\n\n+1 415 555 0134\npriya@studio.example\nSent from my phone"
        val out = run("signature-contact", Payload.Words(sig)) as Payload.Doc
        val v = String(out.bytes)
        log("signature-contact: ${v.replace("\r\n", " / ").replace("\n", " / ")}")
        assertEquals("vcf", out.ext)
        assertTrue(v, v.contains("FN:Priya Shah") && v.contains("415") && v.contains("priya@studio.example"))
        // The title and company are split from "Design Lead, Studio Nine", and the sign-off is never the company.
        assertTrue(v, v.contains("ORG:Studio Nine") && v.contains("TITLE:Design Lead") && !v.contains("Sent from"))
    }

    @Test fun aPdfIsSummedUpInFiveSentences() {
        val doc = android.graphics.pdf.PdfDocument()
        val pg = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(612, 792, 1).create())
        val p = Paint().apply { textSize = 11f; color = Color.BLACK }
        val text = (1..12).map { "Point $it of the plan is that the team ships feature $it on time and checks it twice." }
        text.forEachIndexed { i, l -> pg.canvas.drawText(l, 40f, 60f + i * 18f, p) }
        doc.finishPage(pg)
        val bytes = java.io.ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
        val out = run("pdf-summary", Payload.Doc(bytes, "pdf")) as Payload.Words
        log("pdf-summary: ${out.text.take(200)}")
        val sentences = out.text.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        assertTrue("${sentences.size} sentences: ${out.text}", sentences.size in 1..5)
        assertTrue(out.text.contains("Point"))
    }

    @Test fun theFirstMinuteOfAVideoIsReadyToEmail() {
        val src = clipWithSound()
        val c = ChainTemplates.all.first { it.id == "video-minute-email" }
        assertEquals("mail", c.finish?.kind)
        val out = run("video-minute-email", Payload.Clip(Uri.fromFile(src))) as Payload.Clip
        val f = File(out.uri.path!!)
        log("video-minute-email ${f.length()} bytes ${info(f).seconds}s")
        assertTrue(f.length() in 1..25L * 1_048_576)
        assertTrue(info(f).seconds <= 60.5)
    }

    /** A made-up voice: a buzzy 140 Hz tone that rises and falls like speech, 1.6 s, as a .wav. */
    private fun voice(): ByteArray {
        val rate = 16000; val n = (rate * 1.6).toInt()
        val pcm = java.nio.ByteBuffer.allocate(n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val f0 = 140 + 30 * sin(2 * PI * 1.3 * t)
            var v = 0.0
            for (k in 1..6) v += sin(2 * PI * f0 * k * t) / k
            val env = 0.5 + 0.5 * sin(2 * PI * 3.0 * t)
            pcm.putShort((v * env * 6000).toInt().coerceIn(-32000, 32000).toShort())
        }
        return TextTidy.wavHeader(rate, 1, n * 2) + pcm.array()
    }

    @Test fun everyVoiceReadyMadeChangesTheVoice() {
        val src = voice()
        for (v in listOf("alien", "announcer", "autotune", "cave", "ghost", "giant", "helium", "monster", "radio", "robot", "walkie", "whisper")) {
            val out = run("voice-$v", Payload.Doc(src, "wav")) as Payload.Doc
            assertEquals(v, "wav", out.ext)
            assertEquals(v, "RIFF", String(out.bytes.copyOfRange(0, 4)))
            assertTrue("$v made almost nothing (${out.bytes.size})", out.bytes.size > 20_000)
            assertTrue("$v is the same as what went in", !out.bytes.contentEquals(src))
            log("voice-$v ${out.bytes.size} bytes")
        }
    }

    @Test fun everyNewReadyMadeToolIsOfferedForWhatItStartsWith() {
        val ids = listOf("photos-flipbook", "video-celebrate", "voice-helium", "voice-giant", "voice-robot", "voice-alien", "voice-monster", "voice-walkie",
            "voice-cave", "voice-ghost", "voice-autotune", "voice-announcer", "voice-radio", "voice-whisper", "photo-sell", "letter-listen", "lecture-summary",
            "meeting-email", "voice-spanish", "form-portal", "doc-portal", "id-portal", "reel-captions", "video-minute-email", "pdf-summary", "pdf-english",
            "pdf-listen", "page-listen", "whiteboard-email", "photo-words", "photo-listen", "chat-scam", "rewrite-clear", "signature-contact")
        assertEquals(34, ids.size)
        val table = org.json.JSONObject(ctx.assets.open("translations.json").bufferedReader().use { it.readText() })
        for (id in ids) {
            val c: Chain = ChainTemplates.all.first { it.id == id }
            // Offered once: the ones the iPhone retired (a full tool does them better) still run but aren't listed; every other one is.
            assertEquals(id, id !in ChainTemplates.retired, com.handytools.app.tools.builder.BuilderIntro.starters(c.start).any { it.id == id })
            // Its name is in every language the app speaks.
            for (lang in listOf("de", "es", "fr", "hi", "it", "ja", "pt", "zh")) assertTrue("$id has no $lang name", table.optJSONObject(c.name)?.optString(lang).orEmpty().isNotBlank())
        }
    }

    @Test fun aSavedBusinessCardKeepsTheCardAsTheContactsPhoto() {
        val name = "Parityzed Cardholder"
        val front = picture(60f, 1000, 600)
        val card = com.handytools.app.tools.cards.CardReader.Card(name = name, company = "Studio Nine", phones = listOf("+1 555 010 0199"))
        try {
            assertTrue("the card wasn't saved", com.handytools.app.tools.cards.CardContacts.insert(ctx, card, "Met at the expo", front))
            var photoId = 0L
            ctx.contentResolver.query(android.provider.ContactsContract.Contacts.CONTENT_URI, arrayOf(android.provider.ContactsContract.Contacts.PHOTO_ID),
                "${android.provider.ContactsContract.Contacts.DISPLAY_NAME} = ?", arrayOf(name), null)?.use { c -> if (c.moveToFirst()) photoId = c.getLong(0) }
            log("card contact photo id $photoId")
            assertTrue("the contact has no photo", photoId > 0)
            val bytes = com.handytools.app.tools.cards.CardContacts.photoBytes(front)!!
            val back = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            assertEquals(600, maxOf(back.width, back.height))
        } finally {
            ctx.contentResolver.delete(android.provider.ContactsContract.RawContacts.CONTENT_URI.buildUpon().appendQueryParameter(android.provider.ContactsContract.CALLER_IS_SYNCADAPTER, "true").build(),
                "${android.provider.ContactsContract.RawContacts.DISPLAY_NAME_PRIMARY} = ?", arrayOf(name))
        }
    }

    @Test fun aMeasuredPhotoHasTheNumbersDrawnOnIt() {
        val b = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val taps = listOf(100f to 140f, 300f to 140f, 100f to 400f, 570f to 400f)
        val out = com.handytools.app.tools.measure.MeasurePhoto.annotate(b, taps, "20.1 cm")
        save(out, "measure-marked.png")
        val lime = count(out, 0f, 1f) { r, g, bl -> r in 190..225 && g > 240 && bl < 90 }
        val blue = count(out, 0f, 1f) { r, g, bl -> r < 40 && g in 140..180 && bl > 220 }
        log("measure marked lime=$lime blue=$blue")
        assertTrue("the measured line and its label aren't on the photo ($lime)", lime > 3000)
        assertTrue("the reference line isn't on the photo ($blue)", blue > 300)
        // The label sits above the measured line, dark letters on lime: dark pixels inside the lime pill.
        val dark = count(out, 0.45f, 0.65f) { r, g, bl -> r < 40 && g < 40 && bl < 40 }
        assertTrue("no length written on it ($dark)", dark > 100)
    }

    @Test fun animatedStickersGoToWhatsAppAsAnAnimatedPack() {
        // A made-up cut-out: a red ball on a see-through background.
        val cut = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        Canvas(cut).drawCircle(300f, 300f, 220f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(220, 40, 40) })
        val motion = com.handytools.app.tools.sticker.StickerLogic.Motion.values().first()
        val frames = com.handytools.app.tools.sticker.StickerMotion.frames(cut, motion, 512)
        val webp = com.handytools.app.tools.sticker.WhatsAppPacks.animatedWebp(frames) ?: throw AssertionError("no animated sticker")
        log("animated sticker ${webp.size} bytes, ${com.handytools.app.tools.sticker.AnimatedWebp.frames(webp).size} frames")
        assertTrue("over WhatsApp's 500 KB (${webp.size})", webp.size <= 500 * 1024)
        assertTrue(com.handytools.app.tools.sticker.AnimatedWebp.frames(webp).size >= 6)
        // The phone itself plays it as an animation: proof the file is a real animated WebP.
        val f = File(shots, "animated-sticker.webp").also { it.writeBytes(webp) }
        val d = android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(f))
        assertTrue("not decoded as an animation: ${d.javaClass.simpleName}", d is android.graphics.drawable.AnimatedImageDrawable)
        assertEquals(512, d.intrinsicWidth)
        // A pack of three, marked animated for WhatsApp.
        val id = com.handytools.app.tools.sticker.WhatsAppPacks.writeAnimated(ctx, "Test pack", List(3) { frames }, List(3) { listOf("😀") })
            ?: throw AssertionError("the animated pack wasn't written")
        val meta = Uri.parse("content://" + com.handytools.app.tools.sticker.WhatsAppPacks.authority(ctx) + "/metadata/" + id)
        ctx.contentResolver.query(meta, null, null, null, null)!!.use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(c.getColumnIndexOrThrow("animated_sticker_pack")))
        }
        File(com.handytools.app.tools.sticker.WhatsAppPacks.dir(ctx), id).deleteRecursively()
    }
}

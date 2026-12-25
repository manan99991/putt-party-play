package com.handytools.app.tools.builder

import com.handytools.app.tools.builder.ShowOnce.Facts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Show it once": the steps read from what was measured on the two sides of an example (the iPhone's ShowOnceReadTests). */
class ShowOnceTest {
    private fun check(a: Facts, b: Facts, want: String, unsure: Boolean = false) {
        val r = ShowOnce.read(a, b)
        assertEquals(want, r.steps.joinToString(" > ") { s -> s.block.id + if (s.settings.isEmpty()) "" else "(" + s.settings.toSortedMap().entries.joinToString(", ") { it.key + " " + it.value } + ")" })
        assertEquals(r.unsure ?: "nothing said", unsure, r.unsure != null)
        if (r.steps.isNotEmpty()) assertNull(Chain("t", "T", r.steps).problem(a.kind))
    }
    private val photo = Facts(Kind.PHOTO_FILE, "png", 3_400_000, 4032, 3024, hasPlace = true, faces = 2)
    private val letter = "The meeting moved to Thursday at ten. Please bring the signed form and two copies of your passport. Parking is free behind the building, but the gate closes at six. If you can't come, tell us by Tuesday so someone else can have your place. We look forward to seeing you there."
    private val carta = "La reunión pasó al jueves a las diez. Traiga el formulario firmado y dos copias de su pasaporte. El aparcamiento es gratis detrás del edificio, pero la puerta cierra a las seis. Si no puede venir, avísenos antes del martes para que otra persona ocupe su lugar."

    @Test fun photos() {
        check(photo, photo.copy(ext = "jpg", bytes = 890_000, hasPlace = false, width = 2016, height = 1512), "stripLocation > shrinkImage(mb 1)")
        check(photo.copy(ext = "jpg"), photo.copy(bytes = 9_000_000), "convertImage(format PNG)")
        check(photo, photo.copy(seeThrough = true, hasPlace = false, faces = 1), "cutout")
        check(photo, photo.copy(ext = "jpg", bytes = 3_000_000, faces = 0, hasPlace = false), "hideSensitive > convertImage(format JPG)")
        check(photo, photo.copy(ext = "jpg", width = 600, height = 600, bytes = 90_000, hasPlace = false), "resizePhoto(size 600x600) > convertImage(format JPG)")
        check(photo.copy(ext = "jpg"), photo.copy(ext = "jpeg"), "", unsure = true)
        check(photo, Facts(Kind.PDF, "pdf", 400_000, pages = listOf("")), "photoPdf"); check(photo, photo, "", unsure = true)
    }
    @Test fun words() {
        val a = Facts(Kind.TEXT, text = letter, lang = "en"); fun t(s: String, l: String? = "en") = Facts(Kind.TEXT, text = s, lang = l)
        check(a, t(carta, "es"), "translate(to es)"); check(a, t("The meeting moved to Thursday at ten. Tell us by Tuesday if you can't come."), "summarize(sentences 2)")
        check(a, t("• Meeting is Thursday at ten\n• Bring the form\n• Tell us by Tuesday"), "summarize(format bullets, sentences 3)")
        check(a, t("La reunión es el jueves a las diez. Avise antes del martes.", "es"), "summarize(sentences 2) > translate(to es)")
        check(t("hello   there\n\n\n\nsee  you", null), t("hello there\n\nsee you", null), "cleanText")
        check(t("look https://shop.com/a?utm_source=x&fbclid=9 nice", null), t("look https://shop.com/a nice", null), "cleanLinks")
        check(t("Call Ana on +1 415 555 0101 or write to ana@example.com before Friday", null), t("+1 415 555 0101\nana@example.com", null), "pullDetails")
        check(a, Facts(Kind.AUDIO, "m4a", seconds = 30.0, sound = true), "readAloud"); check(a, Facts(Kind.FILE, "csv", text = "a,b"), "makeTable")
        val page = photo.copy(text = letter, lang = "en"); check(page, a, "readText"); check(page, t(carta, "es"), "readText > translate(to es)")
    }
    @Test fun pdfs() {
        val a = Facts(Kind.PDF, "pdf", 12_000_000, pages = listOf("one", "two", "three", "four", "five"), text = letter, lang = "en")
        check(a, a.copy(pages = listOf("one", "two", "five"), bytes = 7_100_000), "pdfPages(pages 1-2, 5)"); check(a, a.copy(bytes = 1_800_000), "pdfShrink(mb 2)")
        check(a, Facts(Kind.PDF, "pdf", 12_000_100, locked = true), "pdfLock(password )", unsure = true); check(a, Facts(Kind.TEXT, text = "The meeting moved to Thursday at ten.", lang = "en"), "pdfText > summarize(sentences 1)"); check(a, a, "", unsure = true)
    }
    @Test fun videosAndSound() {
        val a = Facts(Kind.VIDEO, "mp4", 90_000_000, 1920, 1080, seconds = 60.0, sound = true)
        check(a, a.copy(sound = false), "videoMute"); check(a, a.copy(bytes = 15_000_000, sound = false), "videoMute > videoShrink(mb 16)")
        check(a, a.copy(seconds = 15.0, bytes = 22_000_000), "videoTrim(secs 15, side first)", unsure = true); check(a, a.copy(width = 608, height = 1080), "videoVertical")
        check(a, a.copy(width = 1080, height = 1920), "videoRotate(turn right)", unsure = true); check(a, Facts(Kind.FILE, "gif", 4_000_000), "videoGif"); check(a, Facts(Kind.AUDIO, "m4a", 900_000, seconds = 60.0, sound = true), "videoAudio")
        check(a, Facts(Kind.TEXT, text = letter, lang = "en"), "videoAudio > speechText")
        check(Facts(Kind.AUDIO, "m4a", 900_000, seconds = 600.0, sound = true), Facts(Kind.TEXT, text = "They agreed on Thursday. Ana sends the form.", lang = "en"), "speechText > summarize(sentences 2)")
        check(Facts(Kind.AUDIO, "m4a", seconds = 10.0, sound = true), Facts(Kind.VIDEO, "mp4", seconds = 10.0), "", unsure = true)
    }
    @Test fun agrees() {
        val want = photo.copy(ext = "jpg", bytes = 890_000, hasPlace = false); val made = want.copy(bytes = 960_000)
        assertTrue(ShowOnce.agrees(made, want, photo)); assertFalse("the place is still in it", ShowOnce.agrees(made.copy(hasPlace = true), want, photo)); assertFalse(ShowOnce.agrees(Facts(Kind.TEXT), want, photo))
    }
}

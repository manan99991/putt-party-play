package com.handytools.app

import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.handytools.app.tools.autoruns.AutorunMade
import com.handytools.app.tools.autoruns.Autoruns
import com.handytools.app.tools.autoruns.ContactsBackup
import com.handytools.app.tools.autoruns.HeavyVideos
import com.handytools.app.tools.autoruns.PaperFinds
import com.handytools.app.tools.autoruns.PaperPdfs
import com.handytools.app.tools.autoruns.ReadyToPost
import com.handytools.app.tools.autoruns.ReceiptsWaiting
import com.handytools.app.tools.autoruns.SmartRuns
import com.handytools.app.tools.autoruns.TidyPhotos
import com.handytools.app.tools.autoruns.VoiceNotes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Every autorun's notification comes once its result is there, and tapping it in the notification shade opens that very result: never the page
 * that starts the work, never a progress bar. Several at once are put together under one summary; a medicine alert never is.
 */
@RunWith(AndroidJUnit4::class)
class NoticesOnDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private lateinit var h: Hands
    private val ctx get() = h.ctx
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)
    private fun log(s: String) { Log.i("NEWWORK", "NEWWORK|notices|$s") }
    private fun id(k: SmartRuns.Kind) = ("autorun." + k.id).hashCode()

    @Before fun up() { h = Hands(); nm.cancelAll(); SmartRuns.Kind.entries.forEach { AutorunMade.clear(ctx, it); AutorunMade.setAuto(ctx, it, false); AutorunMade.seen(ctx, it) } }
    @After fun down() { nm.cancelAll(); h.close() }

    private fun file(k: SmartRuns.Kind, name: String, write: (File) -> Unit) = File(AutorunMade.room(ctx, k), name).also(write)
    private fun jpeg(f: File) { val b = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(30, 120, 200)) }; f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
    private fun film(f: File) { inst.context.assets.open("good/whatsapp.mp4").use { i -> f.outputStream().use { i.copyTo(it) } } }
    private fun pdf(f: File) { val d = android.graphics.pdf.PdfDocument(); val p = d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(300, 400, 1).create()); p.canvas.drawText("Gas bill", 20f, 40f, android.graphics.Paint()); d.finishPage(p); f.outputStream().use { d.writeTo(it) }; d.close() }
    private val item get() = HeavyVideos.Item(Uri.parse("content://media/external/video/media/1"), "beach.mp4", 180_000_000, 60.0, 1920, 1080, System.currentTimeMillis())

    /** Each kind: what it made, and what only its result page says. */
    private fun cases(): List<Triple<SmartRuns.Kind, AutorunMade.Made, String>> {
        val now = System.currentTimeMillis()
        return listOf(
            Triple(SmartRuns.Kind.DAY_COLLAGE, AutorunMade.Made.Collage(file(SmartRuns.Kind.DAY_COLLAGE, "collage.jpg", ::jpeg), 7), "7 photos, the best of each moment"),
            Triple(SmartRuns.Kind.WEEK_FILM, AutorunMade.Made.Film(file(SmartRuns.Kind.WEEK_FILM, "week.mp4", ::film)), "Save to my videos"),
            Triple(SmartRuns.Kind.READY_TO_POST, AutorunMade.Made.Clips(listOf(ReadyToPost.Clip(Uri.parse("content://media/external/video/media/2"), "party.mp4", 12.0, now) to file(SmartRuns.Kind.READY_TO_POST, "party.mp4", ::film))), "Post it"),
            Triple(SmartRuns.Kind.HEAVY_VIDEOS, AutorunMade.Made.Smaller(listOf(HeavyVideos.Smaller(item, file(SmartRuns.Kind.HEAVY_VIDEOS, "beach.mp4", ::film), 40_000_000, 42.0)), emptyList()), "Preview the new copy"),
            Triple(SmartRuns.Kind.PAPER_PDFS, AutorunMade.Made.Pdfs(listOf(PaperPdfs.Doc("Gas bill December", listOf("p1"), file(SmartRuns.Kind.PAPER_PDFS, "gas.pdf", ::pdf), now, 12))), "Gas bill December"),
            Triple(SmartRuns.Kind.BUSINESS_CARDS, AutorunMade.Made.Cards(listOf(PaperFinds.Card("content://media/external/images/media/9", "Maria Lopez", "Head of Sales", "Brightwave Solar", "+13125550147", "maria@brightwave.example", now))), "Maria Lopez"),
            Triple(SmartRuns.Kind.VOICE_NOTES, AutorunMade.Made.Notes(listOf(VoiceNotes.Note(VoiceNotes.Memo("content://x/memo1", "Memo 1.m4a", now), "Planning the garden for spring", listOf("Tomatoes by the fence"), listOf("Buy compost"), "words"))), "Planning the garden for spring"),
            Triple(SmartRuns.Kind.TIDY_PHOTOS, AutorunMade.Made.Tidy(listOf(TidyPhotos.Group("old", "%d old screenshots", listOf(Uri.parse("content://media/external/images/media/5")), emptyList(), "Over a week old", 2_000_000))), "1 old screenshots"),
            Triple(SmartRuns.Kind.CONTACTS_BACKUP, AutorunMade.Made.Backup(ContactsBackup.Result(file(SmartRuns.Kind.CONTACTS_BACKUP, "contacts.vcf") { it.writeText("BEGIN:VCARD\nFN:Sam Gone\nTEL:5550100\nEND:VCARD\n") }, 41,
                listOf(ContactsBackup.Card("BEGIN:VCARD\nFN:Sam Gone\nTEL:5550100\nEND:VCARD", "Sam Gone", listOf("5550100"))), now - 7 * 86_400_000L)), "Sam Gone"),
            Triple(SmartRuns.Kind.RECEIPTS, AutorunMade.Made.Receipts(1), "Corner Cafe Test"))
    }

    /** In the shade, as a person would: the notification by its words, tapped. */
    private fun tapInShade(text: String): Boolean {
        h.ui.openNotification(); h.ui.wait(Until.hasObject(By.textContains(text.take(24))), 10_000)
        val o = h.ui.findObject(By.textContains(text.take(24))) ?: run { h.ui.pressBack(); return false }
        o.click(); return true
    }

    @Test fun eachNotificationOpensItsResult() {
        ReceiptsWaiting.update(ctx) { it.offered(PaperFinds.Receipt("content://media/external/images/media/77", "Corner Cafe Test", "20.80", System.currentTimeMillis(), dated = true)) }
        val wrong = ArrayList<String>()
        for ((k, made, shows) in cases()) {
            nm.cancelAll(); h.ui.pressHome(); Thread.sleep(1500)   // Android drops posts that come too fast one after another
            SmartRuns.Kind.entries.forEach { AutorunMade.seen(ctx, it) }
            Autoruns.ready(ctx, k, made)
            var n = nm.activeNotifications.firstOrNull { it.id == Autoruns.DIGEST }
            for (t in 0 until 10) { if (n != null) break; Thread.sleep(500); n = nm.activeNotifications.firstOrNull { it.id == Autoruns.DIGEST } }
            if (n == null) { wrong += "${k.id}: no notification"; continue }
            val said = n.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString(); log("${k.id}: '$said'")
            if (!tapInShade(said)) { n.notification.contentIntent.send(); log("${k.id}: not found in the shade, its tap sent directly") }
            val ok = h.until(20, shows); h.shot("notice-${k.id}")
            val runner = h.says("Looking at") || h.says("Listening to") || h.find("Stop") != null
            log("${k.id}: result shown $ok, a runner $runner")
            if (!ok) wrong += "${k.id}: '$shows' not shown"; if (runner) wrong += "${k.id}: the work started again"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun severalAreOneSummaryAndOpenTheList() {
        SmartRuns.Kind.entries.forEach { AutorunMade.seen(ctx, it) }
        val c = cases(); c.take(3).forEach { (k, made, _) -> Autoruns.ready(ctx, k, made); Thread.sleep(400) }
        Thread.sleep(1200)
        val mine = nm.activeNotifications.filter { it.notification.channelId == "autoruns" }
        val text = mine.singleOrNull()?.notification?.extras?.getCharSequence(Notification.EXTRA_TEXT).toString(); log("summary: ${mine.size} '$text'")
        assertEquals("one notification for all of them", 1, mine.size); assertTrue(text, text.startsWith("Today's sweep is done:") && text.count { it == '·' } == 2)
        if (!tapInShade("Today's sweep is done")) mine.single().notification.contentIntent.send()
        assertTrue("the list of today's results", h.until(15, "Ready for you")); h.shot("notice-ready-list")
        // One looked at: the summary keeps the other two.
        Autoruns.quiet(ctx, c[0].first); Thread.sleep(800)
        assertEquals(1, nm.activeNotifications.count { it.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().count { ch -> ch == '·' } == 1 })
    }

    /** Only what's new, every time: the same receipts twice add nothing the second time, two new ones add exactly two, and Auto really puts them in the sheet. */
    @Test fun onlyNewItemsAndAutoReallySaves() {
        val k = SmartRuns.Kind.RECEIPTS; AutorunMade.setAuto(ctx, k, true)
        val sheet = PaperFinds.expenseSheet(ctx); sheet.delete()
        fun rows() = if (sheet.exists()) sheet.readLines().count { it.isNotBlank() } else 0
        fun r(n: Int) = PaperFinds.Receipt("content://media/external/images/media/${8000 + n}", "Shop $n", "${10 + n}.50", System.currentTimeMillis() - n * 86_400_000L, dated = true, looks = 1_000L + n)
        fun run(rs: List<PaperFinds.Receipt>) { rs.forEach { x -> ReceiptsWaiting.update(ctx) { it.offered(x) } }; val w = ReceiptsWaiting.load(ctx).waiting.size; if (w > 0) Autoruns.ready(ctx, k, AutorunMade.Made.Receipts(w)) }
        run(listOf(r(1), r(2))); val first = rows(); log("receipts: first run, sheet has $first lines")
        run(listOf(r(1), r(2))); val again = rows(); log("receipts: same two again, sheet has $again lines")
        run(listOf(r(3), r(4))); val more = rows(); log("receipts: two new, sheet has $more lines")
        assertTrue("the first two went in: $first", first >= 2); assertEquals("the same two again add nothing", first, again); assertEquals("two new add exactly two", again + 2, more)
        val said = nm.activeNotifications.filter { it.id == Autoruns.DIGEST }.map { n -> listOf("android.text", "android.bigText").joinToString(" | ") { k -> n.notification.extras.getCharSequence(k).toString() } }
        log("receipts: the summary says $said")
        assertTrue("it says where: $said", said.any { "added to your expense sheet" in it })
        // A collage photo is never used twice: what made one is marked once the result is saved.
        val ck = SmartRuns.Kind.DAY_COLLAGE; AutorunMade.setAuto(ctx, ck, true)
        val before = h.ctx.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), "_display_name LIKE 'Collage %'", null, null)?.use { it.count } ?: 0
        Autoruns.ready(ctx, ck, AutorunMade.Made.Collage(file(ck, "c.jpg", ::jpeg), 2, listOf("content://p/1", "content://p/2")))
        val after = h.ctx.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf("_id"), "_display_name LIKE 'Collage %'", null, null)?.use { it.count } ?: 0
        log("collage: in the gallery before $before, after $after; marked ${AutorunMade.handled(ctx, ck)}")
        assertEquals("saved to the gallery itself", before + 1, after); assertTrue(AutorunMade.handled(ctx, ck).containsAll(listOf("content://p/1", "content://p/2")))
        AutorunMade.setAuto(ctx, k, false); AutorunMade.setAuto(ctx, ck, false)
    }

    /** The other notifications: each tapped, and where it lands written down with a picture. None may land on Home or on a page that has nothing to do with it. */
    @Test fun theOthersOpenTheirOwnPage() {
        val tool = com.handytools.app.tools.builder.ChainTemplates.all.first().copy(id = "notice-tool", name = "Notice Test Tool")
        com.handytools.app.tools.builder.ChainStore.save(ctx, listOf(tool))
        val wrong = ArrayList<String>()
        val cases = listOf<Triple<String, () -> Unit, String>>(
            Triple("tool reminder", { com.handytools.app.tools.builder.ToolReminders.post(ctx, 4242, "Notice Test Tool", "Time to run this tool. Tap to open it.", "notice-tool", null) }, "Notice Test Tool"),
            Triple("morning summary", { com.handytools.app.tools.brief.MorningSummary.post(ctx, test = true) }, "Morning"),
            Triple("bills", { com.handytools.app.tools.power.BillReminder.post(ctx, "Electric bill due", "Due in 3 days", true) }, "Bill"),
            Triple("receipts", { com.handytools.app.tools.receipts.ReceiptAlerts.post(ctx, test = true) }, "receipt"),
            Triple("shrink", { com.handytools.app.tools.shrink.ShrinkReminder.post(ctx, 12, 10, true) }, "Nothing big enough||Make"))
        for ((name, post, shows) in cases) {
            nm.cancelAll(); h.ui.pressHome(); Thread.sleep(1500); post(); Thread.sleep(1200)
            val n = nm.activeNotifications.firstOrNull { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            if (n == null) { wrong += "$name: no notification"; continue }
            val said = (n.notification.extras.getCharSequence(Notification.EXTRA_TITLE) ?: n.notification.extras.getCharSequence(Notification.EXTRA_TEXT)).toString()
            if (!tapInShade(said)) n.notification.contentIntent.send()
            val ok = h.until(15, shows); val home = h.says("What do you need?"); h.shot("notice-other-${name.replace(' ', '-')}")
            log("$name: '$said' -> page shows '$shows' $ok, home $home")
            if (!ok || home) wrong += "$name: shows '$shows' $ok, home $home"
        }
        assertEquals(emptyList<String>(), wrong)
    }
}

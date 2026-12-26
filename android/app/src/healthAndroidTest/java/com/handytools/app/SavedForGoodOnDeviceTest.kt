package com.handytools.app

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.ChainTemplates
import com.handytools.app.tools.business.Mileage
import com.handytools.app.tools.business.MileageStore
import com.handytools.app.tools.diary.DayDiary
import com.handytools.app.tools.diary.DiaryStore
import com.handytools.app.tools.invoice.InvoiceLogic
import com.handytools.app.tools.invoice.InvoiceStore
import com.handytools.app.tools.meds.Med
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.power.LabelReader
import com.handytools.app.tools.vault.VaultStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** On a phone, with the app's own stores: something saved that can't be read hides nothing else, and saving again never loses it. */
@RunWith(AndroidJUnit4::class)
class SavedForGoodOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val files get() = listOf(File(ctx.filesDir, "tenzy-meds.json"), File(ctx.filesDir, "invoices.json"), File(ctx.filesDir, "builder-chains.json"), MileageStore.file(ctx))
    private fun clean() { files.forEach { f -> f.parentFile!!.listFiles { x -> x.name.startsWith(f.name) }?.forEach { it.delete() } }; File(ctx.filesDir, "daydiary").listFiles()?.filter { "2031" in it.name }?.forEach { it.delete() } }
    @Before fun start() = clean()
    @After fun end() = clean()
    private fun with(f: File, odd: Any) { val a = JSONArray(f.readText()); f.writeText(JSONArray().put(odd).apply { for (i in 0 until a.length()) put(a.get(i)) }.toString()) }

    @Test fun medicinesSurviveOneThatCantBeRead() {
        MedStore.save(ctx, listOf(Med(id = "a", name = "First"), Med(id = "b", name = "Second")), emptyList())
        val f = files[0]; val o = JSONObject(f.readText()); o.getJSONArray("meds").put(JSONObject().put("id", "c").put("name", "Odd").put("times", JSONArray().put("eight"))); o.getJSONArray("log").put("odd"); f.writeText(o.toString())
        assertEquals("the others are still there", listOf("First", "Second"), MedStore.load(ctx).first.map { it.name })
        MedStore.setTaken(ctx, "a", System.currentTimeMillis(), true)
        val now = JSONObject(f.readText()).getJSONArray("meds"); assertEquals("and so is the odd one, in the file", 3, now.length()); assertTrue(now.toString().contains("eight"))
        assertEquals(1, MedStore.load(ctx).second.size)
        f.writeText("{ broken"); MedStore.save(ctx, listOf(Med(id = "d", name = "New")), emptyList())
        assertTrue("a broken file is put aside", ctx.filesDir.listFiles()!!.any { it.name.startsWith("tenzy-meds.json.unread-") && it.readText() == "{ broken" }); assertEquals("New", MedStore.load(ctx).first.single().name)
    }
    @Test fun invoicesDrivesAndOwnToolsToo() {
        fun doc(n: String) = InvoiceLogic.Doc(id = n, kind = InvoiceLogic.Kind.INVOICE, number = n, date = System.currentTimeMillis(), due = null, from = "", to = "", lines = listOf(InvoiceLogic.Line("Work", 1.0, 5.0)), taxPercent = 0.0, notes = "", currency = "$", paid = false)
        InvoiceStore.add(ctx, doc("INV-1")); with(files[1], JSONObject().put("id", "INV-0").put("kind", "ESTIMATE").put("number", "INV-0"))
        assertEquals(listOf("INV-1"), InvoiceStore.load(ctx).map { it.number }); InvoiceStore.add(ctx, doc("INV-2"))
        assertEquals(setOf("INV-1", "INV-2"), InvoiceStore.load(ctx).map { it.number }.toSet()); assertTrue(files[1].readText().contains("ESTIMATE"))

        MileageStore.add(ctx, Mileage.Trip("t1", 1_790_000_000_000, "Home", "Client", "", 12.0, false, Mileage.Purpose.BUSINESS)); with(files[3], JSONObject().put("id", "t0"))
        MileageStore.add(ctx, Mileage.Trip("t2", 1_790_000_100_000, "Client", "Home", "", 12.0, false, Mileage.Purpose.BUSINESS))
        assertEquals(2, MileageStore.load(ctx).size); assertEquals(3, JSONArray(files[3].readText()).length())

        ChainStore.save(ctx, listOf(ChainTemplates.all.first())); with(files[2], JSONObject().put("name", "From a newer Tenzy").put("steps", JSONArray().put(JSONObject().put("block", "teleport"))))
        ChainStore.save(ctx, ChainStore.load(ctx) + ChainTemplates.all[1])
        assertEquals(2, ChainStore.load(ctx).size); assertTrue("a tool with a step this version doesn't have is kept", files[2].readText().contains("teleport"))
    }
    @Test fun aDiaryDayThatCantBeOpenedIsNeverWrittenOver() {
        val day = java.time.LocalDateTime.of(2031, 5, 4, 20, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(); val key = DayDiary.key(DayDiary.diaryDay(day))
        val f = File(DiaryStore.dir(ctx), "$key.day"); f.writeBytes(ByteArray(60) { 5 })
        assertNotNull(DiaryStore.log(ctx, DayDiary.Mood.GOOD, day)); assertEquals(DayDiary.Mood.GOOD, DiaryStore.day(ctx, key)!!.mood)
        assertTrue(DiaryStore.dir(ctx).listFiles()!!.any { it.name.startsWith("$key.unread-") && it.readBytes().contentEquals(ByteArray(60) { 5 }) })
        assertEquals("and isn't counted as a day of its own", 1, DiaryStore.allKeys(ctx).count { it.startsWith(key) })
        assertTrue("the Vault's key can be had", VaultStore.ready(ctx))
    }
    /** The phone's own pattern engine isn't the build machine's: the label words are checked here too. */
    @Test fun theLabelReaderReadsTheSameOnAPhone() {
        for ((t, said) in listOf(
        "Eggplant, buckwheat flour, coconut milk, nutmeg, butternut squash, crabapple" to "", "CONTAINS: SOY\nMILK" to "Milk Soy", "Contains soy, milk" to "Milk Soy", "Gluten-free oats, almond milk" to "Tree nuts",
        "peanut butter, sesame oil, mustard seed, celery salt, sodium metabisulfite" to "Peanuts Sesame Mustard Celery Sulphites", "Zutaten: Weizenmehl, Vollmilchpulver, Hühnereiweiß, Sellerie." to "Gluten Milk Egg Celery",
        "Zutaten: Kokosmilch, Kakaobutter, Milchsäure. Eiweiß 5 g" to "", "Ingrédients : farine de blé, beurre, œufs, lait de coco" to "Gluten Milk Egg", "Harina de trigo, leche en polvo, huevo" to "Gluten Milk Egg",
        "Farina di frumento, burro di cacao, latte scremato, nocciole" to "Gluten Milk Tree nuts", "Farinha de trigo, leite em pó" to "Gluten Milk", "सामग्री: गेहूं का आटा, दूध, तिल" to "Gluten Milk Sesame",
        "原材料名：小麦粉、豆乳、卵、乳化剤" to "Gluten Egg Soy", "配料：小麦粉、鸡蛋、大豆油、蛋白质" to "Gluten Egg Soy")) assertEquals(t, said, LabelReader.decodeLabel(t).allergens.joinToString(" "))
        assertEquals(listOf("Tree nuts", "Sesame"), LabelReader.decodeLabel("Zucker. Kann Spuren von Haselnüssen und Sesam enthalten.").traces)
        assertEquals(listOf("Milk"), LabelReader.decodeLabel("MAY CONTAIN TRACES OF\nNUTS CONTAINS MILK").allergens)
        Log.i("NEWWORK", "NEWWORK| saved lists keep what can't be read; labels read in nine languages on the phone")
    }
}

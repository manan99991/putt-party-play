package com.handytools.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.diary.DayDiary
import com.handytools.app.tools.diary.DiaryMore
import com.handytools.app.tools.diary.DiaryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Mood Diary on the phone: the shade, what was in the day and typed words are kept, sealed on disk, and come out as text. */
@RunWith(AndroidJUnit4::class)
class WowDiaryOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun aDayKeepsItsShadeWordsAndDoings() {
        val d = DiaryStore.log(ctx, DayDiary.Mood.GOOD); assertNotNull(d)
        val ch = DiaryStore.change(ctx, d!!.key) { it.copy(level = 5, did = listOf("Friends"), notes = it.notes + DiaryStore.Note("wow-note", System.currentTimeMillis(), DayDiary.Mood.GOOD, transcript = "Cake with Mia")) }
        assertNotNull("kept", ch)
        val r = DiaryStore.day(ctx, d.key)!!; assertEquals(5, r.level); assertEquals("A great day", DiaryMore.words(r)); assertEquals(listOf("Friends"), r.did)
        val t = DiaryMore.text(listOf(r)); assertTrue(t, t.contains("Cake with Mia") && t.contains("Friends") && t.contains("A great day"))
        val raw = File(DiaryStore.dir(ctx), d.key + ".day").readBytes()
        assertFalse("still sealed on disk", String(raw, Charsets.ISO_8859_1).contains("Mia"))
        assertNull("a changed answer drops the shade of the old one", DiaryStore.log(ctx, DayDiary.Mood.BAD)?.level)
        Log.i("WOWLIFE", "WOWLIFE|diary|level=${r.level}|did=${r.did}|text=${t.length}")
    }
}

package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.handytools.app.tools.diary.DayDiary
import com.handytools.app.tools.diary.DiaryStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** 26 Dec: a diary day saved by any earlier Tenzy reads back field by field; nothing odd drops a day. */
@RunWith(AndroidJUnit4::class)
class DiaryUpgradeOnDeviceTest {
    @Test fun earlierShapesRead() {
        val d = DiaryStore.fromJson(JSONObject("""{"key":"2026-12-20","mood":"BAD","updated":1,"notes":[{"id":"a","at":2,"mood":"BAD","seconds":3.5,"transcript":"Long day"}]}"""))
        assertEquals(DayDiary.Mood.BAD, d.mood); assertEquals("Long day", d.notes.first().transcript)
        val odd = DiaryStore.fromJson(JSONObject("""{"notes":[{"at":1},{"mood":"what"}]}"""), "2026-12-21")
        assertEquals("2026-12-21", odd.key); assertEquals(2, odd.notes.size)
    }
}

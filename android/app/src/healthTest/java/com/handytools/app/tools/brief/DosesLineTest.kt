package com.handytools.app.tools.brief

import com.handytools.app.tools.health.HealthTools
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class DosesLineTest {
    private fun at(h: Int) = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, 0) }.timeInMillis
    @Test fun dosesInOrder() {
        assertEquals(listOf("💊 2 doses: Vitamin D 8:00 AM, Magnesium 9:00 PM"), HealthTools.dosesLine(listOf("Magnesium" to at(21), "Vitamin D" to at(8))))
        assertEquals(emptyList<String>(), HealthTools.dosesLine(emptyList()))
    }
}

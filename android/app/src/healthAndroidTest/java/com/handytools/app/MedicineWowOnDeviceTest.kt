package com.handytools.app

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.TimeOfDay
import com.handytools.app.tools.meds.DoseLog
import com.handytools.app.tools.meds.Med
import com.handytools.app.tools.meds.MedLogic
import com.handytools.app.tools.meds.MedReport
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.meds.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Medicine Reminders' 24 Dec upgrades on the phone: skip and as-needed written to the real store, and the doctor's PDF read back. */
@RunWith(AndroidJUnit4::class)
class MedicineWowOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun skipAsNeededAndTheDoctorsPaper() {
        val was = MedStore.load(ctx)
        try {
            val now = System.currentTimeMillis(); val start = MedLogic.startOfDay(now) - 40 * MedLogic.DAY
            val daily = Med(id = "wow-a", name = "Metformin", dose = "500 mg", times = listOf(TimeOfDay(0, 1)), start = start)
            val prn = Med(id = "wow-b", name = "Ibuprofen", pattern = Pattern.AS_NEEDED, gapHours = 6, start = start)
            MedStore.save(ctx, listOf(daily, prn), emptyList())
            val today = MedLogic.doses(daily, now).first()
            MedStore.skip(ctx, "wow-a", today, true)
            MedStore.took(ctx, "wow-b", now - 3_600_000)
            val (meds, log) = MedStore.load(ctx)
            assertTrue("skipped is kept", MedStore.isSkipped(log, daily, today))
            assertEquals(1, MedStore.taken(log, prn).size)
            assertTrue("too early, with why", MedReport.early(prn, MedStore.taken(log, prn)) != null)
            val pdf = File(ctx.cacheDir, "wow-med.pdf").apply { writeBytes(MedReport.pdf(meds, log, 30)) }
            ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> assertTrue("a paper with pages", r.pageCount >= 1) } }
            assertTrue(pdf.length() > 2000)
            val s = MedReport.sum(daily, log, 30)
            assertEquals("skipped is not missed", 1, s.skipped)
        } finally { MedStore.save(ctx, was.first, was.second) }
    }
}

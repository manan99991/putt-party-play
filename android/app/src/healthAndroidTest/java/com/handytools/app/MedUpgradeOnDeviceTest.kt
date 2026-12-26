package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.meds.MedStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 26 Dec owner rule: medicines saved by an earlier build survive, even beside an entry this build can't read. */
@RunWith(AndroidJUnit4::class)
class MedUpgradeOnDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun medicinesFromAnEarlierBuildSurviveABadEntry() {
        val f = File(ctx.filesDir, "tenzy-meds.json"); val had = f.takeIf { it.exists() }?.readText()
        try {
            f.writeText("""{"meds":[{"id":"a","name":"Vitamin D","dose":"1","times":[{"hour":9,"minute":0}]},{"id":"b","name":"Iron"}],"log":[{"med":"a","at":1},{"broken":true}]}""")
            val (meds, log) = MedStore.load(ctx)
            assertEquals(listOf("Vitamin D", "Iron"), meds.map { it.name })
            assertEquals(1, log.size)
        } finally { if (had != null) f.writeText(had) else f.delete() }
    }

}

package com.handytools.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.data.DataGuard
import com.handytools.app.data.SafeStore
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.wallet.WalletStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 26 Dec owner rule: saved data from earlier builds survives this one. Stores are seeded the way earlier releases wrote
 * them (older, smaller shapes, plus one entry this build can't read) and must come back whole; a save keeps the old copy;
 * a new version backs everything up first.
 */
@RunWith(AndroidJUnit4::class)
class StoreUpgradeOnDeviceTest {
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

    @Test fun walletCardsSurviveAndASaveKeepsTheOldCopy() {
        val p = ctx.getSharedPreferences("wallet", 0); val had = p.getString("cards", null)
        try {
            p.edit().putString("cards", """[{"name":"Gym","code":"123","qr":true},{"name":"odd"}]""").commit()
            val cards = WalletStore.load(ctx)
            assertEquals(listOf("Gym"), cards.map { it.name })
            WalletStore.save(ctx, cards)
            assertTrue(p.getString("cards.prev1", "")!!.contains("odd"))
        } finally { p.edit().putString("cards", had).remove("cards.prev1").commit() }
    }

    @Test fun aFileWriteKeepsThePreviousVersion() {
        val f = File(ctx.cacheDir, "safe-${System.nanoTime()}.json")
        SafeStore.write(f, "[1]"); SafeStore.write(f, "[]")
        assertEquals("[1]", SafeStore.previous(f)); f.delete(); File(f.path + ".prev1").delete()
    }

    @Test fun aNewVersionBacksUpEverySavedStoreFirst() {
        val f = File(ctx.filesDir, "upgrade-probe.json"); f.writeText("""[{"keep":"me"}]""")
        val dest = File(ctx.cacheDir, "bk-${System.nanoTime()}")
        DataGuard.backUp(ctx, dest)
        assertEquals(f.readText(), File(dest, "files/upgrade-probe.json").readText())
        f.delete(); dest.deleteRecursively()
    }
}

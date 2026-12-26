package com.handytools.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.billing.PremiumCache
import com.handytools.app.data.AppDb
import com.handytools.app.data.Note
import com.handytools.app.tools.receipts.Receipt
import com.handytools.app.tools.receipts.ReceiptStore
import com.handytools.app.tools.wallet.Card
import com.handytools.app.tools.wallet.WalletStore
import com.handytools.app.ui.Onboarding
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Copied into an OLD version of the app by the upgrade check: saves made-up things with that version's own code. */
@RunWith(AndroidJUnit4::class)
class SeedOldVersion {
    @Test fun save() {
        val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
        PremiumCache.write(ctx, true)
        Onboarding.markSeen(ctx)
        ReceiptStore.save(ctx, listOf(Receipt(1_760_000_000_000, "Upgrade Kettle Shop", "$39.95", 1_760_000_000_000, 24, "")))
        WalletStore.save(ctx, listOf(Card("Upgrade Library", "123456789012", false)))
        ctx.getSharedPreferences("parked_spot", 0).edit().putFloat("lat", 41.5f).putFloat("lon", -88.25f).putString("note", "Level 3").commit()
        runBlocking { AppDb.get(ctx).notes().save(Note(text = "upgrade note")) }
        Thread.sleep(1_500)      // settings are written in the background
    }
}

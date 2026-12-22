package com.handytools.app

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.handytools.app.billing.PremiumCache
import com.handytools.app.data.AppDb
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.invoice.InvoiceStore
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.power.VoiceNotes
import com.handytools.app.tools.receipts.ReceiptStore
import com.handytools.app.tools.wallet.WalletStore
import com.handytools.app.ui.ToolGate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Run by the upgrade check only, after an older version saved its things (android/qa/upgrade) and this one was installed
 * over it: everything is still there, and someone who pays still has Pro.
 */
@RunWith(AndroidJUnit4::class)
class UpgradeOnDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val from = InstrumentationRegistry.getArguments().getString("from")?.toIntOrNull() ?: 0

    @Test fun whatWasSavedIsStillThereAndProCarriesOver() {
        assumeTrue("only after an upgrade", from > 0)
        assertFalse("this check needs a build with the real Pro gate", BuildConfig.INTERNAL_UNLOCK)
        assertTrue("a newer version code than $from", BuildConfig.VERSION_CODE > from)
        // The app really opens on Home, not on the welcome pages.
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertTrue("Home opens", device.wait(Until.hasObject(By.text("What do you need?").pkg(ctx.packageName)), 60_000))
        Thread.sleep(8_000)          // time for the Play check to fail on this phone without Play: it must not take Pro away
        assertTrue("Pro is still on", HandyApp.instance.billing.isPremium.value)
        assertTrue("and still remembered", PremiumCache.read(ctx))
        assertFalse("a Pro tool is open", ToolGate.locked("media"))

        val r = ReceiptStore.load(ctx).single()
        assertEquals("Upgrade Kettle Shop", r.merchant); assertEquals("$39.95", r.total); assertEquals(24, r.warrantyMonths)
        assertEquals("Upgrade Library", WalletStore.load(ctx).single().name)
        val p = ctx.getSharedPreferences("parked_spot", 0)
        assertEquals(41.5f, p.getFloat("lat", 0f), 0.001f); assertEquals("Level 3", p.getString("note", ""))
        assertEquals("upgrade note", runBlocking { AppDb.get(ctx).notes().getOnce() }?.text)
        if (from >= 280) {
            assertEquals("Upgrade Vitamin", MedStore.load(ctx).first.single().name)
            val tool = ChainStore.load(ctx).single()
            assertEquals("Upgrade tool", tool.name); assertTrue("its steps came too", tool.steps.isNotEmpty())
            InvoiceStore.load(ctx).single().let { assertEquals("INV-0042", it.number); assertEquals(100.0, it.total, 0.001) }
            VoiceNotes.load(ctx).single().let { assertEquals("upgrade words", it.transcript); assertTrue("its sound file came too", it.file.length() > 0) }
        }
        // The same phone without Pro: the tool is locked however it's opened, app closed or already open.
        PremiumCache.write(ctx, false); HandyApp.instance.billing.setPreviewPremium(false)
        assertTrue("locked without Pro", ToolGate.locked("media"))
        for (flags in listOf(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK, Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", "media").addFlags(flags))
            assertTrue("the Pro page shows, not the tool", device.wait(Until.hasObject(By.text("Not now").pkg(ctx.packageName)), 30_000))
        }
        // An icon or alert for a page that's gone opens Home.
        ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("route", "clipboard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertTrue("Home opens instead", device.wait(Until.hasObject(By.text("What do you need?").pkg(ctx.packageName)), 30_000))
        Log.i("NEWWORK", "NEWWORK| upgraded from $from to ${BuildConfig.VERSION_CODE}: everything kept, Pro on")
    }
}

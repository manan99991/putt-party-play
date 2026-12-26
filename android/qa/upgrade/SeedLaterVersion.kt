package com.handytools.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.builder.ChainStore
import com.handytools.app.tools.builder.ChainTemplates
import com.handytools.app.tools.invoice.InvoiceLogic
import com.handytools.app.tools.invoice.InvoiceStore
import com.handytools.app.tools.meds.Med
import com.handytools.app.tools.meds.MedStore
import com.handytools.app.tools.power.VoiceNotes
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The things only versions from 1.0.14 on could save. */
@RunWith(AndroidJUnit4::class)
class SeedLaterVersion {
    /** One due while the update is being put on: "-e gap 14:05". */
    private fun gap(): List<Med> = InstrumentationRegistry.getArguments().getString("gap")?.split(":")?.let { (h, m) ->
        com.handytools.app.tools.meds.MedCodec.meds(org.json.JSONArray("""[{"id":"gap-med","name":"Gap Pill","dose":"1","times":[{"hour":${h.toInt()},"minute":${m.toInt()}}]}]""")) }.orEmpty()

    @Test fun save() {
        val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
        MedStore.save(ctx, listOf(Med(id = "upgrade-med", name = "Upgrade Vitamin", dose = "1 tablet")) + gap(), emptyList())
        ChainStore.save(ctx, listOf(ChainTemplates.all.first().copy(id = "upgrade-tool", name = "Upgrade tool")))
        InvoiceStore.add(ctx, InvoiceLogic.Doc(kind = InvoiceLogic.Kind.INVOICE, number = "INV-0042", date = 1_760_000_000_000, due = null, from = "Me", to = "Upgrade Customer",
            lines = listOf(InvoiceLogic.Line("Work", 2.0, 50.0)), taxPercent = 0.0, notes = "", currency = "$"))
        VoiceNotes.add(ctx, File(ctx.cacheDir, "v.m4a").also { it.writeBytes(ByteArray(2048) { 7 }) }, "upgrade words", 1000)
        Thread.sleep(1_500)
    }
}

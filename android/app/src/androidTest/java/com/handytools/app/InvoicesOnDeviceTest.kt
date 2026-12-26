package com.handytools.app

import android.content.Context
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.tools.invoice.InvoiceLogic
import com.handytools.app.tools.invoice.InvoiceStore
import com.handytools.app.tools.invoice.QuickInvoiceScreen
import com.handytools.app.tools.invoice.buildInvoicePdf
import com.handytools.app.ui.HandyTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Invoices used the way a person does: a quote is found again, turned into an invoice with a discount, and what was typed survives leaving the page. */
@RunWith(AndroidJUnit4::class)
class InvoicesOnDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun clean() { File(ctx.filesDir, "invoices.json").delete(); ctx.getSharedPreferences("invoice", 0).edit().clear().commit() }
    @Before fun start() { clean(); PDFBoxResourceLoader.init(ctx) }
    @After fun end() = clean()
    private fun words(f: File): String = PDDocument.load(f).use { PDFTextStripper().getText(it) }

    @Test fun aQuoteBecomesAnInvoiceAndNothingTypedIsLost() {
        InvoiceStore.setFrom(ctx, "Rivera Home Repair")
        InvoiceStore.add(ctx, InvoiceLogic.Doc(kind = InvoiceLogic.Kind.QUOTE, number = "Q-0001", date = System.currentTimeMillis(), due = null, from = "Rivera Home Repair", to = "Jordan Lee", lines = listOf(InvoiceLogic.Line("Fix faucet", 1.0, 1200.0)), taxPercent = 0.0, notes = "", currency = "$"))
        val here = mutableStateOf(true)
        rule.setContent { HandyTheme { if (here.value) QuickInvoiceScreen() } }
        rule.onNodeWithTag("invoice-earlier").performScrollTo().performClick(); rule.onNodeWithTag("invoice-earlier-Q-0001").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithTag("invoice-accept").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("invoice-discount").performScrollTo().performTextReplacement("10"); rule.waitForIdle()
        // Away to another page and back: the form is as it was.
        here.value = false; rule.waitForIdle(); here.value = true; rule.waitForIdle()
        rule.onNodeWithText("Fix faucet").performScrollTo().assertIsDisplayed(); rule.onNodeWithTag("invoice-discount").performScrollTo()
        rule.onNodeWithTag("invoice-make").performScrollTo().performClick(); rule.waitForIdle()
        val made = InvoiceStore.load(ctx).single { it.kind == InvoiceLogic.Kind.INVOICE }
        assertEquals("INV-0001", made.number); assertEquals("1,200 stayed twelve hundred", 1200.0, made.subtotal, 0.0); assertEquals(1080.0, made.total, 0.0); assertEquals("Jordan Lee", made.to)
        val page = words(buildInvoicePdf(ctx, made)); assertTrue(page, page.contains("1,080.00") && page.contains("120.00") && page.contains("Discount"))
        assertEquals("the form is empty for the next one", null, InvoiceStore.draft(ctx))
        Log.i("NEWWORK", "NEWWORK| quote to invoice with 10% off: ${made.total}")
    }
    @Test fun longWordsAreWrappedNotCut() {
        val what = "Replace the kitchen faucet, both shut-off valves and the supply lines, then test every joint under pressure for thirty minutes"
        val note = (1..60).joinToString(" ") { "word$it" }
        val d = InvoiceLogic.Doc(kind = InvoiceLogic.Kind.INVOICE, number = "INV-9", date = 1_796_000_000_000, due = null, from = "A", to = "B", lines = List(24) { InvoiceLogic.Line(what, 1.0, 5.0) }, taxPercent = 0.0, notes = note, currency = "$")
        val page = words(buildInvoicePdf(ctx, d)).replace(Regex("\\s+"), " ")
        assertEquals("every description is whole", 24, Regex("for thirty minutes").findAll(page).count()); assertTrue(page.contains("word60"))
    }
}

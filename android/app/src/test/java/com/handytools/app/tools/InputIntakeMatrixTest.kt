package com.handytools.app.tools

import com.handytools.app.tools.lens.LensEngine
import com.handytools.app.tools.meds.RxLabel
import com.handytools.app.tools.power.SafetyEngine
import com.handytools.app.tools.shield.ScamAnalyzer
import com.handytools.app.tools.sorted.SortedEngine
import com.handytools.app.tools.thinking.ThinkBrain
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The permanent INPUT-path gate (18 Dec) — the inputs mirror of FileIntakeMatrix. Every tool that takes user content
 * must actually ingest EACH input path it exposes and produce a result, never a silent no-op (the class of bug where
 * Scam Check's Paste did nothing). The text-delivering paths — typing, Paste(text), Share-into, and the OCR of a
 * pasted/picked screenshot — all converge on the tool's engine, so proving the engine turns representative content
 * into a real result proves those paths aren't no-ops once the content reaches it. The wiring that DELIVERS content
 * is proven alongside: Paste(text) + Paste(image→OCR) by SafetyPasteTest and the clipboard/OCR readers shared with
 * "Scan a screenshot" (ML Kit, device-side), and on iOS the Vision OCR path per tool in InputIntakeMatrixTests.
 *
 * A dropped (tool × input-path) pairing fails the build via the independent REQUIRED coverage set below.
 */
class InputIntakeMatrixTest {
    private val TEXT = "text"
    private val PASTE_TEXT = "paste-text"
    private val PASTE_IMAGE = "paste-image"   // a pasted screenshot → OCR → the same engine
    private val PHOTO = "photo"               // pick a photo / newest screenshot → OCR → the same engine
    private val SHARE_IN = "share-in"         // opened/shared from another app → the same engine

    private data class Intake(val id: String, val paths: Set<String>, val sample: String, val produces: (String) -> Boolean)

    private val tools = listOf(
        Intake("scam", setOf(TEXT, PASTE_TEXT, PASTE_IMAGE, PHOTO, SHARE_IN),
            "URGENT: your account will be suspended. Verify at http://paypal.secure-login.top and pay the fee in Apple gift cards.") { t ->
            val c = SafetyEngine.checkMessage(t); c.verdict != ScamAnalyzer.Verdict.LOW_RISK && c.findings.isNotEmpty()
        },
        Intake("sorted", setOf(TEXT, PASTE_TEXT, PASTE_IMAGE, SHARE_IN),
            "Invoice #1234 due 12/31/2026 for \$45.00 from Acme Co") { t -> SortedEngine.guessKind(t).isNotBlank() },
        Intake("lens", setOf(TEXT, PASTE_TEXT, PASTE_IMAGE, PHOTO, SHARE_IN),
            "The quarterly report shows revenue grew while costs fell, so margins improved across every region this year, and the board approved next year's budget.") { t ->
            LensEngine.gist(t).isNotBlank()
        },
        Intake("thinking", setOf(TEXT, PASTE_TEXT, PASTE_IMAGE, SHARE_IN),
            "Should I take the job in Boston or stay in Chicago near family?") { t -> ThinkBrain.kind(t).name.isNotBlank() },
        Intake("meds", setOf(TEXT, PASTE_TEXT, PASTE_IMAGE, PHOTO),
            "Amoxicillin 500 mg\nTake 1 tablet by mouth twice daily for 10 days") { t -> RxLabel.read(t) != null },
    )

    @Test fun everyInputTakingToolIngestsAndProducesAResult() {
        val covered = mutableSetOf<Pair<String, String>>()
        for (tool in tools) {
            assertTrue("${tool.id}: ingesting content produced no result — a silent no-op", tool.produces(tool.sample))
            tool.paths.forEach { covered.add(tool.id to it) }
        }
        // REQUIRED is independent of `tools`, so removing a tool — or dropping an input path it exposes — makes the
        // coverage fall short and fails the build (the same style as FileIntakeMatrix's required-categories check).
        val required = setOf(
            "scam" to TEXT, "scam" to PASTE_TEXT, "scam" to PASTE_IMAGE, "scam" to PHOTO, "scam" to SHARE_IN,
            "sorted" to TEXT, "sorted" to PASTE_TEXT, "sorted" to PASTE_IMAGE, "sorted" to SHARE_IN,
            "lens" to TEXT, "lens" to PASTE_TEXT, "lens" to PASTE_IMAGE, "lens" to PHOTO, "lens" to SHARE_IN,
            "thinking" to TEXT, "thinking" to PASTE_TEXT, "thinking" to PASTE_IMAGE, "thinking" to SHARE_IN,
            "meds" to TEXT, "meds" to PASTE_TEXT, "meds" to PASTE_IMAGE, "meds" to PHOTO,
        )
        assertTrue("input-intake matrix dropped (tool × path) pairings: ${required - covered}", covered.containsAll(required))
    }
}

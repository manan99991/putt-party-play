package com.handytools.app.tools.power

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.handytools.app.ui.PowerToolPage

/** A tapped bill reminder sets this so the Docs hub opens straight on the Scan tab, as the preference requires. */
object DocsOpenTab { var tab: Int? by mutableStateOf(null) }

/**
 * Capture + Documents, combined into one tool with four tabs. Capture is tab 0; the Documents
 * panels (Scan / Merge & split / Word Finder) are tabs 1-3. Sign & fill moved to its own tools, Sign PDF and Fill a
 * Form (14 Dec), so the same job isn't offered twice. State is hoisted here so
 * switching tabs never loses a capture, the scanned pages, a placed signature, or the picked files.
 * Every panel is the existing composable, unchanged — only the host screen is new.
 */
@Composable
fun DocsCaptureToolScreen() {
    var tab by remember { mutableIntStateOf(DocsOpenTab.tab?.takeIf { it in 0..3 } ?: 0) }      // the asked-for tab from the first moment, so a file goes to it
    val scan = remember { DocScanState() }
    val merge = remember { DocMergeState() }
    val finder = remember { DocFinderState() }
    LaunchedEffect(DocsOpenTab.tab) { DocsOpenTab.tab?.let { if (it in 0..3) tab = it; DocsOpenTab.tab = null } }
    val tabTints = listOf(
        Color(0xFF3B82F6), // Capture
        Color(0xFF6366F1), // Scan
        Color(0xFF06B6D4), // Merge & split
        Color(0xFFF59E0B), // Word Finder
    )
    PowerToolPage("docs", listOf("Capture", "Scan", com.handytools.app.I18n.t("Merge & split"), com.handytools.app.I18n.t("Word Finder")), tab, { tab = it }, accent = tabTints.getOrNull(tab)) {
        when (tab) {
            0 -> CapturePanel()
            1 -> DocScanPanel(scan)
            2 -> DocMergePanel(merge)
            else -> DocFinderPanel(finder)
        }
    }
}

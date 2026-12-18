package com.handytools.app.tools.sorted

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Receipts & Bills: the pay-link caution names where a bill's payment link really goes. */
class SortedEngineTest {

    @Test fun payLinkShowsTheRealBiller() {
        // A wrapped/redirected link resolves to its true host.
        assertEquals("biller.com",
            SortedEngine.payLinkHost("Amount due \$42. Pay now: https://l.facebook.com/l.php?u=https%3A%2F%2Fbiller.com%2Fpay"))
        val caution = SortedEngine.payCaution("Pay your bill at https://pay.biller.com/invoice/88?utm_source=email")
        assertTrue(caution != null && caution.contains("pay.biller.com"))
    }

    @Test fun noLinkNoCaution() {
        assertNull(SortedEngine.payLinkHost("Water bill — amount due \$42, due March 1 2026."))
        assertNull(SortedEngine.payCaution("Water bill — amount due \$42, due March 1 2026."))
    }
}

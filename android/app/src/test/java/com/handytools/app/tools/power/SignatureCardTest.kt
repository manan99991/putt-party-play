package com.handytools.app.tools.power

import org.junit.Assert.assertEquals
import org.junit.Test

/** An email signature read as a contact: the sign-off is never the company, and "Title, Company" is split. */
class SignatureCardTest {
    @Test fun aSignatureBecomesTheRightContact() {
        val r = CaptureClassifier.classify("Priya Shah\nDesign Lead, Studio Nine\n+1 415 555 0134\npriya@studio.example\nSent from my phone")
        assertEquals("Priya Shah", r.name)
        assertEquals("Design Lead", r.title)
        assertEquals("Studio Nine", r.company)
        val at = CaptureClassifier.classify("Sam Ortiz\nSales Manager at Northwind Traders\nsam@northwind.example\nGet Outlook for Android")
        assertEquals("Sales Manager", at.title); assertEquals("Northwind Traders", at.company)
    }
}

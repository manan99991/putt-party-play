package com.handytools.app.tools.accident

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Twin of iOS AccidentKitTests: licence barcode, insurance card, plate. */
class AccidentKitTest {
    private val aamva = "@\n\u001E\rANSI 636014080102DL00410288ZC03290034DLDAQD1234562\nDCSSAMPLE\nDDEN\nDACJOHN\nDDFN\nDADQUINCY\nDDGN\nDCAC\nDCBNONE\nDCDNONE\nDBD08312013\nDBB08311977\nDBA08312022\nDBC1\nDAU064 IN\nDAYBRO\nDAG2570 24TH STREET\nDAIANYTOWN\nDAJCA\nDAK958220000  \nDCF00/00/0000NNNAN/ANFD/YY\nDCGUSA\n"

    @Test fun theLicenceBarcodeGivesNameNumberAndAddress() {
        val d = AccidentKit.licence(aamva)!!
        assertEquals("D1234562", d.licence)
        assertEquals("John Quincy Sample", d.name)
        assertEquals("CA", d.state)
        assertEquals("2570 24th Street, Anytown, CA, 95822", d.address)
        assertEquals("08/31/1977", d.birth)
    }

    @Test fun otherBarcodesAreNotLicences() {
        assertNull(AccidentKit.licence("https://example.com/boarding-pass"))
    }

    @Test fun insuranceCardText() {
        val (insurer, policy) = AccidentKit.insurance("GEICO\nAUTOMOBILE INSURANCE IDENTIFICATION CARD\nPolicy Number: 4012-55-21-88\nEffective 06/01/2026")
        assertEquals("GEICO", insurer)
        assertEquals("4012-55-21-88", policy)
    }

    @Test fun insurerNamesAreWholeWords() {
        assertEquals("", AccidentKit.insurance("Model Series 3 sedan").first)
    }

    @Test fun plateFromTheBackOfACar() {
        assertEquals("BK74421", AccidentKit.plate("ILLINOIS\nLAND OF LINCOLN\nBK7 4421\nDEALER"))
    }
}

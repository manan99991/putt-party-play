package com.handytools.app.tools.builder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a reading step's words are for is known from the steps after it. */
class StepReadingTest {
    private fun use(vararg b: Block) = StepReading.ready(b.map { Step(it) }, 0).settings["for"]
    @Test fun itReadsForTheJobThatFollows() {
        assertEquals("table", use(Block.READ_TEXT, Block.MAKE_TABLE)); assertEquals("table", use(Block.PDF_TEXT, Block.TRANSLATE, Block.MAKE_TABLE)); assertEquals("prices", use(Block.READ_TEXT, Block.PRICE_COMPARE)); assertEquals("card", use(Block.READ_TEXT, Block.BUSINESS_CARD))
        assertEquals(null, use(Block.READ_TEXT, Block.SUMMARIZE)); assertEquals("receipts keep their own reader", null, use(Block.READ_TEXT, Block.EXPENSE_ROW, Block.ADD_TO_LIST)); assertEquals("table", use(Block.READ_TEXT, Block.ADD_TO_LIST))
    }
    @Test fun aTablesTitleIsNoRowAndBlanksStay() {
        val t = "Orders - November\nOrder\tCustomer\tCity\tQty\tAmount\n1041\tMaria\tAurora\t\t$1,204.50\n1042\tLee & Sons\tJoliet\t12\t$88.00\n1043\tA. Okonkwo\tNaperville\t\t$15.99"
        assertEquals("Order,Customer,City,Qty,Amount\n1041,Maria,Aurora,,\"$1,204.50\"\n1042,Lee & Sons,Joliet,12,$88.00\n1043,A. Okonkwo,Naperville,,$15.99", StepReading.sheet(t))
        assertEquals("Latte,4.50\nMuffin,3.25", StepReading.sheet("Latte  4.50\nMuffin  3.25")); assertTrue(StepReading.thin("9:41")); assertTrue(!StepReading.thin("A page with plenty of words on it"))
    }
}

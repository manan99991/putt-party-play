package com.handytools.app.tools.inventory

import org.junit.Assert.assertEquals
import org.junit.Test

/** The iPhone's HomeInventoryTests (totals; the PDF is checked on the device). */
class HomeInventoryTest {
    @Test fun totalsByRoomBiggestFirst() {
        val items = listOf(
            HomeInventory.Item(room = "Office", name = "Laptop", value = 1200.0, photo = ""),
            HomeInventory.Item(room = "Living room", name = "TV", value = 900.0, photo = ""),
            HomeInventory.Item(room = "Living room", name = "Sofa", value = 700.0, photo = ""),
            HomeInventory.Item(room = "Kitchen", name = "Mixer", value = null, photo = ""),
        )
        val (rooms, total) = HomeInventory.totals(items)
        assertEquals(2800.0, total, 0.001)
        assertEquals("Living room", rooms.first().room)
        assertEquals(2, rooms.first().count)
        assertEquals("Kitchen", rooms.last().room)
    }
}

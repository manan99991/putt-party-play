package com.handytools.app.tools

import com.handytools.app.tools.scancsv.DataGrab
import com.handytools.app.tools.scancsv.TablePlaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A screenshot of six orders, its words where the phone's reader put them on 23 Dec: "Order Customer" as one, two quantities not read. */
class TablePlacesTest {
    private fun c(l: Int, t: Int, r: Int, b: Int, s: String): TablePlaces.Cell { val w = s.split(' '); val per = (r - l) / s.length.toDouble(); var at = 0
        return TablePlaces.Cell(s, l, t, r, b, w.map { x -> TablePlaces.Word(x, (l + at * per).toInt(), (l + (at + x.length) * per).toInt()).also { at += x.length + 1 } }) }
    private val shot = listOf(
        c(42, 27, 114, 52, "9:41"), c(42, 88, 516, 121, "Orders - November"), c(30, 223, 321, 247, "Order Customer"), c(33, 336, 95, 356, "1041"), c(33, 446, 97, 466, "1042"),
        c(33, 556, 97, 576, "1043"), c(33, 663, 97, 687, "1044"), c(33, 772, 96, 797, "1045"), c(33, 886, 99, 906, "1046"), c(173, 335, 545, 356, "Maria Gonzalez-Hernandez"),
        c(172, 444, 324, 467, "Lee & Sons"), c(170, 552, 332, 577, "A. Okonkwo"), c(170, 661, 495, 691, "Wrzesniewski Plumbing"), c(172, 773, 445, 802, "Bright Kids Daycare"),
        c(182, 881, 275, 911, "J. Smith"), c(601, 225, 661, 252, "City"), c(600, 334, 691, 358, "Aurora"), c(597, 441, 667, 471, "Joliet"), c(603, 555, 741, 582, "Naperville"),
        c(602, 665, 711, 692, "Chicago"), c(603, 775, 662, 796, "Lisle"), c(599, 885, 690, 905, "Aurora"), c(811, 224, 859, 251, "Qty"), c(813, 446, 843, 466, "12"),
        c(811, 666, 842, 686, "40"), c(812, 776, 823, 794, "7"), c(812, 886, 825, 906, "2"), c(900, 223, 1021, 247, "Amount"), c(902, 331, 1037, 360, "\$1,204.50"),
        c(901, 443, 994, 469, "\$88.00"), c(902, 551, 994, 579, "\$15.99"), c(902, 665, 1040, 690, "\$3,310.00"), c(902, 772, 1011, 799, "\$245.75"), c(902, 883, 994, 909, "\$60.00"))
    @Test fun eachValueUnderItsOwnHeading() {
        val s = TablePlaces.sheet(shot)!!
        assertEquals("Orders - November", s.title)
        assertEquals(listOf(listOf("Order", "Customer", "City", "Qty", "Amount"), listOf("1041", "Maria Gonzalez-Hernandez", "Aurora", "", "$1,204.50"), listOf("1042", "Lee & Sons", "Joliet", "12", "$88.00"), listOf("1043", "A. Okonkwo", "Naperville", "", "$15.99"),
            listOf("1044", "Wrzesniewski Plumbing", "Chicago", "40", "$3,310.00"), listOf("1045", "Bright Kids Daycare", "Lisle", "7", "$245.75"), listOf("1046", "J. Smith", "Aurora", "2", "$60.00")), s.rows)
        assertEquals("the two that weren't read get a second look", listOf(1 to 3, 3 to 3), TablePlaces.blanks(s))
        // And as the page shows it: the title is the file's name, not a row, and order numbers aren't added up.
        val text = s.text(); assertEquals(DataGrab.Kind.TABLE, DataGrab.detect(text)); assertEquals("Orders - November", DataGrab.title(text)); val (rows, short) = DataGrab.tableRows(text); assertEquals(s.rows, rows); assertEquals(0, short)
        val check = DataGrab.tableCheck(rows, true); assertEquals(setOf(3, 4), check.sums.keys); assertEquals(4924.24, check.sums[4]!!, 0.001); assertTrue(check.totals.isEmpty() && check.suspect.isEmpty())
    }
    @Test fun aLoneFigureShownThreeTimes() { assertEquals("3", TablePlaces.thrice("3 3 3")); assertEquals("12", TablePlaces.thrice("121212")); assertNull(TablePlaces.thrice("33")); assertNull(TablePlaces.thrice("3 8 3")); assertNull(TablePlaces.thrice("")) }
    @Test fun wordsInALetterAreNoTable() { assertNull(TablePlaces.sheet((0..9).map { c(40, 100 + it * 40, 900, 130 + it * 40, "A line of a letter about the garden") })) }
}

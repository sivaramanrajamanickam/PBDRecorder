package app.pbdrecorder

import app.pbdrecorder.data.NameImporter
import app.pbdrecorder.data.Standards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun standardsSortNaturally() {
        val sorted = listOf("2.1", "1.10", "1.2", "1.2.1", "10.1").sortedWith(Standards.comparator)
        assertEquals(listOf("1.2", "1.2.1", "1.10", "2.1", "10.1"), sorted)
    }

    @Test fun standardsCleanAndValidate() {
        assertEquals("1.1.2", Standards.clean(" 1 .1,2. "))
        assertTrue(Standards.isValid("1.1.2"))
        assertTrue(Standards.isValid("3"))
        assertFalse(Standards.isValid("abc"))
        assertFalse(Standards.isValid("1..2"))
    }

    @Test fun csvWithHeaderPicksNameColumn() {
        val rows = NameImporter.readCsv("No,Nama,Jantina\n1,Ahmad bin Ali,L\n2,\"Siti, Nur\",P\n")
        assertEquals(listOf("Ahmad bin Ali", "Siti, Nur"), NameImporter.pickNames(rows))
    }

    @Test fun csvWithoutHeaderSkipsNumberColumn() {
        val rows = NameImporter.readCsv("1;Ali\r\n2;Abu\r\n3;Chong Wei\r\n")
        assertEquals(listOf("Ali", "Abu", "Chong Wei"), NameImporter.pickNames(rows))
    }

    @Test fun plainListOfNames() {
        val rows = NameImporter.readCsv("Ali\nAbu\n\nMei Ling\n")
        assertEquals(listOf("Ali", "Abu", "Mei Ling"), NameImporter.pickNames(rows))
    }
}

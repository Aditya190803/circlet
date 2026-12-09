package app.circlet.data

import app.circlet.data.export.zipUtf8Entries
import app.circlet.data.importer.cyclesCsvFrom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ZipRoundTripTest {
    private val csv = "Cycle start time,Recovery score %\r\n2026-01-01 04:00:00,57 – ok\r\n"

    @Test
    fun cyclesCsvIsReadBackFromAZipWrittenHere() {
        val zip = zipUtf8Entries(listOf("notes.txt" to "x", "export/Physiological_Cycles.csv" to "\uFEFF" + csv))
        assertEquals(csv, cyclesCsvFrom(zip))
    }

    @Test
    fun zipWithoutCyclesFileHasNoCsv() {
        assertNull(cyclesCsvFrom(zipUtf8Entries(listOf("sleeps.csv" to csv))))
    }
}

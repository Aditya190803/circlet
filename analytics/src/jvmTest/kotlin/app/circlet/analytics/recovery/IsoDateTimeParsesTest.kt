package app.circlet.analytics.recovery

import java.time.LocalDateTime
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class IsoDateTimeParsesTest {
    private fun javaParses(iso: String) =
        runCatching { OffsetDateTime.parse(iso) }.isSuccess || runCatching { LocalDateTime.parse(iso) }.isSuccess

    @Test fun agreesWithJavaTime() {
        val dates = listOf("2026-10-04", "2026-02-29", "2024-02-29", "2026-13-01", "2026-1-04")
        val times = listOf("23:59", "00:00:00", "23:59:59.123456789", "23:59:59.1234567890", "24:00", "12:60", "7:05", "12:30:5", "12:30:00.", "12:30.")
        val zones = listOf("", "Z", "z", "+05", "+05:30", "-18:00", "+18:00:01", "+19", "+0530", "+05:30:15", "+5", "UTC")
        val separators = listOf("T", "t", " ")
        for (d in dates) for (t in times) for (z in zones) for (sep in separators) {
            val iso = "$d$sep$t$z"
            val asDartPassesIt = iso.replace(' ', 'T')
            assertEquals(iso, javaParses(asDartPassesIt), isoDateTimeParses(asDartPassesIt))
        }
    }
}

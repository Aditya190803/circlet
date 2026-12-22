package app.circlet.ui.journal

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MorningQuestionTest {
    private fun at(hour: Int) = LocalDateTime(2026, 12, 23, hour, 5)

    @Test
    fun theFirstOpeningOfTheDayAsksAboutYesterday() {
        assertEquals(LocalDate(2026, 12, 22), morningQuestion(at(7), null))
        assertEquals(LocalDate(2026, 12, 22), morningQuestion(at(18), "2026-12-22"))
    }

    @Test
    fun itAsksOnceADayAndNeverStraightAfterMidnight() {
        assertNull(morningQuestion(at(9), "2026-12-23"))
        assertNull(morningQuestion(at(1), "2026-12-22"))
    }
}

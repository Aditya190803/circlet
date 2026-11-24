package app.circlet.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepDebtLedgerTest {
    private val end = LocalDate.of(2026, 11, 24)

    @Test
    fun balanceCountsEachNightOnceAndRespectsTheWindow() {
        val first = night(end.minusDays(4), 420)
        val days = listOf(night(end, 510), first, first, night(end.minusDays(7), 300), night(end.minusDays(1), 450))

        val balance = sleepDebtForRange(days, end.minusDays(6), end)

        assertEquals(Duration.ofMinutes(60), balance.shortfall.value)
        assertEquals(3, balance.trackedNights)
        assertEquals(Confidence.LOW, balance.shortfall.confidence)
    }

    @Test
    fun napsReduceShortfallAndEarlySurplusCannotOffsetLaterDebt() {
        val early = night(end.minusDays(1), 600)
        val late = night(end, 420).copy(naps = listOf(session(30, SleepKind.NAP)))

        assertEquals(Duration.ofMinutes(30), late.sleepDebtChange().value)
        assertEquals(Duration.ofMinutes(30), sleepDebtForRange(listOf(early, late), early.date, end).shortfall.value)
        assertEquals(Duration.ZERO, sleepDebtForRange(listOf(early), early.date, end).shortfall.value)
        assertNull(sleepDebtForRange(emptyList(), early.date, end).shortfall.value)
    }

    private fun night(date: LocalDate, minutes: Long): DaySummary =
        emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(sleep = Metric.of(session(minutes, SleepKind.MAIN), Confidence.HIGH))

    private fun session(minutes: Long, kind: SleepKind): SleepSession {
        val duration = Duration.ofMinutes(minutes)
        return SleepSession(
            "sleep", kind, Instant.EPOCH, Instant.EPOCH.plus(duration), emptyList(), emptyList(),
            Duration.ZERO, Metric.of(100, Confidence.HIGH), emptyList(), duration, duration,
        )
    }
}

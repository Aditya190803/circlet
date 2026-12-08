package app.circlet.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepDebtLedgerTest {
    private val end = LocalDate(2026, 11, 24)

    @Test
    fun balanceCountsEachNightOnceAndRespectsTheWindow() {
        val first = night(end.minus(4, DateTimeUnit.DAY), 420)
        val days = listOf(night(end, 510), first, first, night(end.minus(7, DateTimeUnit.DAY), 300), night(end.minus(1, DateTimeUnit.DAY), 450))

        val balance = sleepDebtForRange(days, end.minus(6, DateTimeUnit.DAY), end)

        assertEquals(60.minutes, balance.shortfall.value)
        assertEquals(3, balance.trackedNights)
        assertEquals(Confidence.LOW, balance.shortfall.confidence)
    }

    @Test
    fun napsReduceShortfallAndEarlySurplusCannotOffsetLaterDebt() {
        val early = night(end.minus(1, DateTimeUnit.DAY), 600)
        val late = night(end, 420).copy(naps = listOf(session(30, SleepKind.NAP)))

        assertEquals(30.minutes, late.sleepDebtChange().value)
        assertEquals(30.minutes, sleepDebtForRange(listOf(early, late), early.date, end).shortfall.value)
        assertEquals(Duration.ZERO, sleepDebtForRange(listOf(early), early.date, end).shortfall.value)
        assertNull(sleepDebtForRange(emptyList(), early.date, end).shortfall.value)
    }

    private fun night(date: LocalDate, minutes: Long): DaySummary =
        emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(sleep = Metric.of(session(minutes, SleepKind.MAIN), Confidence.HIGH))

    private fun session(minutes: Long, kind: SleepKind): SleepSession {
        val duration = minutes.minutes
        val epoch = Instant.fromEpochSeconds(0)
        return SleepSession(
            "sleep", kind, epoch, epoch + duration, emptyList(), emptyList(),
            Duration.ZERO, Metric.of(100, Confidence.HIGH), emptyList(), duration, duration,
        )
    }
}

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

        // 420 of 480 owes 30, 450 adds 15 to what is left of that, and 510 pays 15 back.
        assertEquals((30 * 0.65 + 15) * 0.65 - 15, balance.shortfall.value!!.inWholeSeconds / 60.0, 0.05)
        assertEquals(3, balance.trackedNights)
        assertEquals(Confidence.LOW, balance.shortfall.confidence)
    }

    @Test
    fun napsReduceShortfallAndEarlySurplusCannotOffsetLaterDebt() {
        val early = night(end.minus(1, DateTimeUnit.DAY), 600)
        val late = night(end, 420).copy(naps = listOf(session(30, SleepKind.NAP)))

        assertEquals(30.minutes, late.sleepDebtChange().value)
        assertEquals(15.minutes, sleepDebtForRange(listOf(early, late), early.date, end).shortfall.value)
        assertEquals(Duration.ZERO, sleepDebtForRange(listOf(early), early.date, end).shortfall.value)
        assertNull(sleepDebtForRange(emptyList(), early.date, end).shortfall.value)
    }

    @Test
    fun debtCarriesPartOfYesterdayAndHalfOfLastNightsShortfall() {
        // WHOOP export: 100 min owed, 476 min need without debt, 405 min asleep -> about 100 min.
        assertEquals(100L, carriedSleepDebt(100.minutes, 476.minutes, 405.minutes).inWholeMinutes)
        assertEquals(65L, carriedSleepDebt(100.minutes, 480.minutes, null).inWholeMinutes)
    }

    @Test
    fun debtIsCappedAndNeverNegative() {
        assertEquals(SLEEP_DEBT_CAP, carriedSleepDebt(127.minutes, 500.minutes, 200.minutes))
        assertEquals(Duration.ZERO, carriedSleepDebt(Duration.ZERO, 400.minutes, 600.minutes))
        val short = (0..6).map { night(end.minus(it, DateTimeUnit.DAY), 120) }
        assertEquals(SLEEP_DEBT_CAP, sleepDebtForRange(short, end.minus(6, DateTimeUnit.DAY), end).shortfall.value)
    }

    @Test
    fun aScoredNightKeepsItsOwnFigure() {
        val breakdown = SleepNeedBreakdown(Metric.of(480.minutes, Confidence.HIGH), 80.minutes, Duration.ZERO, Duration.ZERO)
        val scored = night(end, 420).copy(sleepNeed = SleepNeed(Metric.of(560.minutes, Confidence.HIGH), null, breakdown))
        val days = listOf(night(end.minus(1, DateTimeUnit.DAY), 300), scored)
        assertEquals(80.minutes, sleepDebtForRange(days, end.minus(6, DateTimeUnit.DAY), end).shortfall.value)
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

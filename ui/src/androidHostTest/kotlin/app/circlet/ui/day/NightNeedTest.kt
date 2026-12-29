package app.circlet.ui.day

import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.Metric
import app.circlet.core.SleepKind
import app.circlet.core.SleepNeed
import app.circlet.core.SleepNeedBreakdown
import app.circlet.core.SleepSession
import app.circlet.core.emptyDay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NightNeedTest {
    private val today = LocalDate(2026, 12, 28)
    private val yesterday = LocalDate(2026, 12, 27)

    private fun day(date: LocalDate, asleep: Duration?, target: Duration, baseline: Duration = 8.hours): DaySummary {
        val start = Instant.parse("${date}T00:00:00Z")
        val session = asleep?.let {
            SleepSession("n", SleepKind.MAIN, start, start + it, emptyList(), emptyList(), Duration.ZERO, Metric.of(95, Confidence.HIGH), emptyList(), it, it)
        }
        return emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(
            sleep = session?.let { Metric.of(it, Confidence.HIGH) } ?: Metric.absent(AbsentReason.NO_SLEEP),
            sleepNeed = SleepNeed(
                Metric.of(target, Confidence.HIGH), null,
                SleepNeedBreakdown(Metric.of(baseline, Confidence.HIGH), Duration.ZERO, Duration.ZERO, Duration.ZERO),
            ),
        )
    }

    @Test
    fun aNightIsJudgedByTheTargetSetTheEveningBefore() {
        val night = day(today, asleep = 6.hours, target = 10.hours)
        assertEquals(75, hoursOfNeed(night, listOf(day(yesterday, 7.hours, target = 8.hours))))
    }

    @Test
    fun withoutTheEveningBeforeItIsJudgedByTheBaseline() {
        val night = day(today, asleep = 6.hours, target = 10.hours, baseline = 7.hours + 30.minutes)
        assertEquals(80, hoursOfNeed(night, emptyList()))
        assertEquals(80, hoursOfNeed(night, listOf(day(LocalDate(2026, 12, 25), 7.hours, target = 9.hours))))
    }

    @Test
    fun aDayStoredWithoutABreakdownStillHasItsTarget() {
        val night = day(today, asleep = 6.hours, target = 10.hours).let { it.copy(sleepNeed = it.sleepNeed.copy(breakdown = null)) }
        val evening = day(yesterday, 7.hours, target = 8.hours).let { it.copy(sleepNeed = it.sleepNeed.copy(breakdown = null)) }
        assertEquals(75, hoursOfNeed(night, listOf(evening)))
        assertNull(hoursOfNeed(night, emptyList()))
    }

    @Test
    fun moreThanNeededReadsAsAllOfItAndNoSleepAsNothing() {
        assertEquals(100, hoursOfNeed(day(today, asleep = 9.hours, target = 8.hours), emptyList()))
        assertNull(hoursOfNeed(day(today, asleep = null, target = 8.hours), emptyList()))
    }

    @Test
    fun theVerdictFollowsTheHoursAndNotTheScore() {
        assertEquals("You met your sleep need.", nightVerdict(score = 96, hours = 100))
        assertEquals("You slept long enough. Time awake or changing hours held the score down.", nightVerdict(score = 74, hours = 100))
        assertEquals("You fell short of your sleep need.", nightVerdict(score = 86, hours = 78))
    }
}

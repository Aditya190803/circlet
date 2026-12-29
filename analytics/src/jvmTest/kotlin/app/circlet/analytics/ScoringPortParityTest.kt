package app.circlet.analytics

import app.circlet.analytics.recovery.recoveryScore
import app.circlet.analytics.sleep.AlignedSeries
import app.circlet.analytics.sleep.SleepClockTimes
import app.circlet.analytics.sleep.SleepSegments
import app.circlet.analytics.sleep.finishSleep
import app.circlet.analytics.sleep.sleepConsistency
import app.circlet.analytics.strain.defaultZoneBounds
import app.circlet.analytics.strain.strainScoreFromSeries
import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.DaySummary
import app.circlet.core.Metric
import app.circlet.core.Profile
import app.circlet.core.Sex
import app.circlet.core.SleepKind
import app.circlet.core.SleepSession
import app.circlet.core.emptyDay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Five round synthetic vectors per changed score verifying exact parity between
 * the Kotlin engine and the reference Python fit formulas.
 */
class ScoringPortParityTest {
    @Test
    fun unifiedStrainMatchesFiveReferenceVectors() {
        fun series(vararg bouts: Pair<Int, Double>): List<Double> =
            bouts.flatMap { (mins, hr) -> List(mins) { hr } }

        assertEquals(0.0, strainScoreFromSeries(series(600 to 90.0), 60.0, 200.0).value!!, 1e-9)
        assertEquals(5.379279146580764, strainScoreFromSeries(series(30 to 120.0), 60.0, 200.0).value!!, 1e-9)
        assertEquals(10.521882368996895, strainScoreFromSeries(series(45 to 150.0), 60.0, 200.0).value!!, 1e-9)
        assertEquals(
            15.420654696194763,
            strainScoreFromSeries(series(15 to 130.0, 30 to 165.0, 15 to 125.0), 50.0, 190.0).value!!,
            1e-9,
        )
        assertEquals(21.0, strainScoreFromSeries(series(180 to 185.0), 50.0, 190.0).value!!, 1e-9)
    }

    @Test
    fun reserveZonesMatchFiveReferenceVectors() {
        val date = LocalDate(2026, 6, 1)
        fun bounds(maxHr: Int, rhr: Double) = defaultZoneBounds(
            Profile(null, 30, Sex.MALE, 175.0, 70.0, maxHr, emptyList()),
            date,
            List(14) { rhr },
        )
        assertEquals(listOf(116, 144, 158, 172, 186, 200), bounds(200, 60.0))
        assertEquals(listOf(106, 134, 148, 162, 176, 190), bounds(190, 50.0))
        assertEquals(listOf(108, 132, 144, 156, 168, 180), bounds(180, 60.0))
        assertEquals(listOf(110, 140, 155, 170, 185, 200), bounds(200, 50.0))
        assertEquals(listOf(107, 133, 146, 159, 172, 185), bounds(185, 55.0))
    }

    @Test
    fun sleepConsistencyMatchesFiveReferenceVectors() {
        val t = { a: Int, b: Int -> SleepClockTimes(a, b) }
        assertEquals(100.0, sleepConsistency(t(1380, 420), List(4) { t(1380, 420) })!!, 1e-9)
        assertEquals(88.26290887418992, sleepConsistency(t(15, 450), listOf(t(1425, 420)))!!, 1e-9)
        assertEquals(90.02088513289003, sleepConsistency(t(1380, 420), listOf(t(1380, 420), t(1410, 480)))!!, 1e-9)
        assertEquals(
            93.5285190708335,
            sleepConsistency(t(1410, 450), listOf(t(1380, 420), t(1395, 435), t(1410, 420)))!!,
            1e-9,
        )
        assertEquals(
            91.22986962818008,
            sleepConsistency(t(1400, 440), listOf(t(1320, 380), t(1380, 420), t(1420, 460), t(1390, 430)))!!,
            1e-9,
        )
    }

    @Test
    fun recoveryLogisticMatchesFiveReferenceVectors() {
        assertEquals(14.2317708051469, recoveryScore(-2.0), 1e-9)
        assertEquals(32.51313427973021, recoveryScore(-1.0), 1e-9)
        assertEquals(58.823191356316435, recoveryScore(0.0), 1e-9)
        assertEquals(80.7510148988188, recoveryScore(1.0), 1e-9)
        assertEquals(94.93757352039098, recoveryScore(2.5), 1e-9)
    }

    @Test
    fun sleepBaselineFloorMatchesFiveReferenceVectors() {
        val zone = TimeZone.UTC
        val today = LocalDate(2026, 6, 15)
        val seg = SleepSegments(
            series = AlignedSeries(emptyList(), emptyList(), emptyList(), emptyList(), worn = false),
            main = Metric.absent(AbsentReason.NO_SLEEP),
            naps = emptyList(),
        )
        fun baselineFor(age: Int, hoursSlept: Double): Duration {
            val history: List<DaySummary> = (21 downTo 1).map { ago ->
                val day = today.minus(ago, DateTimeUnit.DAY)
                val start = day.minus(1, DateTimeUnit.DAY).atTime(23, 0).toInstant(zone)
                val dur = hoursSlept.hours
                val session = SleepSession(
                    id = "main-$day",
                    kind = SleepKind.MAIN,
                    start = start,
                    end = start + dur,
                    epochs = emptyList(),
                    cycles = emptyList(),
                    latency = Duration.ZERO,
                    efficiency = Metric.of(90, Confidence.MEDIUM),
                    wakeEvents = emptyList(),
                    timeInBed = dur,
                    timeAsleep = dur,
                )
                emptyDay(day, AbsentReason.NOT_ENOUGH_DATA).copy(sleep = Metric.of(session, Confidence.MEDIUM))
            }
            val profile = Profile(null, age, Sex.MALE, 175.0, 70.0, null, emptyList())
            return finishSleep(seg, history, zone, today, profile).need.breakdown!!.baseline.value!!
        }
        assertEquals(8.0.hours, baselineFor(30, 6.0))
        assertEquals(8.0.hours, baselineFor(30, 7.5))
        assertEquals(8.5.hours, baselineFor(30, 8.5))
        assertEquals(9.5.hours, baselineFor(30, 10.0))
        assertEquals(9.0.hours, baselineFor(16, 8.0))
    }
}

package app.circlet.analytics

import app.circlet.analytics.fitness.vo2maxSubmaxEstimate
import app.circlet.analytics.insight.recommendedBedtime
import app.circlet.analytics.insight.recommendedBedtimeMinutes
import app.circlet.analytics.insight.tagCorrelations
import app.circlet.analytics.strain.AccelPoint
import app.circlet.analytics.strain.Calories
import app.circlet.analytics.strain.CalorieProfile
import app.circlet.analytics.strain.HeartRateZones
import app.circlet.analytics.strain.HrPoint
import app.circlet.analytics.strain.STRAIN_HRR_CUTOFF
import app.circlet.analytics.strain.ctlAtlTsb
import app.circlet.analytics.strain.minuteStrainLoad
import app.circlet.analytics.strain.sessionHrCeiling
import app.circlet.analytics.strain.strainCurveFromSeries
import app.circlet.analytics.strain.strainFromLoad
import app.circlet.analytics.strain.strainScoreFromSeries
import app.circlet.analytics.strain.targetStrain
import app.circlet.analytics.wellness.IllnessState
import app.circlet.analytics.wellness.illnessCusum
import app.circlet.analytics.workout.hrRecovery
import app.circlet.core.AbsentReason
import app.circlet.core.CorrelationMetric
import app.circlet.core.Metric
import app.circlet.core.emptyDay
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortedVectorsTest {
    @Test
    fun unifiedStrainStartsAtZeroIsMonotonicAndCappedAtTwentyOne() {
        val rhr = 60.0
        val hrMax = 200.0
        assertEquals(0.0, strainFromLoad(0.0), 0.0)
        assertEquals(0.0, strainFromLoad(-5.0), 0.0)
        assertEquals(0.0, strainFromLoad(Double.NaN), 0.0)
        assertEquals(21.0, strainFromLoad(1e9), 1e-9)

        // Below the HRR cutoff, resting and quiet living add zero load and strain stays 0.
        val quiet = dayHr(960, 85.0)
        assertEquals(0.0, strainScoreFromSeries(quiet, rhr, hrMax).value!!, 0.0)
        assertEquals(0.0, minuteStrainLoad(rhr + (STRAIN_HRR_CUTOFF - 0.01) * (hrMax - rhr), rhr, hrMax), 0.0)
        assertTrue(minuteStrainLoad(rhr + (STRAIN_HRR_CUTOFF + 0.01) * (hrMax - rhr), rhr, hrMax) > 0.0)

        val walk = strainScoreFromSeries(dayHr(960, 85.0, listOf(40 to 125.0)), rhr, hrMax).value!!
        val run = strainScoreFromSeries(dayHr(960, 85.0, listOf(45 to 150.0)), rhr, hrMax).value!!
        val hard = strainScoreFromSeries(dayHr(960, 85.0, listOf(60 to 165.0)), rhr, hrMax).value!!
        val extreme = strainScoreFromSeries(dayHr(960, 85.0, listOf(120 to 180.0)), rhr, hrMax).value!!
        assertTrue("walk=$walk run=$run hard=$hard", walk > 0.0 && walk < run && run < hard)
        assertTrue("hard=$hard extreme=$extreme", hard < extreme && extreme <= 21.0)
    }

    @Test
    fun strainCurveIsCumulativeAndMatchesFinalScore() {
        val rhr = 50.0
        val hrMax = 190.0
        val hr = List(120) { 65.0 } + List(45) { 150.0 } + List(735) { 65.0 }
        val curve = strainCurveFromSeries(hr, rhr, hrMax)!!
        assertEquals(900, curve.size)
        assertEquals(0.0, curve[119], 0.0)
        assertTrue(curve[164] > 0.0)
        for (i in 1 until curve.size) assertTrue(curve[i] >= curve[i - 1] - 1e-12)
        assertEquals(curve[164], curve.last(), 1e-12)
        assertEquals(strainScoreFromSeries(hr, rhr, hrMax).value!!, curve.last(), 1e-12)

        val short = strainCurveFromSeries(listOf(150.0, Double.NaN, 0.0, 150.0), rhr, hrMax)!!
        assertEquals(short[0], short[1], 0.0)
        assertEquals(short[0], short[2], 0.0)
        assertTrue(short[3] > short[0])
        assertNull(strainCurveFromSeries(hr, null, hrMax))
        assertNull(strainCurveFromSeries(hr, rhr, null))
        assertNull(strainCurveFromSeries(hr, 190.0, 190.0))
        assertNull(strainCurveFromSeries(listOf(0.0, Double.NaN), rhr, hrMax))
    }

    @Test
    fun strainScoreFromSeriesAbstainsOnMissingAnchorsOrUnwornSeries() {
        val hr = List(60) { 140.0 }
        assertFalse(strainScoreFromSeries(hr, null, 190.0).present)
        assertFalse(strainScoreFromSeries(hr, 60.0, null).present)
        assertFalse(strainScoreFromSeries(hr, 190.0, 180.0).present)
        assertFalse(strainScoreFromSeries(List(60) { 0.0 }, 60.0, 190.0).present)
        assertTrue(strainScoreFromSeries(hr, 60.0, 190.0).present)
    }

    @Test
    fun ctlAtlTsbLoadModel() {
        val steady = ctlAtlTsb(List(60) { 50.0 })
        assertTrue(steady.present)
        assertEquals(50.0, steady.value!!.ctl, 1.0)
        assertTrue(abs(steady.value!!.tsb) < 1.0)
        val spiked = ctlAtlTsb(List(60) { 50.0 } + 300.0)
        assertTrue(spiked.value!!.atl > spiked.value!!.ctl)
        assertTrue(spiked.value!!.tsb < 0)
        assertFalse(ctlAtlTsb(listOf(500.0)).present)
        assertTrue(ctlAtlTsb(listOf(500.0)).note.contains("need_baseline"))
        assertFalse(ctlAtlTsb(List(13) { 50.0 }).present)
        assertTrue(ctlAtlTsb(List(14) { 50.0 }).present)
        val faded = ctlAtlTsb(listOf(600.0) + List(20) { 0.0 })
        assertTrue(faded.value!!.ctl < 90.0)
        assertTrue(faded.value!!.atl < faded.value!!.ctl)
    }

    @Test
    fun zonesFollowTanakaEdges() {
        val set = HeartRateZones.zones(40.0)
        assertEquals("tanaka", set.source)
        assertEquals(180.0, set.maxHr, 1e-9)
        assertEquals(0, set.zoneNumber(89.9))
        assertEquals(1, set.zoneNumber(90.0))
        assertEquals(2, set.zoneNumber(108.0))
        assertEquals(5, set.zoneNumber(180.0))
        val points = listOf(110.0, 130.0, 150.0, 170.0, 190.0).mapIndexed { i, bpm ->
            HrPoint(i * 60_000.0, bpm)
        }
        val time = HeartRateZones.timeInZone(points, HeartRateZones.zonesFromMaxHr(200.0))!!
        val minutes = time.toRoundedMinuteMap()
        assertEquals(1, minutes.getValue("z1"))
        assertEquals(1, minutes.getValue("z2"))
        assertEquals(1, minutes.getValue("z3"))
        assertEquals(1, minutes.getValue("z4"))
        assertEquals(1, minutes.getValue("z5"))
        assertEquals(60.0, time.secondsInZone(1), 1e-6)
    }

    @Test
    fun caloriesMatchMifflinAndTheKeytelGate() {
        assertEquals(1780.0, Calories.mifflinBmrKcalDay(80.0, 180.0, 30.0, "male"), 1e-9)
        assertEquals(1614.0, Calories.mifflinBmrKcalDay(80.0, 180.0, 30.0, "female"), 1e-9)
        val textbook = CalorieProfile(80.0, 180.0, 30.0, "male")
        val rest = Calories.dailyEnergy(List(1440) { 70.0 }, textbook, 190.0, 60.0)!!
        assertEquals(0.0, rest.active, 1e-6)
        assertEquals(1780.0, rest.basal, 1.0)
        assertEquals(0.0, Calories.dailyEnergy(List(1440) { 111.0 }, textbook, 190.0, 60.0)!!.active, 1e-6)
        assertTrue(Calories.dailyEnergy(List(1440) { 111.0 }, textbook, 187.0, 60.0)!!.active > 0.0)
        val profile = CalorieProfile(70.0, 170.0, 30.0, "male")
        assertEquals(0.0, Calories.dailyEnergy(List(960) { 100.0 }, profile, 187.0, 60.0)!!.active, 1e-6)
        val mixed = List(915) { 100.0 } + List(45) { 145.0 }
        // Keytel gives 13.47 kcal a minute at 145 bpm; 67 % of reserve scales it to 11.54, less 1.12 basal.
        assertEquals(468.6, Calories.dailyEnergy(mixed, profile, 187.0, 60.0)!!.active, 1.0)
        assertEquals(106.68, Calories.activeGateHr(184.2, 55.0)!!, 0.01)
    }

    @Test
    fun observedCeilingHoldsOnlyWhileMoving() {
        val moving = run(0.0, 40, 180.0, 0.20)
        val held = sessionHrCeiling(moving.first, moving.second, "gen4")
        assertTrue(held.present)
        assertEquals(180.0, held.value!!.bpm, 0.0)
        assertTrue(held.value!!.heldSeconds >= 15)
        val spikedHr = moving.first.toMutableList()
        spikedHr[20] = HrPoint(spikedHr[20].tsMs, 205.0)
        val base = run(0.0, 40, 150.0, 0.20)
        val spiked = base.first.toMutableList()
        spiked[20] = HrPoint(spiked[20].tsMs, 205.0)
        assertEquals(150.0, sessionHrCeiling(spiked, base.second, "gen4").value!!.bpm, 0.0)
        val still = run(0.0, 40, 180.0, 0.001)
        val quiet = sessionHrCeiling(still.first, still.second, "gen4")
        assertFalse(quiet.present)
        assertTrue(quiet.note.contains("no_held_ceiling"))
        val mid = run(0.0, 40, 175.0, 0.06)
        assertFalse(sessionHrCeiling(mid.first, mid.second, "gen4").present)
        assertTrue(sessionHrCeiling(mid.first, mid.second, "gen5").present)
        for (id in listOf(null, "", "imported", "gen6")) {
            val refused = sessionHrCeiling(moving.first, moving.second, id)
            assertFalse(refused.present)
        }
    }

    @Test
    fun vo2maxGatesMatchTheClinicalVectors() {
        val run = vo2maxSubmaxEstimate(2.78, 150.0, 600, 55.0, 185.0)
        assertTrue(run.present)
        assertTrue(run.value!! in 30.0..70.0)
        assertTrue(run.confidence in 0.0..0.6)
        val graded = vo2maxSubmaxEstimate(2.78, 150.0, 600, 55.0, 185.0, 4.0)
        assertTrue(graded.present && graded.value!! > run.value!!)
        assertTrue(vo2maxSubmaxEstimate(1.4, 120.0, 600, 58.0, 180.0).present)
        assertTrue(vo2maxSubmaxEstimate(2.78, 150.0, 120, 55.0, 185.0).note.contains("too short"))
        assertTrue(vo2maxSubmaxEstimate(4.0, 179.0, 600, 55.0, 185.0).note.contains("%HRR band"))
        assertTrue(vo2maxSubmaxEstimate(1.2, 70.0, 600, 55.0, 185.0).note.contains("%HRR band"))
        assertTrue(vo2maxSubmaxEstimate(2.78, 90.0, 600, 75.0, 90.0).note.contains("unreliable"))
        assertFalse(vo2maxSubmaxEstimate(0.0, 150.0, 600, 55.0, 185.0).present)
    }

    @Test
    fun heartRateRecoveryVectors() {
        val hr = ArrayList<Int>()
        repeat(30) { hr.add(170) }
        val endIdx = hr.size - 1
        for (s in 1..70) hr.add((170 - (40.0 * s / 60.0)).toInt().coerceIn(40, 200))
        val drop = hrRecovery(hr, endIdx, 60)
        assertTrue(drop.present)
        assertEquals(170.0, drop.value!!.peakHr, 0.0)
        assertEquals(40.0, drop.value!!.dropBpm, 3.0)
        assertFalse(hrRecovery(List(100) { 165 }, 30, 60).present)

        val sparseHr = ArrayList<Int>()
        val sparseTs = ArrayList<Int>()
        var t = 0
        for (i in 0 until 30) {
            sparseHr.add(180 - i)
            sparseTs.add(t)
            t += 20
        }
        repeat(200) { i ->
            val bpm = 151 - i
            sparseHr.add(if (bpm < 100) 100 else bpm)
            sparseTs.add(t)
            t += 1
        }
        val sparse = hrRecovery(sparseHr, 29, tsSec = sparseTs, peakWindowSec = 30)
        assertTrue(sparse.present)
        assertEquals(152.0, sparse.value!!.peakHr, 0.0)
        assertEquals(41.0, sparse.value!!.dropBpm, 0.0)
        assertEquals(0.7, sparse.confidence, 1e-9)

        val denseHr = ArrayList<Int>()
        val denseTs = ArrayList<Int>()
        repeat(30) { i ->
            denseHr.add(170)
            denseTs.add(i)
        }
        for (s in 1..70) {
            denseHr.add((170 - (40.0 * s / 60.0)).toInt())
            denseTs.add(29 + s)
        }
        val dense = hrRecovery(denseHr, 29, tsSec = denseTs, peakWindowSec = 30)
        assertEquals(0.9, dense.confidence, 1e-9)

        val holeHr = ArrayList<Int>()
        val holeTs = ArrayList<Int>()
        repeat(30) { i ->
            holeHr.add(170)
            holeTs.add(i)
        }
        for (s in 1..120) {
            if (s in 56..79) continue
            holeHr.add((170 - 0.5 * s).toInt())
            holeTs.add(29 + s)
        }
        assertFalse(hrRecovery(holeHr, 29, tsSec = holeTs).present)
    }

    @Test
    fun targetStrainIsTheBandMidpoint() {
        assertEquals(2.5, targetStrain(30).score.value!!, 1e-9)
        assertEquals(7.5, targetStrain(50).score.value!!, 1e-9)
        assertEquals(11.5, targetStrain(70).score.value!!, 1e-9)
        assertEquals(15.5, targetStrain(90).score.value!!, 1e-9)
        assertNull(targetStrain(null).score.value)
        assertEquals(AbsentReason.NOT_ENOUGH_DATA, targetStrain(null).score.absentReason)
    }

    @Test
    fun bedtimeBacksOffFromASevenAmWake() {
        val minutes = recommendedBedtimeMinutes(8 * 3600.0, 7 * 60.0, 90.0)
        assertEquals(1326.666666, minutes.value!!.bedtimeMinOfDay, 1e-4)
        val zone = TimeZone.UTC
        val wake = LocalDate(2026, 6, 2)
        val bed = recommendedBedtime(8.hours, 90.0, zone, wake)!!
        val local = bed.toLocalDateTime(zone)
        assertEquals(wake.minus(1, DateTimeUnit.DAY), local.date)
        assertEquals(22, local.hour)
        assertNull(recommendedBedtime(8.hours, null, zone, wake))

        val slept = emptyDay(wake.minus(1, DateTimeUnit.DAY), AbsentReason.NOT_ENOUGH_DATA).copy(
            sleep = Metric.of(
                app.circlet.core.SleepSession(
                    id = "main",
                    kind = app.circlet.core.SleepKind.MAIN,
                    start = wake.minus(1, DateTimeUnit.DAY).atTime(23, 0).toInstant(zone),
                    end = wake.atTime(7, 0).toInstant(zone),
                    epochs = emptyList(),
                    cycles = emptyList(),
                    latency = Duration.ZERO,
                    efficiency = Metric.of(90, app.circlet.core.Confidence.HIGH),
                    wakeEvents = emptyList(),
                    timeInBed = 8.hours,
                    timeAsleep = 7.hours,
                ),
                app.circlet.core.Confidence.HIGH,
            ),
            sleepNeed = app.circlet.core.SleepNeed(Metric.of(8.hours, app.circlet.core.Confidence.MEDIUM), null),
        )
        val coach = app.circlet.analytics.insight.CircletInsight()
        val tonight = coach.recommendedBedtime(
            listOf(slept),
            zone,
            wake.minus(1, DateTimeUnit.DAY).atTime(18, 0).toInstant(zone),
        )
        assertEquals(bed, tonight)
        assertNull(coach.recommendedBedtime(listOf(emptyDay(wake, AbsentReason.NOT_ENOUGH_DATA)), zone, wake.atStartOfDayIn(zone)))
        val points = coach.trend(listOf(slept), app.circlet.core.MetricKind.STRAIN)
        assertEquals(1, points.size)
        assertEquals(slept.date, points.single().date)
    }

    @Test
    fun journalEffectIsTheMeanDifferenceOnceEachSideHasTwoDays() {
        val start = LocalDate(2026, 6, 1)
        val days = (0 until 6).map { offset ->
            val date = start.plus(offset, DateTimeUnit.DAY)
            val score = if (offset == 1 || offset == 2) 80 else 50
            emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).copy(
                recovery = emptyDay(date, AbsentReason.NOT_ENOUGH_DATA).recovery.copy(
                    score = Metric.of(score, app.circlet.core.Confidence.HIGH),
                ),
            )
        }
        val entries = (0 until 4).map { offset ->
            app.circlet.core.JournalEntry(
                start.plus(offset, DateTimeUnit.DAY),
                if (offset < 2) setOf("caffeine") else emptySet(),
                "",
            )
        }
        val rows = tagCorrelations(days, entries)
        val caffeine = rows.single { it.tagId == "caffeine" && it.metric == CorrelationMetric.RECOVERY }
        assertEquals(30.0, caffeine.effect.value!!, 1e-9)
        assertEquals(2, caffeine.daysWith)
        assertEquals(2, caffeine.daysWithout)
        val engine = app.circlet.analytics.insight.CircletInsight()
        val catalogue = listOf(
            app.circlet.core.JournalTag("caffeine", "caffeine", true),
            app.circlet.core.JournalTag("travel", "travel", false),
        )
        val fromEngine = engine.correlations(days, catalogue, entries)
        assertEquals(catalogue.size * CorrelationMetric.entries.size, fromEngine.size)
        val unused = fromEngine.single { it.tagId == "travel" && it.metric == CorrelationMetric.RECOVERY }
        assertNull(unused.effect.value)
        assertEquals(0, unused.daysWith)
        val thin = tagCorrelations(
            days,
            listOf(app.circlet.core.JournalEntry(start, setOf("alcohol"), "")),
        )
        val alcohol = thin.single { it.tagId == "alcohol" && it.metric == CorrelationMetric.RECOVERY }
        assertNull(alcohol.effect.value)
        assertEquals(AbsentReason.NOT_ENOUGH_DATA, alcohol.effect.absentReason)
    }

    @Test
    fun illnessCusumStaysGreenUntilTheBaselineExists() {
        val dates = (1..6).map { "2026-06-${it.toString().padStart(2, '0')}" }
        val days = illnessCusum(dates, List(6) { 55.0 })
        assertTrue(days.all { it.state == IllnessState.GREEN })
        assertTrue(days.last().need!!.contains("need_baseline"))
    }
}

private fun dayHr(totalMin: Int, quietHr: Double, bouts: List<Pair<Int, Double>> = emptyList()): List<Double> {
    val hr = MutableList(totalMin) { quietHr }
    var i = 0
    for ((mins, bpm) in bouts) {
        repeat(mins) {
            if (i < totalMin) hr[i++] = bpm
        }
    }
    return hr
}

private fun run(t0: Double, seconds: Int, bpm: Double, dev: Double): Pair<List<HrPoint>, List<AccelPoint>> {
    val hr = ArrayList<HrPoint>(seconds)
    val accel = ArrayList<AccelPoint>(seconds)
    for (i in 0 until seconds) {
        val t = t0 + i * 1000.0
        hr.add(HrPoint(t, bpm))
        accel.add(AccelPoint(t, 0.0, 0.0, 1.0 + dev))
    }
    return hr to accel
}

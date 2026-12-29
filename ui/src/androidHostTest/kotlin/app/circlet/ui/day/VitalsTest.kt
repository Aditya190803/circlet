package app.circlet.ui.day

import app.circlet.core.Confidence
import app.circlet.core.Metric
import app.circlet.core.MetricKind
import app.circlet.core.SkinTempFlag
import app.circlet.core.SkinTemperature
import app.circlet.core.SystemTimeSource
import app.circlet.core.fake.FakeCirclet
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.RangeStatus
import app.circlet.ui.state.today
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class VitalsTest {
    private fun vital(short: String, status: RangeStatus?) =
        Vital(MetricKind.HRV, short, short, Glyph.Pulse, "1".takeIf { status != null }, "ms", status, null)

    private val day = runBlocking { FakeCirclet(SystemTimeSource).observeDay(SystemTimeSource.today()).first() }

    private fun skin(value: SkinTemperature?) = vitals(day.copy(skinTemperature = value)).single { it.kind == MetricKind.SKIN_TEMPERATURE }

    @Test
    fun theSummaryCountsAndNamesTheOnesThatAreOut() {
        val two = summarise(listOf(vital("Resp", RangeStatus.IN), vital("RHR", RangeStatus.ABOVE), vital("HRV", RangeStatus.BELOW)))
        assertEquals("2 out of range", two.headline)
        assertEquals("RHR high, HRV low", two.detail)
    }

    @Test
    fun aVitalStillBeingLearnedIsNotOutOfRange() {
        val some = summarise(listOf(vital("Resp", RangeStatus.IN), vital("RHR", RangeStatus.IN), vital("Skin", RangeStatus.LEARNING), vital("HRV", null)))
        assertEquals(VitalsSummary("Within range", "2 in range, 1 still learning", RangeStatus.IN), some)
        assertEquals(RangeStatus.LEARNING, summarise(listOf(vital("RHR", RangeStatus.LEARNING))).status)
        assertNull(summarise(listOf(vital("RHR", null))).status)
        assertEquals("1 vital measured", summarise(listOf(vital("RHR", RangeStatus.IN))).detail)
    }

    @Test
    fun reasonsAreGivenOnlyForAVitalThatIsOut() {
        for (kind in vitals(day).map { it.kind }) {
            assertNull(commonReasons(kind, RangeStatus.IN))
            assertNull(commonReasons(kind, RangeStatus.LEARNING))
            assertNotNull(commonReasons(kind, RangeStatus.ABOVE))
            assertNotNull(commonReasons(kind, RangeStatus.BELOW))
        }
        assertNull(commonReasons(MetricKind.STRAIN, RangeStatus.ABOVE))
    }

    @Test
    fun skinTemperatureShowsTheDeviationWhenThereAreNoDegrees() {
        val gen4 = skin(SkinTemperature(Metric.of(-0.42, Confidence.MEDIUM), 12, SkinTempFlag.NORMAL))
        assertEquals("−0.4", gen4.shown)
        assertEquals("SD", gen4.unit)
        assertEquals(RangeStatus.IN, gen4.status)
        assertEquals("Your range −2.0 to +2.0", gen4.usual)
        assertEquals(RangeStatus.ABOVE, skin(SkinTemperature(Metric.of(2.4, Confidence.MEDIUM), 12, SkinTempFlag.NORMAL)).status)
    }

    @Test
    fun skinTemperatureShowsDegreesWhenTheyAreKnown() {
        val known = skin(SkinTemperature(Metric.of(0.4, Confidence.MEDIUM), 12, SkinTempFlag.NORMAL, importedCelsius = 34.21))
        assertEquals("34.2", known.shown)
        assertEquals("°C", known.unit)
        assertEquals("+0.4 SD from your usual", known.usual)
        assertNull(skin(null).status)
    }
}

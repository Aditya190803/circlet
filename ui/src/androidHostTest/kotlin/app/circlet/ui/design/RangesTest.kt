package app.circlet.ui.design

import app.circlet.core.MetricKind
import app.circlet.core.MetricReference
import app.circlet.core.ReferenceRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RangesTest {

    @Test
    fun rangeAxisIsUnitWhenNothingToShow() {
        assertEquals(RangeAxis(0.0, 1.0), rangeAxis(null))
        assertEquals(RangeAxis(0.0, 1.0), rangeAxis(null, null, null))
    }

    @Test
    fun rangeAxisPadsTenPercentOfSpan() {
        val axis = rangeAxis(50.0, ReferenceRange(40.0, 60.0))
        assertEquals(38.0, axis.low, 1e-9)
        assertEquals(62.0, axis.high, 1e-9)
    }

    @Test
    fun rangeAxisIncludesValueOutsideBands() {
        val axis = rangeAxis(100.0, ReferenceRange(40.0, 60.0), null)
        assertEquals(34.0, axis.low, 1e-9)
        assertEquals(106.0, axis.high, 1e-9)
    }

    @Test
    fun rangeAxisPadsOneUnitForZeroSpan() {
        val axis = rangeAxis(5.0, ReferenceRange(5.0, 5.0))
        assertEquals(4.0, axis.low, 1e-9)
        assertEquals(6.0, axis.high, 1e-9)
    }

    @Test
    fun fractionClampsToBar() {
        val axis = RangeAxis(0.0, 10.0)
        assertEquals(0f, axis.fraction(-5.0), 1e-6f)
        assertEquals(0.5f, axis.fraction(5.0), 1e-6f)
        assertEquals(1f, axis.fraction(50.0), 1e-6f)
    }

    @Test
    fun aReadingWithoutABandIsStillBeingLearnedNotOut() {
        assertNull(rangeStatus(null, ReferenceRange(1.0, 2.0), 0))
        assertEquals(RangeStatus.LEARNING, rangeStatus(1.5, null, 0))
    }

    @Test
    fun rangeStatusJudgesTheNumbersAsShown() {
        val band = ReferenceRange(54.3, 57.6)
        assertEquals(RangeStatus.IN, rangeStatus(58.0, band, 0))
        assertEquals(RangeStatus.ABOVE, rangeStatus(58.0, band, 1))
        assertEquals(RangeStatus.IN, rangeStatus(53.6, band, 0))
        assertEquals(RangeStatus.BELOW, rangeStatus(53.4, band, 0))
        assertEquals(RangeStatus.ABOVE, rangeStatus(58.6, band, 0))
    }

    @Test
    fun forKindFindsMatchingReference() {
        val hrv = reference(MetricKind.HRV)
        val rhr = reference(MetricKind.RESTING_HEART_RATE)
        val refs = listOf(hrv, rhr)
        assertEquals(hrv, refs.forKind(MetricKind.HRV))
        assertEquals(rhr, refs.forKind(MetricKind.RESTING_HEART_RATE))
        assertNull(refs.forKind(MetricKind.STRAIN))
        assertNull(emptyList<MetricReference>().forKind(MetricKind.HRV))
    }

    @Test
    fun signedDeviationUsesSignAndNoUnit() {
        assertEquals("+1.2", 1.23.signedDeviation())
        assertEquals("−0.5", (-0.5).signedDeviation())
        assertEquals("+0", 0.0.signedDeviation(0))
    }

    @Test
    fun aBandOnAFixedScaleStopsAtItsTop() {
        val wide = ReferenceRange(80.0, 102.0)
        assertEquals(ReferenceRange(80.0, 100.0), reference(MetricKind.RECOVERY).copy(personal = wide).shownBand())
        assertEquals(ReferenceRange(12.0, 21.0), reference(MetricKind.STRAIN).copy(personal = ReferenceRange(12.0, 22.5)).shownBand())
        assertEquals(wide, reference(MetricKind.HRV).copy(personal = wide).shownBand())
        assertNull(reference(MetricKind.RECOVERY).copy(personal = null).shownBand())
    }

    private fun reference(kind: MetricKind) = MetricReference(
        kind = kind,
        personal = ReferenceRange(40.0, 60.0),
        personalDays = 14,
        ideal = null,
        idealLabel = null,
        idealSource = null,
        higherIsBetter = null,
    )
}

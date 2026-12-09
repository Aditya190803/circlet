package app.circlet.core

import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class DecimalsTest {
    private fun javaFormat(value: Double, digits: Int) = String.format(Locale.ROOT, "%.${digits}f", value)

    @Test fun matchesJavaFormatterOnTiesAndEdges() {
        val values = listOf(
            37.12345665, -37.12345665, 0.0, -0.0, 0.00000005, -0.00000005, 9.99999995, 179.99999999,
            1e-9, 1.5e-7, 123456789.123456789, 1e21, 2.5, 0.5, 1.0E-5, -1.25e-8, 89.9999999500001,
        )
        for (v in values) for (d in listOf(0, 1, 3, 7)) {
            assertEquals("$v to $d places", javaFormat(v, d), roundHalfUp(v.toString(), d))
        }
    }

    @Test fun matchesJavaFormatterOnRandomCoordinates() {
        val random = Random(42)
        repeat(200_000) {
            val v = (random.nextDouble() * 360.0 - 180.0).let { x -> if (it % 3 == 0) Math.round(x * 1e8) / 1e8 else x }
            assertEquals("$v", javaFormat(v, 7), roundHalfUp(v.toString(), 7))
        }
    }

    @Test fun gpxKeepsTheJavaRounding() {
        val gpx = Route.gpx("run", listOf(RoutePoint(epochMs = 0, lat = 37.12345665, lon = -122.0, accuracyM = 5.0)))
        assertEquals(true, gpx.contains("lat=\"37.1234567\" lon=\"-122.0000000\""))
    }
}

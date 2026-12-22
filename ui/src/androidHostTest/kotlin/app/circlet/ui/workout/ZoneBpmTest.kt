package app.circlet.ui.workout

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoneBpmTest {
    @Test
    fun rangesMeetWithoutOverlapping() {
        val bounds = listOf(114, 140, 153, 165, 178, 190)
        assertEquals(
            listOf("under 114 bpm", "114–139 bpm", "140–152 bpm", "153–164 bpm", "165–177 bpm", "178+ bpm"),
            (0..5).map { zoneBpm(it, bounds) },
        )
        assertEquals(1, zoneAt(139, bounds))
        assertEquals(2, zoneAt(140, bounds))
    }
}

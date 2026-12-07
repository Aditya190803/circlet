package app.circlet.ui.day

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.SleepSession
import app.circlet.ui.design.Card
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.body
import app.circlet.ui.design.hoursMinutes
import java.time.Duration
import java.time.Instant

/** How soon after falling asleep the heart reached its slowest, and whether that was in the first half of the night. */
data class HeartSettle(val afterSleep: Duration, val early: Boolean)

/** Null when [lowestAt] falls outside the night. */
fun heartSettle(sleep: SleepSession, lowestAt: Instant?): HeartSettle? {
    if (lowestAt == null || lowestAt < sleep.start || lowestAt > sleep.end) return null
    val half = sleep.start.plus(Duration.between(sleep.start, sleep.end).dividedBy(2))
    return HeartSettle(Duration.between(sleep.start, lowestAt), lowestAt <= half)
}

/**
 * Oura's recovery index: a heart that reaches its slowest early in the night has had the rest of
 * the night to recover; one that only settles near morning was still working off the day.
 */
@Composable
fun HeartSettleCard(sleep: SleepSession, lowestAt: Instant?) {
    val settle = heartSettle(sleep, lowestAt) ?: return
    val format = LocalTimeFormat.current
    Card("Recovery index") {
        StatRow("Lowest heart rate", format.time(lowestAt!!))
        StatRow("After falling asleep", hoursMinutes(settle.afterSleep.toMinutes().toInt()))
        Spacer(Modifier.height(8.dp))
        Text(
            if (settle.early) {
                "Your heart settled in the first half of the night, leaving the rest of it for recovery."
            } else {
                "Your heart only settled in the second half of the night. A late meal, alcohol or a hard evening session can do this."
            },
            style = body(13.sp, if (settle.early) Palette.White else Palette.Dim),
        )
    }
}

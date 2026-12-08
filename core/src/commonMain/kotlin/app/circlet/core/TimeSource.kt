package app.circlet.core

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * The clock seam. Pure modules take a [TimeSource]; they do not read the system clock.
 * [now] is an instant on the UTC timeline. [zone] is the zone used to decide local dates.
 */
interface TimeSource {
    fun now(): Instant
    fun zone(): TimeZone
}

/** The device clock. Only the application edge should construct this. */
object SystemTimeSource : TimeSource {
    override fun now(): Instant = Clock.System.now()
    override fun zone(): TimeZone = TimeZone.currentSystemDefault()
}

/**
 * A clock tests and the demo backend can move.
 * [advance] is the only way the instant changes.
 */
class ManualTimeSource(
    start: Instant,
    private val timeZone: TimeZone,
) : TimeSource {
    var instant: Instant = start
        private set

    fun advance(by: Duration) {
        instant += by
    }

    override fun now(): Instant = instant
    override fun zone(): TimeZone = timeZone
}

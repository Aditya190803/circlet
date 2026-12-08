package app.circlet.strap.sync

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

// Ported from OpenStrap edge/lib/sync/sync_policy.dart — BackfillPolicy.
// Manual and the connect drain are not floored. A strap prompt waits 90 seconds.
// Opening the app asks again after 60 seconds. The 15 minute periodic drain allows 30 seconds of timer slack.
enum class DrainTrigger {
    MANUAL,
    CONNECT,
    PROMPT,
    PERIODIC,
    FOREGROUND,
}

object DrainSchedule {
    private val PROMPT_FLOOR: Duration = 90.seconds
    private val PERIODIC: Duration = 15.minutes
    private val PERIODIC_SLACK: Duration = 30.seconds
    private val FOREGROUND_FLOOR: Duration = 60.seconds

    fun due(trigger: DrainTrigger, now: Instant, lastStart: Instant?): Boolean {
        if (trigger == DrainTrigger.MANUAL || trigger == DrainTrigger.CONNECT) return true
        if (lastStart == null) return true
        val elapsed = now - lastStart
        return when (trigger) {
            DrainTrigger.PROMPT -> elapsed >= PROMPT_FLOOR
            DrainTrigger.PERIODIC -> elapsed >= PERIODIC - PERIODIC_SLACK
            DrainTrigger.FOREGROUND -> elapsed >= FOREGROUND_FLOOR
            DrainTrigger.MANUAL, DrainTrigger.CONNECT -> true
        }
    }
}

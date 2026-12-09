package app.circlet.ui.day

import kotlin.time.Instant

// java.time's truncatedTo: down to the whole unit, toward the past.
internal actual fun Instant.truncateToMinutes(): Instant = Instant.fromEpochSeconds(epochSeconds.floorDiv(60L) * 60L)

internal actual fun Instant.truncateToSeconds(): Instant = Instant.fromEpochSeconds(epochSeconds)

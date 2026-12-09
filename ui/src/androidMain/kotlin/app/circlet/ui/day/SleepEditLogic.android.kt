package app.circlet.ui.day

import java.time.temporal.ChronoUnit
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant

internal actual fun Instant.truncateToMinutes(): Instant = toJavaInstant().truncatedTo(ChronoUnit.MINUTES).toKotlinInstant()

internal actual fun Instant.truncateToSeconds(): Instant = toJavaInstant().truncatedTo(ChronoUnit.SECONDS).toKotlinInstant()

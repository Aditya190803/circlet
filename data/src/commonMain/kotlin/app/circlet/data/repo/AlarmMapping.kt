package app.circlet.data.repo

import app.circlet.core.StrapAlarm
import app.circlet.data.db.AlarmEntity
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber

internal fun AlarmEntity.toAlarm(): StrapAlarm = StrapAlarm(
    id = id,
    time = LocalTime.parse(time),
    weekdays = if (weekdays.isBlank()) {
        emptySet()
    } else {
        weekdays.split(",").map { DayOfWeek.valueOf(it) }.toSet()
    },
    smartWake = smartWakeMillis.milliseconds,
    enabled = enabled,
)

internal fun StrapAlarm.toEntity(): AlarmEntity = AlarmEntity(
    id = id,
    time = time.toString(),
    weekdays = weekdays.sortedBy { it.isoDayNumber }.joinToString(",") { it.name },
    smartWakeMillis = smartWake.inWholeMilliseconds,
    enabled = enabled,
)

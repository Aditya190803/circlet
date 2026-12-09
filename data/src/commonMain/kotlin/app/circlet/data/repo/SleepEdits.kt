package app.circlet.data.repo

import app.circlet.core.SleepEdit
import app.circlet.data.db.SleepEditEntity
import kotlin.time.Instant

internal fun SleepEditEntity.toEdit(): SleepEdit = SleepEdit(
    start = startEpoch?.let(Instant::fromEpochSeconds),
    end = endEpoch?.let(Instant::fromEpochSeconds),
    deleted = deleted,
    rejectedNaps = rejectedNaps.split(',').mapNotNull { it.toLongOrNull() }.map(Instant::fromEpochSeconds).toSet(),
)

internal fun SleepEdit.toEntity(date: String): SleepEditEntity {
    val window = window
    return SleepEditEntity(
        date = date,
        startEpoch = window?.first?.epochSeconds,
        endEpoch = window?.second?.epochSeconds,
        deleted = deleted,
        rejectedNaps = rejectedNaps.map { it.epochSeconds }.sorted().joinToString(","),
    )
}

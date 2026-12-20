package app.circlet.data.repo

import app.circlet.core.AddedNap
import app.circlet.core.SleepEdit
import app.circlet.data.db.SleepEditEntity
import kotlin.time.Instant

internal fun SleepEditEntity.toEdit(): SleepEdit = SleepEdit(
    start = startEpoch?.let(Instant::fromEpochSeconds),
    end = endEpoch?.let(Instant::fromEpochSeconds),
    deleted = deleted,
    rejectedNaps = rejectedNaps.split(',').mapNotNull { it.toLongOrNull() }.map(Instant::fromEpochSeconds).toSet(),
    addedNaps = addedNaps.split(',').mapNotNull { pair ->
        val start = pair.substringBefore(':').toLongOrNull()
        val end = pair.substringAfter(':', "").toLongOrNull()
        if (start == null || end == null || end <= start) null
        else AddedNap(Instant.fromEpochSeconds(start), Instant.fromEpochSeconds(end))
    },
)

internal fun SleepEdit.toEntity(date: String): SleepEditEntity {
    val window = window
    return SleepEditEntity(
        date = date,
        startEpoch = window?.first?.epochSeconds,
        endEpoch = window?.second?.epochSeconds,
        deleted = deleted,
        rejectedNaps = rejectedNaps.map { it.epochSeconds }.sorted().joinToString(","),
        addedNaps = addedNaps.sortedBy { it.start }.joinToString(",") { "${it.start.epochSeconds}:${it.end.epochSeconds}" },
    )
}

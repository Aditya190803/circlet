package app.circlet.data.repo

import app.circlet.core.Metric
import app.circlet.core.DaySummary
import app.circlet.data.codec.DayCodec
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate

/**
 * Stored days without their minute-by-minute curves, kept in memory so a year of trends opens at once.
 * A day is read again only when it was computed after the copy here was made.
 */
internal class DayFigures(private val store: Store) {
    private class Kept(val computedAtMillis: Long, val day: DaySummary)

    private val gate = Mutex()
    private var generation = store.generation.value
    private val kept = HashMap<String, Kept>()

    /** The stored days from [from] to [to], oldest first. A date with no stored day is left out. */
    suspend fun range(from: LocalDate, to: LocalDate): List<DaySummary> = gate.withLock {
        store.io {
            if (generation != store.generation.value) {
                kept.clear()
                generation = store.generation.value
            }
            val stamps = store.database.days().stamps(from.toString(), to.toString()).sortedBy { it.date }
            val missing = stamps.filter { kept[it.date]?.computedAtMillis != it.computedAtMillis }
            // One query per stretch: a month of days comes back in one read instead of thirty.
            for (batch in missing.chunked(BATCH)) {
                for (row in store.database.days().range(batch.first().date, batch.last().date)) {
                    val day = runCatching { DayCodec.decode(row.payload) }.getOrNull() ?: continue
                    kept[row.date] = Kept(row.computedAtMillis, day.withoutCurves())
                }
            }
            stamps.mapNotNull { kept[it.date]?.day }
        }
    }

    private companion object {
        const val BATCH = 30
    }
}

private fun DaySummary.withoutCurves(): DaySummary = copy(
    sleep = sleep.value?.let { Metric.of(it.copy(epochs = emptyList()), sleep.confidence) } ?: sleep,
    stress = stress.copy(timeline = emptyList()),
    activities = emptyList(),
    heartRateByMinute = emptyList(),
)

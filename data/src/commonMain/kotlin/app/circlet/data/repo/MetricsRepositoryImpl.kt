package app.circlet.data.repo

import kotlinx.datetime.atStartOfDayIn
import kotlin.time.Instant
import app.circlet.core.typicalSlots
import app.circlet.core.TYPICAL_DAYS
import app.circlet.core.Profile
import app.circlet.core.Activity
import app.circlet.data.db.inTransaction
import app.circlet.data.importer.IMPORTED_ALGORITHM_VERSION
import app.circlet.core.CoreError
import app.circlet.core.DaySummary
import app.circlet.core.Healthspan
import app.circlet.core.HEALTHSPAN_LOOKBACK_DAYS
import app.circlet.core.HrvSpotCheck
import app.circlet.core.MetricKind
import app.circlet.core.MetricsRepository
import app.circlet.core.Outcome
import app.circlet.core.PersonalRecord
import app.circlet.core.SLEEP_DEBT_WINDOW_DAYS
import app.circlet.core.SleepEdit
import app.circlet.core.TrendPoint
import app.circlet.core.TrendRange
import app.circlet.core.WeeklyRecap
import app.circlet.core.rejectedSleepEdit
import app.circlet.data.codec.ProfileCodec
import app.circlet.data.codec.SpotCodec
import app.circlet.data.codec.defaultProfile
import app.circlet.data.pipeline.RecomputePipeline
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** The window the day engine takes its own strain baseline from. */
private const val STRAIN_HISTORY_DAYS = 60

internal class MetricsRepositoryImpl(
    private val store: Store,
    private val pipeline: RecomputePipeline,
) : MetricsRepository {
    private val figures = DayFigures(store)

    override fun observeDay(date: LocalDate): Flow<DaySummary> = store.generation.flatMapLatest {
        flow {
            noteStale(date)
            emitAll(
                combine(
                    store.database.days().observe(date.toString()),
                    store.database.activities().observe(date.toString()),
                ) { row, activities -> assemble(date, row, activities) },
            )
        }
    }.distinctUntilChanged()

    override fun observeRange(from: LocalDate, to: LocalDate): Flow<List<DaySummary>> {
        if (to < from) return flowOf(emptyList())
        return store.generation.flatMapLatest {
            flow {
                var date = from
                while (date <= to) {
                    noteStale(date)
                    date = date.plus(1, DateTimeUnit.DAY)
                }
                emitAll(
                    combine(
                        store.database.days().observeRange(from.toString(), to.toString()),
                        store.database.activities().observeRange(from.toString(), to.toString()),
                    ) { dayRows, activityRows ->
                        val days = dayRows.associateBy { it.date }
                        val activities = activityRows.groupBy { it.localDate }
                        buildList {
                            var current = from
                            while (current <= to) {
                                val iso = current.toString()
                                add(assemble(current, days[iso], activities[iso].orEmpty()))
                                current = current.plus(1, DateTimeUnit.DAY)
                            }
                        }
                    },
                )
            }
        }.distinctUntilChanged()
    }

    override fun observeHalfHours(date: LocalDate, metric: MetricKind): Flow<List<Double?>> = observeDay(date).map { day ->
        val history = if (metric == MetricKind.STRAIN) {
            loadRange(date.minus(STRAIN_HISTORY_DAYS, DateTimeUnit.DAY), date.minus(1, DateTimeUnit.DAY))
        } else {
            emptyList()
        }
        val profile = profile()
        store.io {
            val steps = if (metric == MetricKind.STEPS) store.readSteps(date) else emptyList()
            store.insightEngine.halfHours(metric, day, history, profile, steps, store.time.zone())
        }
    }

    override suspend fun typicalHalfHours(date: LocalDate, metric: MetricKind): Outcome<List<Double?>> = storage {
        val first = date.minus(TYPICAL_DAYS, DateTimeUnit.DAY)
        val history = if (metric == MetricKind.STRAIN) STRAIN_HISTORY_DAYS else 0
        val stored = loadRange(first.minus(history, DateTimeUnit.DAY), date.minus(1, DateTimeUnit.DAY))
        val profile = profile()
        store.io {
            val split = stored.filter { it.date >= first }.map { day ->
                val steps = if (metric == MetricKind.STEPS) store.readSteps(day.date) else emptyList()
                val earlier = if (history == 0) emptyList() else stored.filter { it.date < day.date }
                store.insightEngine.halfHours(metric, day, earlier, profile, steps, store.time.zone())
            }
            Outcome.Ok(typicalSlots(split))
        }
    }

    override fun observeTrend(metric: MetricKind, from: LocalDate, to: LocalDate): Flow<List<TrendPoint>> =
        observeDay(to).map {
            val first = if (metric == MetricKind.SLEEP_DEBT) from.minus(SLEEP_DEBT_WINDOW_DAYS - 1L, DateTimeUnit.DAY) else from
            store.insightEngine.trend(figures.range(first, to), metric).filter { it.date >= from }
        }

    override fun observeActivities(): Flow<List<Activity>> = store.generation.flatMapLatest {
        store.database.activities().observeVisible().map { rows -> rows.mapNotNull { it.visibleActivity() } }
    }

    override fun observeMoments(date: LocalDate): Flow<List<Instant>> = store.generation.flatMapLatest {
        val zone = store.time.zone()
        store.database.strapEvents().observeMoments(
            date.atStartOfDayIn(zone).toEpochMilliseconds(),
            date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds(),
        ).map { rows -> rows.map { Instant.fromEpochMilliseconds(it.atMillis) } }
    }

    private suspend fun profile(): Profile =
        store.io { store.database.profile().get()?.let { ProfileCodec.decode(it.payload) } } ?: defaultProfile()

    override suspend fun trend(metric: MetricKind, range: TrendRange): Outcome<List<TrendPoint>> = storage {
        val today = store.time.now().toLocalDateTime(store.time.zone()).date
        val from = today.minus(range.days - 1, DateTimeUnit.DAY)
        settle()
        val historyFrom = if (metric == MetricKind.SLEEP_DEBT) from.minus(SLEEP_DEBT_WINDOW_DAYS - 1L, DateTimeUnit.DAY) else from
        Outcome.Ok(store.insightEngine.trend(loadRange(historyFrom, today), metric).filter { it.date >= from })
    }

    override suspend fun records(): Outcome<List<PersonalRecord>> = storage {
        settle()
        Outcome.Ok(store.insightEngine.records(loadStoredDays()))
    }

    override suspend fun weeklyRecap(weekStart: LocalDate): Outcome<WeeklyRecap> {
        if (weekStart.dayOfWeek != DayOfWeek.MONDAY) {
            return Outcome.Err(CoreError.Invalid("week starts on Monday"))
        }
        return storage {
            settle()
            Outcome.Ok(store.insightEngine.weeklyRecap(weekStart, loadRange(weekStart, weekStart.plus(6, DateTimeUnit.DAY))))
        }
    }

    override suspend fun healthspan(): Outcome<Healthspan> = storage {
        val today = store.time.now().toLocalDateTime(store.time.zone()).date
        settle()
        val profile = profile()
        val days = loadRange(today.minus(HEALTHSPAN_LOOKBACK_DAYS.toLong(), DateTimeUnit.DAY), today.minus(1, DateTimeUnit.DAY))
        Outcome.Ok(store.insightEngine.healthspan(days, profile, today))
    }

    override fun observeSpotChecks(date: LocalDate): Flow<List<HrvSpotCheck>> = store.generation.flatMapLatest {
        store.database.spotChecks().observe(date.toString()).map { rows ->
            rows.map { SpotCodec.decode(it.payload) }
        }
    }

    override fun observeSleepEdit(date: LocalDate): Flow<SleepEdit?> =
        store.database.sleepEdits().observe(date.toString()).map { it?.toEdit() }.distinctUntilChanged()

    override suspend fun saveSleepEdit(date: LocalDate, edit: SleepEdit?): Outcome<Unit> {
        val rejected = edit?.let { rejectedSleepEdit(it, store.time.now()) }
        if (rejected != null) return Outcome.Err(CoreError.Invalid(rejected))
        val window = edit?.window
        return storage {
            val zone = store.time.zone()
            val iso = date.toString()
            store.lock.withLock {
                store.io {
                    store.database.inTransaction {
                        val dao = store.database.sleepEdits()
                        val previous = dao.get(iso)?.toEdit()?.window
                        if (edit == null || edit.isEmpty) dao.delete(iso) else dao.upsert(edit.toEntity(iso))
                        val touchedDates = (previous?.toList().orEmpty() + window?.toList().orEmpty())
                            .map { it.toLocalDateTime(zone).date.toString() }.toSet() + iso
                        val earliest = touchedDates.min()
                        val laterDates = store.database.days().range(earliest, "9999-12-31")
                            .filter { it.algorithmVersion != IMPORTED_ALGORITHM_VERSION }
                            .map { it.date }
                        (touchedDates + laterDates).forEach { store.database.dirty().mark(it) }
                    }
                }
            }
            pipeline.nudge()
            Outcome.Ok(Unit)
        }
    }

    internal suspend fun noteStale(date: LocalDate) {
        val iso = date.toString()
        val stale = store.io {
            val row = store.database.days().get(iso)
            row != null && row.algorithmVersion != IMPORTED_ALGORITHM_VERSION &&
                row.algorithmVersion != store.dayEngine.algorithmVersion
        }
        if (stale) pipeline.markStale()
        val dirty = stale || store.io { store.database.dirty().generation(iso) != null }
        if (dirty) pipeline.nudge()
    }

    /**
     * Mark every version-mismatched row dirty, then compute the oldest dirty day first.
     * All of them, not just the asked range: a day's baselines read the days before it, so
     * recomputing a recent day ahead of its stale predecessors would freeze stale baselines into it.
     */
    internal suspend fun settle() {
        pipeline.markStale()
        pipeline.recomputeDirty()
    }

    internal suspend fun loadRange(from: LocalDate, to: LocalDate): List<DaySummary> {
        if (to < from) return emptyList()
        return store.io {
            val rows = store.database.days().range(from.toString(), to.toString()).associateBy { it.date }
            val activities = store.database.activities().range(from.toString(), to.toString()).groupBy { it.localDate }
            buildList {
                var date = from
                while (date <= to) {
                    add(assemble(date, rows[date.toString()], activities[date.toString()].orEmpty()))
                    date = date.plus(1, DateTimeUnit.DAY)
                }
            }
        }
    }

    internal suspend fun loadStoredDays(): List<DaySummary> = store.io {
        val activities = store.database.activities().all().groupBy { it.localDate }
        store.database.days().all().map { row ->
            assemble(LocalDate.parse(row.date), row, activities[row.date].orEmpty())
        }
    }
}

internal suspend inline fun <T> storage(block: suspend () -> Outcome<T>): Outcome<T> = try {
    block()
} catch (error: Exception) {
    Outcome.Err(CoreError.Storage(error.message ?: "storage failed"))
}

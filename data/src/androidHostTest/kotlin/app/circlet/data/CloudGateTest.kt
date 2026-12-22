package app.circlet.data

import app.circlet.data.db.openMemoryDatabase
import app.circlet.core.emptyDay
import app.circlet.core.StepReading
import app.circlet.core.Profile
import app.circlet.core.MetricKind
import app.circlet.core.InsightEngine
import app.circlet.core.HALF_HOURS_PER_DAY
import app.circlet.core.DaySummary
import app.circlet.core.DayInput
import app.circlet.core.DayEngine
import app.circlet.core.AbsentReason
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.circlet.core.CloudSyncController
import app.circlet.core.HALF_HOUR_KINDS
import app.circlet.core.NoCloudSync
import app.circlet.core.RecordShelf
import app.circlet.core.SystemTimeSource
import app.circlet.data.health.UnavailableHealthGateway
import app.circlet.data.repo.AndroidPlatformDataHooks
import app.circlet.data.repo.CloudBridge
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cloud copy lets one storage call in at a time, so a call nested in another must not wait for itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CloudGateTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private class OneAtATime : CloudBridge {
        private val gate = Mutex()
        override val controller: CloudSyncController = NoCloudSync
        override val needsRestore = false
        override var onReload: suspend () -> Unit = {}
        override suspend fun initialize() = Unit
        override suspend fun <T> local(block: suspend () -> T): T = gate.withLock { block() }
        override suspend fun ensureSamples(date: LocalDate, zone: TimeZone) = true
        override suspend fun loadForExport() = Unit
        override fun startWorker() = Unit
    }

    private object EmptyDays : DayEngine {
        override val algorithmVersion = 1
        override fun computeDay(input: DayInput) = emptyDay(input.date, AbsentReason.NOT_ENOUGH_DATA)
    }

    private object EmptySlots : InsightEngine by QuietInsights() {
        override fun halfHours(
            metric: MetricKind,
            day: DaySummary,
            history: List<DaySummary>,
            profile: Profile,
            phoneSteps: List<StepReading>,
            zone: TimeZone,
        ): List<Double?> = List(HALF_HOURS_PER_DAY) { null }
    }

    @Test
    fun everyReadFinishesBehindTheCloudGate() = runBlocking<Unit> {
        val data = openDataModule(
            database = openMemoryDatabase(context),
            platform = AndroidPlatformDataHooks(context),
            health = UnavailableHealthGateway,
            dayEngine = EmptyDays,
            insightEngine = EmptySlots,
            time = SystemTimeSource,
            startPipeline = false,
            cloud = OneAtATime(),
        )
        try {
            withTimeout(20_000) {
                data.awaitReady()
                val today = SystemTimeSource.now().toLocalDateTime(SystemTimeSource.zone()).date
                for (kind in HALF_HOUR_KINDS) {
                    data.metrics.observeHalfHours(today, kind).first()
                    data.metrics.typicalHalfHours(today, kind)
                    data.metrics.observeTrend(kind, today.minus(30, DateTimeUnit.DAY), today).first()
                }
                data.records.put(RecordShelf.CYCLE, today.toString(), "1")
                data.records.observe(RecordShelf.CYCLE).first()
                data.portability.readHealthConnect()
            }
        } finally {
            data.close()
        }
    }
}

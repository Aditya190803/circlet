package app.circlet

import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import app.circlet.core.UserRecords
import app.circlet.core.MemoryRecords
import app.circlet.core.AlarmController
import app.circlet.core.DataPortability
import app.circlet.core.JournalRepository
import app.circlet.core.MetricsRepository
import app.circlet.core.OnboardingState
import app.circlet.core.PercentOfMaxZones
import app.circlet.core.ProfileRepository
import app.circlet.core.SettingsRepository
import app.circlet.core.NoSyncDiagnostics
import app.circlet.core.StrapController
import app.circlet.core.SyncDiagnostics
import app.circlet.core.TimeSource
import app.circlet.core.WorkoutController
import app.circlet.core.ZoneDefaults
import app.circlet.core.fake.FakeCirclet

/**
 * The one place the app's dependencies are bound.
 * View models take these core interfaces and nothing else, so swapping the backend
 * means changing the host's binding and no screen.
 */
class AppContainer(
    val time: TimeSource,
    val metrics: MetricsRepository,
    val strap: StrapController,
    val alarms: AlarmController,
    val workouts: WorkoutController,
    val journal: JournalRepository,
    val profile: ProfileRepository,
    val settings: SettingsRepository,
    val portability: DataPortability,
    val onboarding: OnboardingState,
    val zoneDefaults: ZoneDefaults = PercentOfMaxZones,
    val diagnostics: SyncDiagnostics = NoSyncDiagnostics,
    val cloud: app.circlet.core.CloudSyncController = app.circlet.core.NoCloudSync,
    val records: UserRecords = MemoryRecords(),
) {
    /** Work that has to finish after the screen that asked for it has closed. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    companion object {
        /** A container over one [FakeCirclet], which implements every core interface. */
        fun of(fake: FakeCirclet, time: TimeSource): AppContainer = AppContainer(
            time = time,
            metrics = fake,
            strap = fake,
            alarms = fake,
            workouts = fake,
            journal = fake,
            profile = fake,
            settings = fake,
            portability = fake,
            onboarding = fake,
        )
    }
}

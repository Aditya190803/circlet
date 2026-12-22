package app.circlet.core

import kotlinx.coroutines.flow.StateFlow

/** Mass unit used when the UI shows body weight. Storage stays in kilograms. */
enum class MassUnit {
    KILOGRAM,
    POUND,
}

/** How clock times are shown. [MATCH_SYSTEM] follows the device. */
enum class ClockStyle {
    MATCH_SYSTEM,
    H12,
    H24,
}

/** Distance unit for routes and paces. Storage stays in metres. */
enum class DistanceUnit {
    KILOMETRE,
    MILE,
}

/** Which colours the app draws with. [MATCH_SYSTEM] follows the device. */
enum class ThemeStyle {
    DARK,
    LIGHT,
    MATCH_SYSTEM,
}

/** A notification the user can switch on or off. */
enum class Reminder {
    /** Sleep and recovery, once the night is scored. */
    MORNING,

    /** Half an hour before the recommended bedtime. */
    BEDTIME,

    /** After a long stretch of the day with almost no steps. */
    MOVE,

    /** Day strain reached the target. */
    STRAIN_TARGET,

    /** The day's steps reached the goal. */
    STEP_GOAL,

    /** The evening, when the day has no journal entry. */
    JOURNAL,

    /** Monday morning, about the week before. */
    WEEKLY_RECAP,
}

/** How much of the sleep need the planner aims for. */
enum class SleepGoal(val share: Double) {
    PEAK(1.0),
    PERFORM(0.85),
    GET_BY(0.70),
}

/** What a double tap on the strap does while this phone is connected. */
enum class DoubleTapAction {
    STOP_ALARM,
    MARK_MOMENT,
}

/** Apps whose ringing calls can buzz the strap. */
enum class CallSource {
    PHONE,
    WHATSAPP,
}

/**
 * Preferences that do not change the physiology.
 * [heartRateBroadcast] is the standard heart-rate profile toggle for gym equipment.
 * [lowBatteryThreshold] is a percent. Quiet hours are minutes after local midnight;
 * both null means quiet hours are off.
 * [countPhoneSteps] records this phone's step counter, the only source of the step count.
 * [zoneBuzz] buzzes the strap when the heart-rate zone changes during a workout.
 * [callBuzz] lists the apps whose ringing calls buzz the strap; a tap on the strap silences the call.
 * [findPhone] lets three double taps on the strap in a row, a few seconds apart, ring this phone.
 * [stepGoal] is steps per day, or null for no goal.
 * [dashboard] is the metrics on Home, in order. Empty shows the app's own choice.
 * [plannerWakeMinute] is the planned wake time in minutes after midnight, or null when nothing is planned.
 * [askYesterday] asks for yesterday's journal the first time the app is opened in a day.
 * [detectMinutes] is the shortest activity to pick up on its own, or 0 to detect none.
 * [hiddenScores] stay covered on Home, the widget and in reminders until they are tapped.
 * [cycleTracking] shows or hides the cycle log; null follows the profile, see [showsCycle].
 * [readHealthConnect] lets steps, weight and workouts other apps recorded come in through Health Connect.
 */
data class UserSettings(
    val mass: MassUnit,
    val clock: ClockStyle,
    val doubleTap: DoubleTapAction,
    val heartRateBroadcast: Boolean,
    val offWristAlerts: Boolean = true,
    val lowBatteryAlerts: Boolean = true,
    val lowBatteryThreshold: Int = 20,
    val quietStartMinute: Int? = null,
    val quietEndMinute: Int? = null,
    val countPhoneSteps: Boolean = false,
    val zoneBuzz: Boolean = false,
    val callBuzz: Set<CallSource> = emptySet(),
    val findPhone: Boolean = false,
    val distance: DistanceUnit = DistanceUnit.KILOMETRE,
    val theme: ThemeStyle = ThemeStyle.DARK,
    val reminders: Set<Reminder> = Reminder.entries.toSet() - Reminder.MOVE - Reminder.JOURNAL,
    val stepGoal: Int? = null,
    val dashboard: List<MetricKind> = emptyList(),
    val plannerWakeMinute: Int? = null,
    val plannerGoal: SleepGoal = SleepGoal.PEAK,
    val readHealthConnect: Boolean = false,
    val cycleTracking: Boolean? = null,
    val askYesterday: Boolean = true,
    val detectMinutes: Int = SHORTEST_DETECTED_MINUTES,
    val hiddenScores: Set<HomeScore> = emptySet(),
)

/** Detection needs this many minutes of raised heart rate, so nothing shorter can be asked for. */
const val SHORTEST_DETECTED_MINUTES = 12

/** The three scores on Home. */
enum class HomeScore { SLEEP, RECOVERY, STRAIN }

/** Whether the cycle log is offered: the user's own choice, or by default everyone whose profile is not male. */
fun UserSettings.showsCycle(sex: Sex): Boolean = cycleTracking ?: (sex != Sex.MALE)

/** Units, clock, double tap, and heart-rate broadcast. */
interface SettingsRepository {
    val settings: StateFlow<UserSettings>

    suspend fun update(settings: UserSettings): Outcome<UserSettings>
}

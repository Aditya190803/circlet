package app.circlet.remind

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import app.circlet.AppContainer
import app.circlet.MainActivity
import app.circlet.R
import app.circlet.core.HomeScore
import app.circlet.core.MetricKind
import app.circlet.core.Outcome
import app.circlet.core.Reminder
import app.circlet.core.UserSettings
import app.circlet.core.nextClock
import app.circlet.core.planSleep
import app.circlet.core.toIsoWeekStart
import app.circlet.get
import app.circlet.ui.OpenRequest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

private const val TAG = "Reminders"
private const val CHANNEL = "circlet_reminders"
private const val PREFERENCES = "circlet_reminders"
private const val FIRST_ID = 7300
private const val EFFICIENCY_NIGHTS = 14
private val LOOK_EVERY = 5.minutes
private val MOVE_AGAIN_AFTER = 2.hours

/** The extra on the launch intent that names the screen to open. */
const val EXTRA_OPEN = "app.circlet.OPEN"

/**
 * Looks every few minutes at what the user asked to be told about. It runs while the process lives,
 * which the strap's foreground service and its watchdog keep it doing with the app closed.
 */
object Reminders {
    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            while (isActive) {
                try {
                    look(app)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    // A reminder must not stop the app, or the reminders after it.
                    Log.w(TAG, "reminders skipped", error)
                }
                delay(LOOK_EVERY)
            }
        }
    }

    private suspend fun look(app: Context) {
        val container = withContext(Dispatchers.IO) { AppContainer.get(app) }
        val settings = container.settings.settings.value
        val manager = app.getSystemService(NotificationManager::class.java)
        if (settings.reminders.isEmpty() || !container.onboarding.completed.value || !manager.areNotificationsEnabled()) return
        val sent = app.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val now = container.time.now()
        val clock = now.toLocalDateTime(container.time.zone())
        val today = clock.date.toString()
        val sentToday = Reminder.entries.filter { it != Reminder.MOVE && sent.getString(it.name, null) == today }.toSet()
        // Nothing left to say today, so the day is not read at all.
        if ((settings.reminders - sentToday).isEmpty()) return
        val movedAt = sent.getLong(Reminder.MOVE.name + "_AT", 0L).milliseconds
        val movedRecently = now.toEpochMilliseconds().milliseconds - movedAt < MOVE_AGAIN_AFTER
        for (note in dueReminders(facts(container, settings, sentToday), settings, sentToday, movedRecently)) {
            post(app, manager, note)
            sent.edit().apply {
                if (note.reminder == Reminder.MOVE) putLong(Reminder.MOVE.name + "_AT", now.toEpochMilliseconds())
                else putString(note.reminder.name, today)
            }.apply()
        }
    }

    private suspend fun facts(container: AppContainer, settings: UserSettings, sentToday: Set<Reminder>): ReminderFacts {
        fun wanted(reminder: Reminder) = reminder in settings.reminders && reminder !in sentToday
        val zone = container.time.zone()
        val now = container.time.now()
        val clock = now.toLocalDateTime(zone)
        val day = container.metrics.observeDay(clock.date).first()
        val planned = settings.plannerWakeMinute
        val need = day.sleepNeed.duration.value
        val bedtime = when {
            !wanted(Reminder.BEDTIME) -> null
            planned == null || need == null -> day.sleepNeed.recommendedBedtime
            else -> {
                val nights = container.metrics
                    .observeTrend(MetricKind.SLEEP_EFFICIENCY, clock.date.minus(EFFICIENCY_NIGHTS, DateTimeUnit.DAY), clock.date).first()
                planSleep(nextClock(planned, now, zone), need, settings.plannerGoal, nights.mapNotNull { it.value.value }).bedtime
            }
        }
        val recent = if (!wanted(Reminder.MOVE)) null else {
            val slot = (clock.hour * 60 + clock.minute) / 30
            container.metrics.observeHalfHours(clock.date, MetricKind.STEPS).first()
                .subList((slot - 3).coerceAtLeast(0), slot).takeIf { it.size == 3 && it.all { count -> count != null } }?.sumOf { it!!.toInt() }
        }
        val monday = clock.dayOfWeek == DayOfWeek.MONDAY && wanted(Reminder.WEEKLY_RECAP)
        return ReminderFacts(
            now = now,
            clock = clock,
            sleepPercent = day.sleepPerformance.percent.value.takeUnless { HomeScore.SLEEP in settings.hiddenScores },
            asleepMinutes = day.sleep.value?.timeAsleep?.inWholeMinutes?.toInt(),
            recovery = day.recovery.score.value.takeUnless { HomeScore.RECOVERY in settings.hiddenScores },
            strain = day.strain.score.value.takeUnless { HomeScore.STRAIN in settings.hiddenScores },
            targetStrain = day.targetStrain.score.value,
            steps = day.steps.count.value,
            recentSteps = recent,
            bedtime = bedtime,
            journaled = !wanted(Reminder.JOURNAL) || container.journal.observeEntry(clock.date).first() != null,
            training = container.workouts.live.value != null,
            lastWeek = if (!monday) null
            else (container.metrics.weeklyRecap(clock.date.minus(7, DateTimeUnit.DAY).toIsoWeekStart()) as? Outcome.Ok)?.value,
        )
    }

    private fun post(app: Context, manager: NotificationManager, note: ReminderNote) {
        val channel = NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "Morning summary, bedtime, goals and the other reminders you switch on"
        manager.createNotificationChannel(channel)
        val id = FIRST_ID + note.reminder.ordinal
        val open = PendingIntent.getActivity(
            app, id, openIntent(app, note.opens), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            id,
            Notification.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_circlet)
                .setContentTitle(note.title)
                .setContentText(note.text)
                .setStyle(Notification.BigTextStyle().bigText(note.text))
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setContentIntent(open)
                .build(),
        )
    }

    fun openIntent(context: Context, request: OpenRequest): Intent = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_VIEW)
        .putExtra(EXTRA_OPEN, request.name)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

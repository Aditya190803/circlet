package app.circlet.widget

import app.circlet.ui.design.grouped
import app.circlet.ui.OpenRequest
import app.circlet.remind.Reminders
import app.circlet.core.MetricKind
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import app.circlet.AppContainer
import app.circlet.get
import app.circlet.R
import app.circlet.core.LinkState
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.datetime.toLocalDateTime

private const val MIN_GAP_MS = 60_000L

/**
 * Keeps the home-screen widgets current. [start] watches today's day and the strap battery
 * and link, and redraws at most once a minute. The providers call [renderLast] for the
 * periodic update and when a widget is first placed.
 */
object WidgetUpdater {
    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var today: TodayReading? = null

    @Volatile
    private var steps: StepsReading? = null

    @Volatile
    private var battery: BatteryReading? = null

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            while (isActive) {
                try {
                    watch(app)
                    return@launch
                } catch (cancelled: CancellationException) { throw cancelled
                } catch (_: Exception) {
                    // A widget must not terminate the app if opening its data fails.
                    delay(MIN_GAP_MS)
                }
            }
        }
    }

    private suspend fun watch(app: Context) {
        val container = withContext(Dispatchers.IO) { AppContainer.get(app) }
        val zone = { container.time.zone() }
        val date = flow {
            while (true) {
                emit(container.time.now().toLocalDateTime(zone()).date)
                delay(MIN_GAP_MS)
            }
        }.distinctUntilChanged()
        @OptIn(ExperimentalCoroutinesApi::class)
        val reading = combine(date.flatMapLatest { container.metrics.observeDay(it) }, container.settings.settings) { day, settings -> TodayReading.of(day, settings.hiddenScores) }
        val strap = container.strap.state.map(BatteryReading::of)
        @OptIn(ExperimentalCoroutinesApi::class)
        val walked = date.flatMapLatest { today ->
            combine(
                container.metrics.observeDay(today), container.metrics.observeHalfHours(today, MetricKind.STEPS), container.settings.settings,
            ) { day, slots, settings -> StepsReading(day.steps.count.value, settings.stepGoal, slots) }
        }
        combine(reading, strap, walked) { day, power, stepped -> Triple(day, power, stepped) }
            .distinctUntilChanged()
            .conflate()
            .collect { (day, power, stepped) ->
                today = day
                steps = stepped
                battery = power
                renderLast(app)
                delay(MIN_GAP_MS)
            }
    }

    fun renderLast(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val day = today ?: TodayReading(recovery = null, sleep = null, strain = null)
        val todayViews = RemoteViews(context.packageName, R.layout.widget_today).apply {
            setTextViewText(R.id.widget_recovery, day.recoveryText)
            setTextViewText(R.id.widget_sleep, day.sleepText)
            setTextViewText(R.id.widget_strain, day.strainText)
            setOnClickPendingIntent(R.id.widget_root, launchIntent(context))
        }
        manager.updateAppWidget(ComponentName(context, TodayWidgetProvider::class.java), todayViews)

        renderSteps(context, manager)

        val power = battery ?: BatteryReading(percent = null, charging = null, link = LinkState.UNPAIRED)
        val batteryViews = RemoteViews(context.packageName, R.layout.widget_battery).apply {
            setTextViewText(R.id.widget_battery_percent, power.percentText)
            setTextViewText(R.id.widget_battery_status, power.statusText)
            setOnClickPendingIntent(R.id.widget_root, launchIntent(context))
        }
        manager.updateAppWidget(ComponentName(context, BatteryWidgetProvider::class.java), batteryViews)
    }

    private fun renderSteps(context: Context, manager: AppWidgetManager) {
        val component = ComponentName(context, StepsWidgetProvider::class.java)
        if (manager.getAppWidgetIds(component).isEmpty()) return
        val reading = steps ?: StepsReading(null, null, emptyList())
        val open = PendingIntent.getActivity(
            context, 1, Reminders.openIntent(context, OpenRequest.STEPS), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val views = RemoteViews(context.packageName, R.layout.widget_steps).apply {
            setTextViewText(R.id.widget_steps_count, reading.steps?.grouped() ?: context.getString(R.string.widget_absent))
            setTextViewText(R.id.widget_steps_goal, reading.goal?.let { "of ${it.grouped()}" } ?: context.getString(R.string.widget_steps))
            setImageViewBitmap(R.id.widget_steps_chart, stepsPicture(reading.slots))
            setOnClickPendingIntent(R.id.widget_root, open)
        }
        manager.updateAppWidget(component, views)
    }

    internal fun launchIntent(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

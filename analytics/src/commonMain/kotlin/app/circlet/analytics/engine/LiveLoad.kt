package app.circlet.analytics.engine

import app.circlet.analytics.strain.CalorieProfile
import app.circlet.analytics.strain.Calories
import app.circlet.analytics.strain.HeartRateZoneSet
import app.circlet.analytics.strain.calorieSex
import app.circlet.analytics.strain.minuteStrainLoad
import app.circlet.analytics.strain.resolveMaxHr
import app.circlet.analytics.strain.strainFromLoad
import app.circlet.analytics.strain.zoneSet
import app.circlet.analytics.support.confidenceTier
import app.circlet.core.AbsentReason
import app.circlet.core.DaySummary
import app.circlet.core.LiveLoad
import app.circlet.core.LiveLoadAnchors
import app.circlet.core.LiveLoadEngine
import app.circlet.core.LiveLoadSession
import app.circlet.core.Metric
import app.circlet.core.Profile
import app.circlet.core.SignalBounds
import app.circlet.core.ZoneMinutes
import app.circlet.core.ageOn
import app.circlet.core.liveLoadAnchorsFrom
import kotlin.concurrent.Volatile
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate

/** The [LiveLoadEngine] the app passes to storage. */
fun circletLiveLoadEngine(): LiveLoadEngine = CircletLiveLoadEngine()

/**
 * Anchors a live workout can use without inventing a resting rate.
 * Uses the latest measured night on or before [on] within [app.circlet.core.LIVE_RESTING_MAX_AGE_DAYS].
 */
fun liveAnchors(days: List<DaySummary>, on: LocalDate): LiveLoadAnchors {
    val restingByDate = HashMap<LocalDate, Double>()
    for (day in days) {
        val bpm = day.heart.resting.bpm.value?.toDouble() ?: continue
        restingByDate[day.date] = bpm
    }
    return liveLoadAnchorsFrom(restingByDate, on)
}

/**
 * Strain, calories, and zone minutes for a workout that is still being recorded.
 * [heartRatesBpm] is about one beat per second, in order. Missing anchors stay absent.
 */
fun estimateLiveLoad(
    heartRatesBpm: List<Int>,
    profile: Profile,
    on: LocalDate,
    anchors: LiveLoadAnchors,
): LiveLoad = CircletLiveLoadEngine().load(heartRatesBpm, profile, on, anchors)

private class CircletLiveLoadEngine : LiveLoadEngine {
    private data class ZoneCache(
        val profile: Profile,
        val on: LocalDate,
        val anchors: LiveLoadAnchors,
        val set: HeartRateZoneSet?,
    )

    @Volatile
    private var zoneCache: ZoneCache? = null

    override fun load(
        heartRatesBpm: List<Int>,
        profile: Profile,
        on: LocalDate,
        anchors: LiveLoadAnchors,
    ): LiveLoad {
        if (heartRatesBpm.isEmpty()) return emptyLiveLoad()
        val session = startSession(profile, on, anchors)
        var last = emptyLiveLoad()
        for (i in heartRatesBpm.indices) {
            last = session.append(heartRatesBpm[i])
        }
        return last
    }

    override fun zoneOf(
        bpm: Int,
        profile: Profile,
        on: LocalDate,
        anchors: LiveLoadAnchors,
    ): Int? {
        if (!SignalBounds.plausibleBpm(bpm)) return null
        return cachedZoneSet(profile, on, anchors)?.zoneNumber(bpm.toDouble())
    }

    override fun startSession(
        profile: Profile,
        on: LocalDate,
        anchors: LiveLoadAnchors,
    ): LiveLoadSession {
        val resting = anchors.restingHeartRateBpm
        val maxHr = resolveMaxHr(profile, on)
        val validStrainAnchors = resting != null && resting.isFinite() && maxHr != null && maxHr.isFinite() && maxHr > resting
        val zones = cachedZoneSet(profile, on, anchors)
        val calorieModel = buildCalorieModel(profile, on, resting, maxHr)
        return IncrementalLiveSession(
            resting = resting,
            maxHr = maxHr,
            validStrainAnchors = validStrainAnchors,
            zoneSet = zones,
            calorieModel = calorieModel,
        )
    }

    private fun cachedZoneSet(profile: Profile, on: LocalDate, anchors: LiveLoadAnchors): HeartRateZoneSet? {
        val hit = zoneCache
        if (hit != null && hit.profile == profile && hit.on == on && hit.anchors == anchors) return hit.set
        val built = zoneSet(profile, on, anchors.priorResting, anchors.restingHeartRateBpm)
        zoneCache = ZoneCache(profile, on, anchors, built)
        return built
    }

    private fun buildCalorieModel(
        profile: Profile,
        on: LocalDate,
        resting: Double?,
        maxHr: Double?,
    ): Calories.BoutRateModel? {
        val age = profile.ageOn(on)?.toDouble() ?: return null
        val weight = profile.weightKg ?: return null
        val height = profile.heightCm ?: return null
        return Calories.boutRateModel(CalorieProfile(weight, height, age, calorieSex(profile.sex)), maxHr, resting)
    }
}

/**
 * Constant-time-per-beat accumulator matching [app.circlet.analytics.strain.strainScoreFromSeries],
 * [app.circlet.analytics.strain.zoneSet], and [Calories.estimateBoutCalories].
 */
private class IncrementalLiveSession(
    private val resting: Double?,
    private val maxHr: Double?,
    private val validStrainAnchors: Boolean,
    private val zoneSet: HeartRateZoneSet?,
    private val calorieModel: Calories.BoutRateModel?,
) : LiveLoadSession {
    private var beatCount = 0
    private var bucketPos = 0
    private var bucketSum = 0L
    private var bucketMeasured = 0
    private var completedLoad = 0.0
    private var completedWornMinutes = 0

    private val zoneSeconds = IntArray(ZoneMinutes.ZONE_COUNT)

    private var totalKcal = 0.0
    private var lastPlausibleIdx = -1
    private var lastPlausibleRate = 0.0

    override fun append(bpm: Int): LiveLoad {
        val idx = beatCount++
        val plausible = SignalBounds.plausibleBpm(bpm)
        if (plausible) {
            bucketSum += bpm
            bucketMeasured++
            if (zoneSet != null) {
                val zone = zoneSet.zoneNumber(bpm.toDouble())
                if (zone in zoneSeconds.indices) zoneSeconds[zone]++
            }
            if (calorieModel != null) {
                val rate = calorieModel.kcalPerS(bpm.toDouble())
                if (lastPlausibleIdx >= 0) {
                    val gap = (idx - lastPlausibleIdx).toDouble()
                    val dur = if (gap > 0.0) min(gap, Calories.DEFAULT_MERGE_GAP_CAP_S) else 1.0
                    totalKcal += lastPlausibleRate * (dur - 1.0)
                }
                totalKcal += rate
                lastPlausibleIdx = idx
                lastPlausibleRate = rate
            }
        }
        bucketPos++
        if (bucketPos == 60) {
            if (validStrainAnchors && bucketMeasured > 0) {
                completedLoad += minuteStrainLoad(bucketSum.toDouble() / bucketMeasured, resting!!, maxHr!!)
                completedWornMinutes++
            }
            bucketPos = 0
            bucketSum = 0L
            bucketMeasured = 0
        }
        return current()
    }

    override fun current(): LiveLoad {
        if (beatCount == 0) return emptyLiveLoad()
        val strain = if (!validStrainAnchors) {
            Metric.absent(AbsentReason.NOT_ENOUGH_DATA)
        } else {
            val wornMinutes = completedWornMinutes + if (bucketMeasured > 0) 1 else 0
            if (wornMinutes == 0) {
                Metric.absent(AbsentReason.NOT_ENOUGH_DATA)
            } else {
                val partialLoad = if (bucketMeasured > 0) {
                    minuteStrainLoad(bucketSum.toDouble() / bucketMeasured, resting!!, maxHr!!)
                } else {
                    0.0
                }
                Metric.of(strainFromLoad(completedLoad + partialLoad), confidenceTier(0.6))
            }
        }
        val calories = if (calorieModel == null || lastPlausibleIdx < 0) {
            Metric.absent(AbsentReason.NOT_ENOUGH_DATA)
        } else {
            Metric.of(totalKcal.roundToInt(), confidenceTier(0.55))
        }
        val zones = if (zoneSet == null) ZoneMinutes.ZERO else ZoneMinutes(zoneSeconds.map { it / 60 })
        return LiveLoad(strain = strain, calories = calories, zoneMinutes = zones)
    }
}

private fun emptyLiveLoad(): LiveLoad = LiveLoad(
    strain = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
    calories = Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
    zoneMinutes = ZoneMinutes.ZERO,
)

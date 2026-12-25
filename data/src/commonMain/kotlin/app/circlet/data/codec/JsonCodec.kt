package app.circlet.data.codec

import app.circlet.core.AbsentReason
import app.circlet.core.Activity
import app.circlet.core.ActivitySource
import app.circlet.core.CalibrationStatus
import app.circlet.core.Confidence
import app.circlet.core.DayHeart
import app.circlet.core.DayStress
import app.circlet.core.DaySummary
import app.circlet.core.FrequencyDomain
import app.circlet.core.HeartRateRecovery
import app.circlet.core.HeartRateZone
import app.circlet.core.Hrv
import app.circlet.core.HrvSpotCheck
import app.circlet.core.JournalEntry
import app.circlet.core.LiveWorkout
import app.circlet.core.Metric
import app.circlet.core.MetricKind
import app.circlet.core.MetricReference
import app.circlet.core.Profile
import app.circlet.core.Recovery
import app.circlet.core.RecoveryDriver
import app.circlet.core.RecoveryDriverKind
import app.circlet.core.ReferenceRange
import app.circlet.core.RespiratoryRate
import app.circlet.core.RestingHeartRate
import app.circlet.core.Sex
import app.circlet.core.SkinTempFlag
import app.circlet.core.SkinTemperature
import app.circlet.core.SleepConsistency
import app.circlet.core.SleepCycle
import app.circlet.core.SleepDebt
import app.circlet.core.SleepEpoch
import app.circlet.core.SleepKind
import app.circlet.core.SleepNeed
import app.circlet.core.SleepNeedBreakdown
import app.circlet.core.SleepPerformance
import app.circlet.core.SleepSession
import app.circlet.core.SleepStage
import app.circlet.core.Sport
import app.circlet.core.Steps
import app.circlet.core.Strain
import app.circlet.core.StressPoint
import app.circlet.core.TargetStrain
import app.circlet.core.Vo2Max
import app.circlet.core.WakeEvent
import app.circlet.core.WellnessFlag
import app.circlet.core.WellnessKind
import app.circlet.core.WorkoutPause
import app.circlet.core.ZoneMinutes
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

internal object DayCodec {
    fun encode(day: DaySummary): String = JsonObj().apply {
        put("date", day.date.toString())
        put("sleep", metricJson(day.sleep) { put("value", sleepJson(it)) })
        put("naps", JsonArr().apply { day.naps.forEach { put(sleepJson(it)) } })
        put("recovery", recoveryJson(day.recovery))
        put("strain", strainJson(day.strain))
        put("stress", stressJson(day.stress))
        put("heart", heartJson(day.heart))
        put("steps", metricJson(day.steps.count) { put("value", it) })
        put("calories", metricJson(day.calories) { put("value", it) })
        put("activities", JsonArr().apply { day.activities.forEach { put(activityJson(it)) } })
        put("heartRateByMinute", JsonArr().apply {
            day.heartRateByMinute.forEach { bpm -> if (bpm == null) put(JsonNull) else put(bpm) }
        })
        put("sleepNeed", JsonObj().apply {
            put("duration", metricJson(day.sleepNeed.duration) { put("value", it.inWholeMilliseconds) })
            day.sleepNeed.recommendedBedtime?.let { put("bedtime", it.toEpochMilliseconds()) }
            day.sleepNeed.breakdown?.let { breakdown ->
                put("breakdown", JsonObj().apply {
                    put("baseline", metricJson(breakdown.baseline) { put("value", it.inWholeMilliseconds) })
                    put("debt", breakdown.debt.inWholeMilliseconds)
                    put("strain", breakdown.strain.inWholeMilliseconds)
                    put("napCredit", breakdown.napCredit.inWholeMilliseconds)
                })
            }
        })
        put("sleepDebt", metricJson(day.sleepDebt.shortfall) { put("value", it.inWholeMilliseconds) })
        put("sleepDebtTrackedNights", day.sleepDebt.trackedNights)
        put("sleepPerformance", metricJson(day.sleepPerformance.percent) { put("value", it) })
        put("sleepConsistency", metricJson(day.sleepConsistency.index) { put("value", it) })
        put("targetStrain", metricJson(day.targetStrain.score) { put("value", it) })
        put("vo2Max", metricJson(day.vo2Max.mlPerKgMin) { put("value", it) })
        put("wellness", JsonArr().apply { day.wellness.forEach { put(wellnessJson(it)) } })
        day.skinTemperature?.let { put("skinTemperature", skinTempJson(it)) }
        put("references", JsonArr().apply { day.references.forEach { put(referenceJson(it)) } })
    }.toString()

    fun decode(payload: String): DaySummary {
        val json = JsonObj.parse(payload)
        val date = LocalDate.parse(json.getString("date"))
        return DaySummary(
            date = date,
            sleep = json.readMetric("sleep") { sleep(getObj("value")) },
            naps = json.getArr("naps").objects().map { sleep(it) },
            recovery = recovery(json.getObj("recovery")),
            strain = strain(json.getObj("strain")),
            stress = stress(json.getObj("stress")),
            heart = heart(json.getObj("heart")),
            steps = Steps(json.readMetric("steps") { getInt("value") }),
            calories = json.readMetric("calories") { getInt("value") },
            activities = json.getArr("activities").objects().map { activity(it) },
            heartRateByMinute = json.getArr("heartRateByMinute").let { array ->
                List(array.length) { index -> if (array.isNull(index)) null else array.getInt(index) }
            },
            sleepNeed = json.getObj("sleepNeed").let { need ->
                SleepNeed(
                    duration = need.readMetric("duration") { getLong("value").milliseconds },
                    recommendedBedtime = if (need.has("bedtime") && !need.isNull("bedtime")) {
                        Instant.fromEpochMilliseconds(need.getLong("bedtime"))
                    } else {
                        null
                    },
                    breakdown = need.optObj("breakdown")?.let {
                        SleepNeedBreakdown(
                            it.readMetric("baseline") { getLong("value").milliseconds },
                            it.getLong("debt").milliseconds,
                            it.getLong("strain").milliseconds,
                            it.getLong("napCredit").milliseconds,
                        )
                    },
                )
            },
            sleepDebt = SleepDebt(
                if (json.has("sleepDebtTrackedNights")) json.readMetric("sleepDebt") { getLong("value").milliseconds }
                else Metric.absent(AbsentReason.NOT_ENOUGH_DATA),
                json.optInt("sleepDebtTrackedNights"),
            ),
            sleepPerformance = SleepPerformance(json.readMetric("sleepPerformance") { getInt("value") }),
            sleepConsistency = SleepConsistency(json.readMetric("sleepConsistency") { getDouble("value") }),
            targetStrain = TargetStrain(json.readMetric("targetStrain") { getDouble("value") }),
            vo2Max = Vo2Max(json.readMetric("vo2Max") { getDouble("value") }),
            wellness = json.getArr("wellness").objects().map { wellness(it) },
            skinTemperature = if (json.has("skinTemperature") && !json.isNull("skinTemperature")) {
                skinTemp(json.getObj("skinTemperature"))
            } else {
                null
            },
            references = if (json.has("references") && !json.isNull("references")) {
                json.getArr("references").objects().map { reference(it) }
            } else {
                emptyList()
            },
        )
    }
}

internal object ActivityCodec {
    fun encode(activity: Activity): String = activityJson(activity).toString()

    fun decode(payload: String): Activity = activity(JsonObj.parse(payload))
}

internal object ProfileCodec {
    fun encode(profile: Profile): String = JsonObj().apply {
        profile.birthDate?.let { put("birthDate", it.toString()) }
        profile.ageYears?.let { put("ageYears", it) }
        put("sex", profile.sex.name)
        profile.heightCm?.let { put("heightCm", it) }
        profile.weightKg?.let { put("weightKg", it) }
        profile.maxHeartRateBpm?.let { put("maxHeartRateBpm", it) }
        profile.leanMassPercent?.let { put("leanMassPercent", it) }
        profile.name?.let { put("name", it) }
        put("zones", JsonArr().apply {
            profile.customZones.forEach { zone ->
                put(JsonObj().apply {
                    put("index", zone.index)
                    put("from", zone.fromBpm)
                    put("until", zone.untilBpm)
                })
            }
        })
    }.toString()

    fun decode(payload: String): Profile {
        val json = JsonObj.parse(payload)
        return Profile(
            birthDate = json.optString("birthDate").ifBlank { null }?.let(LocalDate::parse),
            ageYears = if (json.has("ageYears") && !json.isNull("ageYears")) json.getInt("ageYears") else null,
            sex = Sex.valueOf(json.getString("sex")),
            heightCm = if (json.has("heightCm") && !json.isNull("heightCm")) json.getDouble("heightCm") else null,
            weightKg = if (json.has("weightKg") && !json.isNull("weightKg")) json.getDouble("weightKg") else null,
            maxHeartRateBpm = if (json.has("maxHeartRateBpm") && !json.isNull("maxHeartRateBpm")) json.getInt("maxHeartRateBpm") else null,
            customZones = json.getArr("zones").objects().map { zone ->
                HeartRateZone(zone.getInt("index"), zone.getInt("from"), zone.getInt("until"))
            },
            leanMassPercent = if (json.has("leanMassPercent") && !json.isNull("leanMassPercent")) json.getDouble("leanMassPercent") else null,
            name = json.optString("name").ifBlank { null },
        )
    }
}

internal fun defaultProfile(): Profile = Profile(
    birthDate = null,
    ageYears = null,
    sex = Sex.UNSPECIFIED,
    heightCm = null,
    weightKg = null,
    maxHeartRateBpm = null,
    customZones = emptyList(),
)

internal object SpotCodec {
    fun encode(check: HrvSpotCheck): String = JsonObj().apply {
        put("id", check.id)
        put("at", check.at.toEpochMilliseconds())
        put("duration", check.duration.inWholeMilliseconds)
        put("hrv", hrvJson(check.hrv))
    }.toString()

    fun decode(payload: String): HrvSpotCheck {
        val json = JsonObj.parse(payload)
        return HrvSpotCheck(
            id = json.getString("id"),
            at = Instant.fromEpochMilliseconds(json.getLong("at")),
            duration = json.getLong("duration").milliseconds,
            hrv = hrv(json.getObj("hrv")),
        )
    }
}

internal object LiveCodec {
    fun encode(workout: LiveWorkout, samples: Int, lastTickMillis: Long, beats: List<Int> = emptyList()): String =
        JsonObj().apply {
            put("sport", workout.sport.name)
            put("startedAt", workout.startedAt.toEpochMilliseconds())
            workout.heartRateBpm?.let { put("heartRate", it) }
            put("strain", workout.strain)
            put("calories", workout.caloriesKcal)
            put("zones", zonesJson(workout.zoneMinutes))
            workout.averageHeartRateBpm?.let { put("average", it) }
            workout.maxHeartRateBpm?.let { put("max", it) }
            put("samples", samples)
            put("lastTick", lastTickMillis)
            workout.pausedAt?.let { put("pausedAt", it.toEpochMilliseconds()) }
            put("pausedSeconds", workout.pausedSeconds)
            put("pauses", pausesJson(workout.pauses))
            put("beats", beatsJson(beats))
        }.toString()

    fun decode(payload: String): StoredLive {
        val json = JsonObj.parse(payload)
        val workout = LiveWorkout(
            sport = Sport.valueOf(json.getString("sport")),
            startedAt = Instant.fromEpochMilliseconds(json.getLong("startedAt")),
            heartRateBpm = json.optionalInt("heartRate"),
            strain = json.getDouble("strain"),
            caloriesKcal = json.getInt("calories"),
            zoneMinutes = zones(json.getArr("zones")),
            averageHeartRateBpm = json.optionalInt("average"),
            maxHeartRateBpm = json.optionalInt("max"),
            pausedAt = if (json.has("pausedAt") && !json.isNull("pausedAt")) {
                Instant.fromEpochMilliseconds(json.getLong("pausedAt"))
            } else {
                null
            },
            pausedSeconds = json.optLong("pausedSeconds"),
            pauses = if (json.has("pauses") && !json.isNull("pauses")) pauses(json.getArr("pauses")) else emptyList(),
        )
        val beats = if (json.has("beats") && !json.isNull("beats")) readBeats(json.getArr("beats")) else emptyList()
        return StoredLive(
            workout,
            json.optInt("samples"),
            json.optLong("lastTick", workout.startedAt.toEpochMilliseconds()),
            beats,
        )
    }
}

internal data class StoredLive(
    val workout: LiveWorkout,
    val samples: Int,
    val lastTickMillis: Long,
    val beats: List<Int> = emptyList(),
)

internal fun journalTagsJson(ids: Set<String>): String = JsonArr().apply { ids.sorted().forEach { put(it) } }.toString()

internal fun journalTags(payload: String): Set<String> {
    val array = JsonArr.parse(payload)
    return buildSet {
        for (index in 0 until array.length) add(array.getString(index))
    }
}

internal fun JournalEntry.toEntityNote(): String = note

private fun sleepJson(session: SleepSession): JsonObj = JsonObj().apply {
    put("id", session.id)
    put("kind", session.kind.name)
    put("start", session.start.toEpochMilliseconds())
    put("end", session.end.toEpochMilliseconds())
    put("epochs", JsonArr().apply {
        session.epochs.forEach { epoch ->
            put(JsonObj().apply {
                put("start", epoch.start.toEpochMilliseconds())
                put("stage", epoch.stage.name)
                put("duration", epoch.duration.inWholeMilliseconds)
            })
        }
    })
    put("cycles", JsonArr().apply {
        session.cycles.forEach { cycle ->
            put(JsonObj().apply {
                put("number", cycle.number)
                put("start", cycle.start.toEpochMilliseconds())
                put("end", cycle.end.toEpochMilliseconds())
            })
        }
    })
    put("latency", session.latency.inWholeMilliseconds)
    put("efficiency", metricJson(session.efficiency) { put("value", it) })
    put("wakes", JsonArr().apply {
        session.wakeEvents.forEach { wake ->
            put(JsonObj().apply {
                put("at", wake.at.toEpochMilliseconds())
                put("duration", wake.duration.inWholeMilliseconds)
            })
        }
    })
    put("inBed", session.timeInBed.inWholeMilliseconds)
    put("asleep", session.timeAsleep.inWholeMilliseconds)
}

private fun sleep(json: JsonObj): SleepSession = SleepSession(
    id = json.getString("id"),
    kind = SleepKind.valueOf(json.getString("kind")),
    start = Instant.fromEpochMilliseconds(json.getLong("start")),
    end = Instant.fromEpochMilliseconds(json.getLong("end")),
    epochs = json.getArr("epochs").objects().map { epoch ->
        SleepEpoch(
            Instant.fromEpochMilliseconds(epoch.getLong("start")),
            SleepStage.valueOf(epoch.getString("stage")),
            epoch.getLong("duration").milliseconds,
        )
    },
    cycles = json.getArr("cycles").objects().map { cycle ->
        SleepCycle(cycle.getInt("number"), Instant.fromEpochMilliseconds(cycle.getLong("start")), Instant.fromEpochMilliseconds(cycle.getLong("end")))
    },
    latency = json.getLong("latency").milliseconds,
    efficiency = json.readMetric("efficiency") { getInt("value") },
    wakeEvents = json.getArr("wakes").objects().map { wake ->
        WakeEvent(Instant.fromEpochMilliseconds(wake.getLong("at")), wake.getLong("duration").milliseconds)
    },
    timeInBed = json.getLong("inBed").milliseconds,
    timeAsleep = json.getLong("asleep").milliseconds,
)

private fun recoveryJson(recovery: Recovery): JsonObj = JsonObj().apply {
    put("score", metricJson(recovery.score) { put("value", it) })
    put("calibration", recovery.calibration.name)
    put("drivers", JsonArr().apply {
        recovery.drivers.forEach { driver ->
            put(JsonObj().apply {
                put("kind", driver.kind.name)
                if (driver.contribution == null) put("absent", driver.absentReason!!.name)
                else put("contribution", driver.contribution)
            })
        }
    })
}

private fun recovery(json: JsonObj): Recovery = Recovery(
    score = json.readMetric("score") { getInt("value") },
    calibration = CalibrationStatus.valueOf(json.getString("calibration")),
    drivers = json.getArr("drivers").objects().map { driver ->
        val absent = if (driver.has("absent") && !driver.isNull("absent")) AbsentReason.valueOf(driver.getString("absent")) else null
        RecoveryDriver(
            kind = RecoveryDriverKind.valueOf(driver.getString("kind")),
            contribution = if (absent == null) driver.getDouble("contribution") else null,
            absentReason = absent,
        )
    },
)

private fun strainJson(strain: Strain): JsonObj = JsonObj().apply {
    put("score", metricJson(strain.score) { put("value", it) })
    put("zones", zonesJson(strain.zoneMinutes))
}

private fun strain(json: JsonObj): Strain = Strain(
    score = json.readMetric("score") { getDouble("value") },
    zoneMinutes = zones(json.getArr("zones")),
)

private fun stressJson(stress: DayStress): JsonObj = JsonObj().apply {
    put("score", metricJson(stress.score) { put("value", it) })
    put("timeline", JsonArr().apply {
        stress.timeline.forEach { point ->
            put(JsonObj().apply {
                put("at", point.at.toEpochMilliseconds())
                put("score", point.score)
            })
        }
    })
}

private fun stress(json: JsonObj): DayStress = DayStress(
    score = json.readMetric("score") { getDouble("value") },
    timeline = json.getArr("timeline").objects().map { point ->
        StressPoint(Instant.fromEpochMilliseconds(point.getLong("at")), point.getDouble("score"))
    },
)

private fun heartJson(heart: DayHeart): JsonObj = JsonObj().apply {
    put("resting", metricJson(heart.resting.bpm) { put("value", it) })
    heart.resting.lowestAt?.let { put("restingLowestAt", it.toEpochMilliseconds()) }
    put("hrv", hrvJson(heart.hrv))
    put("respiratory", metricJson(heart.respiratoryRate.breathsPerMinute) { put("value", it) })
    put("average", metricJson(heart.averageBpm) { put("value", it) })
    put("max", metricJson(heart.maxBpm) { put("value", it) })
}

private fun heart(json: JsonObj): DayHeart = DayHeart(
    resting = RestingHeartRate(
        json.readMetric("resting") { getInt("value") },
        if (json.has("restingLowestAt") && !json.isNull("restingLowestAt")) Instant.fromEpochMilliseconds(json.getLong("restingLowestAt")) else null,
    ),
    hrv = hrv(json.getObj("hrv")),
    respiratoryRate = RespiratoryRate(json.readMetric("respiratory") { getDouble("value") }),
    averageBpm = json.readMetric("average") { getInt("value") },
    maxBpm = json.readMetric("max") { getInt("value") },
)

private fun hrvJson(hrv: Hrv): JsonObj = JsonObj().apply {
    put("rmssd", metricJson(hrv.rmssdMs) { put("value", it) })
    put("sdnn", metricJson(hrv.sdnnMs) { put("value", it) })
    hrv.frequency?.let { frequency ->
        put("frequency", JsonObj().apply {
            put("lf", frequency.lfMs2)
            put("hf", frequency.hfMs2)
            put("ratio", frequency.lfHfRatio)
        })
    }
}

private fun hrv(json: JsonObj): Hrv = Hrv(
    rmssdMs = json.readMetric("rmssd") { getDouble("value") },
    sdnnMs = json.readMetric("sdnn") { getDouble("value") },
    frequency = if (json.has("frequency") && !json.isNull("frequency")) {
        val frequency = json.getObj("frequency")
        FrequencyDomain(frequency.getDouble("lf"), frequency.getDouble("hf"), frequency.getDouble("ratio"))
    } else {
        null
    },
)

private fun activityJson(activity: Activity): JsonObj = JsonObj().apply {
    put("id", activity.id)
    put("source", activity.source.name)
    put("sport", activity.sport.name)
    activity.sportConfidence?.let { put("sportConfidence", it.name) }
    put("start", activity.start.toEpochMilliseconds())
    put("end", activity.end.toEpochMilliseconds())
    put("strain", metricJson(activity.strain) { put("value", it) })
    put("average", metricJson(activity.averageHeartRateBpm) { put("value", it) })
    put("max", metricJson(activity.maxHeartRateBpm) { put("value", it) })
    put("calories", metricJson(activity.calories) { put("value", it) })
    put("zones", zonesJson(activity.zoneMinutes))
    activity.heartRateRecovery?.let { recovery ->
        put("hrr", metricJson(recovery.dropBpm) { put("value", it) })
    }
    put("pausedSeconds", activity.pausedSeconds)
    put("pauses", pausesJson(activity.pauses))
}

private fun activity(json: JsonObj): Activity = Activity(
    id = json.getString("id"),
    source = ActivitySource.valueOf(json.getString("source")),
    sport = Sport.valueOf(json.getString("sport")),
    sportConfidence = json.optString("sportConfidence").ifBlank { null }?.let(Confidence::valueOf),
    start = Instant.fromEpochMilliseconds(json.getLong("start")),
    end = Instant.fromEpochMilliseconds(json.getLong("end")),
    strain = json.readMetric("strain") { getDouble("value") },
    averageHeartRateBpm = json.readMetric("average") { getInt("value") },
    maxHeartRateBpm = json.readMetric("max") { getInt("value") },
    calories = json.readMetric("calories") { getInt("value") },
    zoneMinutes = zones(json.getArr("zones")),
    heartRateRecovery = if (json.has("hrr") && !json.isNull("hrr")) {
        HeartRateRecovery(json.readMetric("hrr") { getInt("value") })
    } else {
        null
    },
    pausedSeconds = json.optLong("pausedSeconds"),
    pauses = if (json.has("pauses") && !json.isNull("pauses")) pauses(json.getArr("pauses")) else emptyList(),
)

private fun wellnessJson(flag: WellnessFlag): JsonObj = JsonObj().apply {
    put("kind", flag.kind.name)
    put("confidence", flag.confidence.name)
    put("detail", flag.detail)
}

private fun wellness(json: JsonObj): WellnessFlag = WellnessFlag(
    kind = WellnessKind.valueOf(json.getString("kind")),
    confidence = Confidence.valueOf(json.getString("confidence")),
    detail = json.getString("detail"),
)

private fun skinTempJson(temp: SkinTemperature): JsonObj = JsonObj().apply {
    put("unit", temp.unit.name)
    put("deviation", metricJson(temp.deviation) { put("value", it) })
    put("baselineNights", temp.baselineNights)
    put("flag", temp.flag.name)
    temp.settledMeanCounts?.let { put("settledMeanCounts", it) }
    temp.importedCelsius?.let { put("importedCelsius", it) }
}

private fun skinTemp(json: JsonObj): SkinTemperature = SkinTemperature(
    unit = app.circlet.core.SkinTemperatureUnit.valueOf(json.optString("unit", "ADC_COUNTS")),
    deviation = json.readMetric("deviation") { getDouble("value") },
    baselineNights = json.getInt("baselineNights"),
    flag = SkinTempFlag.valueOf(json.getString("flag")),
    settledMeanCounts = if (json.has("settledMeanCounts") && !json.isNull("settledMeanCounts")) json.getDouble("settledMeanCounts") else null,
    importedCelsius = if (json.has("importedCelsius") && !json.isNull("importedCelsius")) json.getDouble("importedCelsius") else null,
)

private fun referenceJson(ref: MetricReference): JsonObj = JsonObj().apply {
    put("kind", ref.kind.name)
    ref.personal?.let { personal ->
        put("personal", JsonObj().apply {
            put("low", personal.low)
            put("high", personal.high)
        })
    }
    put("personalDays", ref.personalDays)
    ref.ideal?.let { ideal ->
        put("ideal", JsonObj().apply {
            put("low", ideal.low)
            put("high", ideal.high)
        })
    }
    ref.idealLabel?.let { put("idealLabel", it) }
    ref.idealSource?.let { put("idealSource", it) }
    ref.higherIsBetter?.let { put("higherIsBetter", it) }
}

private fun reference(json: JsonObj): MetricReference {
    fun range(key: String): ReferenceRange? {
        if (!json.has(key) || json.isNull(key)) return null
        val band = json.getObj(key)
        return ReferenceRange(band.getDouble("low"), band.getDouble("high"))
    }
    return MetricReference(
        kind = MetricKind.valueOf(json.getString("kind")),
        personal = range("personal"),
        personalDays = json.getInt("personalDays"),
        ideal = range("ideal"),
        idealLabel = json.optString("idealLabel").ifBlank { null },
        idealSource = json.optString("idealSource").ifBlank { null },
        higherIsBetter = if (json.has("higherIsBetter") && !json.isNull("higherIsBetter")) {
            json.getBoolean("higherIsBetter")
        } else {
            null
        },
    )
}

private fun pausesJson(pauses: List<WorkoutPause>): JsonArr = JsonArr().apply {
    pauses.forEach { pause ->
        put(JsonObj().apply {
            put("start", pause.start.toEpochMilliseconds())
            put("end", pause.end.toEpochMilliseconds())
        })
    }
}

private fun pauses(array: JsonArr): List<WorkoutPause> = array.objects().map { pause ->
    WorkoutPause(Instant.fromEpochMilliseconds(pause.getLong("start")), Instant.fromEpochMilliseconds(pause.getLong("end")))
}

private fun beatsJson(beats: List<Int>): JsonArr = JsonArr().apply { beats.forEach { put(it) } }

private fun readBeats(array: JsonArr): List<Int> = List(array.length) { array.getInt(it) }

private fun zonesJson(zones: ZoneMinutes): JsonArr = JsonArr().apply { zones.minutes.forEach { put(it) } }

private fun zones(array: JsonArr): ZoneMinutes = ZoneMinutes(List(array.length) { array.getInt(it) })

private fun <T> metricJson(metric: Metric<T>, write: JsonObj.(T) -> Unit): JsonObj {
    val json = JsonObj()
    json.put("confidence", metric.confidence.name)
    val value = metric.value
    if (value == null) json.put("absent", checkNotNull(metric.absentReason).name)
    else json.write(value)
    return json
}

private fun <T> JsonObj.readMetric(key: String, read: JsonObj.() -> T): Metric<T> {
    val json = getObj(key)
    val confidence = Confidence.valueOf(json.getString("confidence"))
    if (json.has("absent") && !json.isNull("absent")) {
        return Metric.absent(AbsentReason.valueOf(json.getString("absent")), confidence)
    }
    return Metric.of(json.read(), confidence)
}

private fun JsonObj.optionalInt(key: String): Int? =
    if (has(key) && !isNull(key)) getInt(key) else null

private fun JsonArr.objects(): List<JsonObj> = List(length) { getObj(it) }

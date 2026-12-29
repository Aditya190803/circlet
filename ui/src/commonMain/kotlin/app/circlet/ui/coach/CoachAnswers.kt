package app.circlet.ui.coach

import app.circlet.core.CorrelationMetric
import app.circlet.core.DaySummary
import app.circlet.core.JournalTag
import app.circlet.core.MetricKind
import app.circlet.core.TagCorrelation
import app.circlet.core.reading
import app.circlet.ui.day.hoursOfNeed
import app.circlet.ui.day.label
import app.circlet.ui.design.decimal
import app.circlet.ui.design.grouped
import app.circlet.ui.design.hoursMinutes
import app.circlet.ui.design.words
import app.circlet.ui.journal.hasEnoughData
import kotlin.math.abs

/** What the coach can answer. [words] are the ones that lead a typed question here. */
enum class Question(val text: String, val words: List<String>) {
    RECOVERY("Why is my recovery what it is?", listOf("recover", "readiness", "tired", "hrv", "drained")),
    TRAIN("How hard should I train today?", listOf("train", "workout", "exercise", "strain", "hard", "run", "gym")),
    SLEEP("How did I sleep, and what do I need tonight?", listOf("sleep", "bed", "night", "nap", "rest", "debt")),
    HABITS("Which habits move my recovery?", listOf("habit", "journal", "alcohol", "coffee", "caffeine", "help", "affect")),
    FITNESS("Am I getting fitter?", listOf("fit", "vo2", "progress", "improv", "resting")),
    STRESS("How stressed have I been?", listOf("stress", "anxious", "calm", "relax")),
    WEEK("How does this week compare?", listOf("week", "compare", "lately", "trend", "steps")),
}

/** The question whose words [typed] uses most, or null when it is about nothing the coach can answer. */
fun questionFor(typed: String): Question? {
    val text = typed.lowercase()
    return Question.entries.map { it to it.words.count { word -> word in text } }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
}

/** What the answers read. [days] are oldest first and end on [today]. */
data class CoachFacts(val today: DaySummary, val days: List<DaySummary>, val tags: List<JournalTag>, val correlations: List<TagCorrelation>, val bedtime: String?)

/** Sentences for one question, each from a stored number. A number that is missing is said to be missing. */
fun answer(question: Question, facts: CoachFacts): List<String> = when (question) {
    Question.RECOVERY -> recovery(facts)
    Question.TRAIN -> train(facts)
    Question.SLEEP -> sleep(facts)
    Question.HABITS -> habits(facts)
    Question.FITNESS -> fitness(facts)
    Question.STRESS -> stress(facts)
    Question.WEEK -> week(facts)
}

private fun CoachFacts.usual(kind: MetricKind, last: Int = 30): Double? =
    days.filter { it.date < today.date }.takeLast(last).mapNotNull { it.reading(kind).value }.takeIf { it.size >= 3 }?.average()

private fun recovery(facts: CoachFacts): List<String> {
    val recovery = facts.today.recovery
    val score = recovery.score.value
        ?: return listOf("There is no recovery score today: ${recovery.score.absentReason?.words()?.lowercase() ?: "not enough data yet"}.")
    val usual = facts.usual(MetricKind.RECOVERY)
    val lines = mutableListOf(
        "Your recovery is $score%" + when {
            usual == null -> "."
            abs(score - usual) < 5 -> ", close to your usual ${usual.decimal(0)}%."
            score > usual -> ", above your usual ${usual.decimal(0)}%."
            else -> ", below your usual ${usual.decimal(0)}%."
        },
    )
    val moved = recovery.drivers.filter { abs(it.contribution ?: 0.0) >= 0.5 }.sortedByDescending { abs(it.contribution!!) }
    val down = moved.filter { it.contribution!! < 0 }
    val up = moved.filter { it.contribution!! > 0 }
    if (down.isNotEmpty()) lines += "Held back by " + down.joinToString(" and ") { "${it.kind.label()} (−${abs(it.contribution!!).decimal(0)})" } + "."
    if (up.isNotEmpty()) lines += "Helped by " + up.joinToString(" and ") { "${it.kind.label()} (+${it.contribution!!.decimal(0)})" } + "."
    val hrv = facts.today.heart.hrv.rmssdMs.value
    val usualHrv = facts.usual(MetricKind.HRV)
    if (hrv != null && usualHrv != null) lines += "HRV was ${hrv.decimal(0)} ms last night against your usual ${usualHrv.decimal(0)} ms."
    return lines
}

private fun train(facts: CoachFacts): List<String> {
    val target = facts.today.targetStrain.score.value
    val score = facts.today.recovery.score.value
    if (target == null || score == null) return listOf("I need today's recovery to suggest a strain, and it is not scored yet.")
    val strain = facts.today.strain.score.value ?: 0.0
    val lines = mutableListOf("With recovery at $score%, aim for a day strain around ${target.decimal()}.")
    lines += if (strain >= target) "You are already at ${strain.decimal()}, so anything more today is extra. Easy movement is fine."
    else "You are at ${strain.decimal()}, so there is ${(target - strain).decimal()} to go."
    lines += when {
        score >= 67 -> "This is a good day for something hard, such as intervals or a long session."
        score >= 34 -> "A steady session suits today better than an all-out one."
        else -> "Keep it light: a walk, stretching or a rest day."
    }
    return lines
}

private fun sleep(facts: CoachFacts): List<String> {
    val night = facts.today.sleep.value
    val lines = mutableListOf<String>()
    if (night == null) {
        lines += "There is no sleep recorded for last night."
    } else {
        val usual = facts.usual(MetricKind.SLEEP_DURATION)
        val got = night.timeAsleep.inWholeMinutes.toInt()
        lines += "You slept ${hoursMinutes(got)}" + (usual?.let { " against your usual ${hoursMinutes(it.toInt())}" } ?: "") +
            (night.efficiency.value?.let { ", asleep for $it% of your time in bed." } ?: ".")
        hoursOfNeed(facts.today, facts.days)?.let { lines += "That covered $it% of the sleep you needed." }
    }
    val need = facts.today.sleepNeed.duration.value
    if (need != null) lines += "Tonight you need about ${need.hoursMinutes()}" + (facts.bedtime?.let { ", so be in bed by $it." } ?: ".")
    val debt = facts.today.sleepDebt.shortfall.value?.inWholeMinutes?.toInt()
    if (debt != null && debt >= 30) lines += "You are carrying ${hoursMinutes(debt)} of sleep debt, which tonight's need already counts."
    return lines
}

private fun habits(facts: CoachFacts): List<String> {
    val names = facts.tags.associate { it.id to it.name }
    val found = facts.correlations.filter { it.metric == CorrelationMetric.RECOVERY && it.hasEnoughData() && abs(it.effect.value!!) >= 1 }
        .sortedByDescending { abs(it.effect.value!!) }
    if (found.isEmpty()) return listOf("Not enough journal days yet. Log your habits for a couple of weeks and I can compare the days with each one to the days without.")
    return found.take(4).map {
        val effect = it.effect.value!!
        "${names[it.tagId] ?: it.tagId}: recovery is ${abs(effect).decimal(0)} points ${if (effect > 0) "higher" else "lower"} on those days (${it.daysWith} with, ${it.daysWithout} without)."
    } + "These are patterns in your own days, not proof that one causes the other."
}

private fun fitness(facts: CoachFacts): List<String> {
    fun halves(kind: MetricKind): Pair<Double, Double>? {
        val values = facts.days.takeLast(60).mapNotNull { it.reading(kind).value }
        if (values.size < 20) return null
        return values.take(values.size / 2).average() to values.drop(values.size / 2).average()
    }
    val lines = mutableListOf<String>()
    halves(MetricKind.RESTING_HEART_RATE)?.let { (before, now) ->
        lines += "Resting heart rate averaged ${now.decimal(0)} bpm recently and ${before.decimal(0)} before that" + direction(now - before, 1.0, "lower usually means fitter", "a rise can also mean fatigue or illness", lowerIsBetter = true)
    }
    halves(MetricKind.HRV)?.let { (before, now) ->
        lines += "HRV averaged ${now.decimal(0)} ms recently and ${before.decimal(0)} before that" + direction(now - before, 2.0, "a good sign", "worth more sleep and easier days", lowerIsBetter = false)
    }
    facts.today.vo2Max.mlPerKgMin.value?.let { lines += "Your VO2 max estimate is ${it.decimal(0)}. It comes from heart rate alone, so treat it as a rough guide." }
    return lines.ifEmpty { listOf("I need about three weeks of days to say whether your fitness is moving.") }
}

private fun direction(change: Double, floor: Double, good: String, bad: String, lowerIsBetter: Boolean): String = when {
    abs(change) < floor -> ", so it is holding steady."
    (change < 0) == lowerIsBetter -> ": $good."
    else -> ": $bad."
}

private fun stress(facts: CoachFacts): List<String> {
    val today = facts.today.stress.score.value ?: return listOf("There is no stress reading for today yet.")
    val usual = facts.usual(MetricKind.STRESS)
    val high = facts.today.stress.bandMinutes.highMinutes
    val lines = mutableListOf("Today's stress is ${(today * 3 / 100).decimal()} out of 3" + (usual?.let { ", against your usual ${(it * 3 / 100).decimal()}." } ?: "."))
    if (high > 0) lines += "You have spent ${hoursMinutes(high)} in the high band."
    if (today >= 67 || (usual != null && today > usual + 10)) lines += "A few minutes of slow breathing can bring it down. Breathwork is on the Health tab."
    return lines
}

private fun week(facts: CoachFacts): List<String> {
    val now = facts.days.takeLast(7)
    val before = facts.days.dropLast(7).takeLast(7)
    fun line(kind: MetricKind, name: String, format: (Double) -> String): String? {
        val a = now.mapNotNull { it.reading(kind).value }.takeIf { it.size >= 3 }?.average() ?: return null
        val b = before.mapNotNull { it.reading(kind).value }.takeIf { it.size >= 3 }?.average() ?: return "$name averaged ${format(a)} this week."
        return "$name averaged ${format(a)} this week, ${if (a >= b) "up" else "down"} from ${format(b)}."
    }
    return listOfNotNull(
        line(MetricKind.RECOVERY, "Recovery") { "${it.decimal(0)}%" },
        line(MetricKind.SLEEP_DURATION, "Sleep") { hoursMinutes(it.toInt()) },
        line(MetricKind.STRAIN, "Strain") { it.decimal() },
        line(MetricKind.STEPS, "Steps") { it.toInt().grouped() },
    ).ifEmpty { listOf("I need at least three days this week to compare.") }
}

package app.circlet.core

import kotlinx.datetime.LocalDate

/** Steps that count as an active day while the user has set no step goal. */
const val PLAN_STEPS = 8_000

private const val PLAN_SLEEP_MINUTES = 7 * 60

/** Something to aim for in a week, from Monday. [choices] are the targets on offer and [suggested] the first one shown. */
enum class PlanGoal(val choices: List<Int>, val suggested: Int) {
    /** Activities started or detected. */
    WORKOUTS((1..14).toList(), 3),

    /** Nights with at least seven hours asleep. */
    SLEEP((1..7).toList(), 5),

    /** Days that reach the step goal, or [PLAN_STEPS] without one. */
    STEPS((1..7).toList(), 5),

    /** Minutes in heart-rate zones 1 to 3. */
    EASY_ZONES((30..900 step 30).toList(), 150),

    /** Minutes in heart-rate zones 4 and 5. */
    HARD_ZONES((5..200 step 5).toList(), 30),

    /** Days with a journal entry. */
    JOURNAL((1..7).toList(), 7),
}

/** Minutes in zones 1 to 3 and in zones 4 and 5, over [days]. */
fun zoneTotals(days: List<DaySummary>): Pair<Int, Int> {
    val zones = days.filter { it.strain.score.present }.map { it.strain.zoneMinutes.minutes }
    return zones.sumOf { it.subList(1, 4).sum() } to zones.sumOf { it.subList(4, 6).sum() }
}

/** How far [goal] has come over the [week] so far. [journaled] holds every date with an entry. */
fun planProgress(goal: PlanGoal, week: List<DaySummary>, journaled: Set<LocalDate>, stepGoal: Int?): Int = when (goal) {
    PlanGoal.WORKOUTS -> week.sumOf { it.activities.size }
    PlanGoal.SLEEP -> week.count { (it.sleep.value?.timeAsleep?.inWholeMinutes ?: 0) >= PLAN_SLEEP_MINUTES }
    PlanGoal.STEPS -> week.count { (it.steps.count.value ?: 0) >= (stepGoal ?: PLAN_STEPS) }
    PlanGoal.EASY_ZONES -> zoneTotals(week).first
    PlanGoal.HARD_ZONES -> zoneTotals(week).second
    PlanGoal.JOURNAL -> week.count { it.date in journaled }
}

package app.circlet.core

/** One set of a strength workout. [weightKg] is zero for a bodyweight exercise. */
data class StrengthSet(val exercise: String, val reps: Int, val weightKg: Double) {
    /** The heaviest single lift this set suggests (Epley 1985). Null for bodyweight, and past twelve reps, where the estimate drifts. */
    val oneRepMaxKg: Double?
        get() = when {
            weightKg <= 0 || reps !in 1..12 -> null
            reps == 1 -> weightKg
            else -> weightKg * (1 + reps / 30.0)
        }
}

/** The stored form of a workout's sets: one `exercise<tab>reps<tab>kilograms` line each. */
object StrengthLog {
    fun encode(sets: List<StrengthSet>): String =
        sets.joinToString("\n") { "${it.exercise.replace(Regex("[\\t\\n]"), " ")}\t${it.reps}\t${it.weightKg}" }

    fun decode(text: String): List<StrengthSet> = text.lineSequence().mapNotNull { line ->
        val parts = line.split('\t')
        val reps = parts.getOrNull(1)?.toIntOrNull()
        val weight = parts.getOrNull(2)?.toDoubleOrNull()
        if (parts.size != 3 || parts[0].isBlank() || reps == null || reps < 1 || weight == null || weight < 0) null
        else StrengthSet(parts[0], reps, weight)
    }.toList()

    fun volumeKg(sets: List<StrengthSet>): Double = sets.sumOf { it.reps * it.weightKg }
}

package app.circlet.ui.journal

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import app.circlet.core.BEHAVIOUR_LIBRARY
import app.circlet.core.JournalTag
import app.circlet.core.behaviourId
import kotlinx.datetime.LocalDate

/** The most of one behaviour a day can hold. */
internal const val MOST = 20

/** Behaviours where the number changes the day. The rest only happened or did not. */
private val COUNTED = setOf("alcohol", "caffeine", behaviourId("Coffee after noon"), behaviourId("Energy drink"))

internal fun JournalTag.isCounted(): Boolean = id in COUNTED

/** What was logged for the day before the one being asked about. */
data class DayBefore(val tagIds: Set<String>, val amounts: Map<String, Int>)

/** The amounts stored for [date], by tag. Keys are `date/tagId`. */
internal fun amountsOn(date: LocalDate, records: Map<String, String>): Map<String, Int> =
    records.filterKeys { it.startsWith("$date/") }
        .mapNotNull { (key, value) -> value.toIntOrNull()?.let { key.substringAfter('/') to it } }.toMap()

/** The answers so far. A tag missing from [answers] is still blank. */
data class CheckIn(val answers: Map<String, Boolean> = emptyMap(), val amounts: Map<String, Int> = emptyMap(), val note: String = "") {
    /** Tapping the answer a line already has clears it. */
    fun answer(tagId: String, happened: Boolean): CheckIn =
        copy(answers = if (answers[tagId] == happened) answers - tagId else answers + (tagId to happened))

    fun amountOf(tagId: String): Int = amounts[tagId] ?: 1

    fun withAmount(tagId: String, amount: Int): CheckIn = copy(amounts = amounts + (tagId to amount.coerceIn(1, MOST)))

    /** Every line answered the way [before] was. The note is about this day, so it stays. */
    fun sameAs(before: DayBefore, tags: List<JournalTag>): CheckIn =
        copy(answers = tags.associate { it.id to (it.id in before.tagIds) }, amounts = before.amounts)

    /** The tags to save. A blank line counts as no. */
    fun happened(tags: List<JournalTag>): Set<String> = tags.map { it.id }.filter { answers[it] == true }.toSet()

    /** The counts to write over [stored] once [happened] is saved. Null removes one, such as a count an earlier try had left behind. */
    fun amountChanges(happened: Set<String>, stored: Map<String, Int>): Map<String, Int?> {
        val wanted = happened.associateWith(::amountOf).filterValues { it > 1 }
        return (stored.keys + wanted.keys).associateWith { wanted[it] }.filter { (tagId, amount) -> amount != stored[tagId] }
    }

    companion object {
        val Saver: Saver<CheckIn, Any> = listSaver<CheckIn, String>(
            save = { state ->
                listOf(state.note) +
                    state.answers.map { (id, yes) -> if (yes) "y:$id" else "n:$id" } +
                    state.amounts.map { (id, amount) -> "$amount:$id" }
            },
            restore = { saved ->
                val lines = saved.drop(1).map { it.substringBefore(':') to it.substringAfter(':') }
                CheckIn(
                    answers = lines.filter { it.first == "y" || it.first == "n" }.associate { (mark, id) -> id to (mark == "y") },
                    amounts = lines.mapNotNull { (mark, id) -> mark.toIntOrNull()?.let { id to it } }.toMap(),
                    note = saved.first(),
                )
            },
        )
    }
}

/** The tags in reading order: the built-in and custom ones first with no heading, then each part of the library that has any. */
internal fun groupTags(tags: List<JournalTag>): List<Pair<String?, List<JournalTag>>> {
    val groupOf = BEHAVIOUR_LIBRARY.flatMap { (group, names) -> names.map { behaviourId(it) to group } }.toMap()
    val byGroup = tags.groupBy { groupOf[it.id] }
    return (listOf<String?>(null) + BEHAVIOUR_LIBRARY.keys).mapNotNull { group -> byGroup[group]?.let { group to it } }
}

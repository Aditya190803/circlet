package app.circlet.ui.journal

import androidx.compose.runtime.saveable.SaverScope
import app.circlet.core.JournalTag
import app.circlet.core.behaviourId
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckInTest {
    private val tags = listOf("alcohol", "caffeine", "sick").map { JournalTag(it, it, builtIn = true) }

    @Test
    fun aLineIsBlankUntilAnsweredAndBlankAgainWhenTheSameAnswerIsTapped() {
        val yes = CheckIn().answer("sick", true)
        assertNull(CheckIn().answers["sick"])
        assertEquals(true, yes.answers["sick"])
        assertEquals(false, yes.answer("sick", false).answers["sick"])
        assertNull(yes.answer("sick", true).answers["sick"])
    }

    @Test
    fun onlyAYesToATagThatStillExistsIsSaved() {
        val state = CheckIn().answer("caffeine", true).answer("alcohol", false).answer("removed", true)
        assertEquals(setOf("caffeine"), state.happened(tags))
        assertEquals(emptySet<String>(), CheckIn().happened(tags))
    }

    @Test
    fun amountsStartAtOneAndStayInRange() {
        assertEquals(1, CheckIn().amountOf("caffeine"))
        assertEquals(1, CheckIn().withAmount("caffeine", 0).amountOf("caffeine"))
        assertEquals(MOST, CheckIn().withAmount("caffeine", MOST + 1).amountOf("caffeine"))
    }

    @Test
    fun sameAsTheDayBeforeAnswersEveryLineAndKeepsTheNote() {
        val state = CheckIn(note = "Long day").answer("sick", true).sameAs(DayBefore(setOf("caffeine"), mapOf("caffeine" to 3)), tags)
        assertEquals(mapOf("alcohol" to false, "caffeine" to true, "sick" to false), state.answers)
        assertEquals(3, state.amountOf("caffeine"))
        assertEquals("Long day", state.note)
    }

    @Test
    fun survivesBeingSavedAndRestored() {
        val state = CheckIn(note = "y: a note: with colons").answer("sick", true).answer("alcohol", false).withAmount("caffeine", 4)
        val scope = SaverScope { true }
        val saved = with(CheckIn.Saver) { scope.save(state) }!!
        assertEquals(state, CheckIn.Saver.restore(saved))
        assertEquals(CheckIn(), CheckIn.Saver.restore(with(CheckIn.Saver) { scope.save(CheckIn()) }!!))
    }

    @Test
    fun amountsAreReadForOneDayOnly() {
        val records = mapOf("2026-12-28/caffeine" to "2", "2026-12-27/caffeine" to "5", "2026-12-28/alcohol" to "many")
        assertEquals(mapOf("caffeine" to 2), amountsOn(LocalDate(2026, 12, 28), records))
    }

    @Test
    fun libraryBehavioursFollowTheOthersUnderTheirPartOfTheDay() {
        val sauna = JournalTag(behaviourId("Sauna"), "Sauna", builtIn = false)
        val read = JournalTag(behaviourId("Read before bed"), "Read before bed", builtIn = false)
        val own = JournalTag("custom-1", "Guitar", builtIn = false)
        assertEquals(
            listOf(null to tags + own, "Evening" to listOf(read), "Recovery" to listOf(sauna)),
            groupTags(listOf(sauna) + tags + read + own),
        )
    }

    @Test
    fun onlyDrinksAskHowMany() {
        assertTrue(tags[1].isCounted())
        assertTrue(JournalTag(behaviourId("Energy drink"), "Energy drink", builtIn = false).isCounted())
        assertFalse(tags[2].isCounted())
    }

    @Test
    fun theDaysShownAreTheSevenBeforeTheOneAskedAbout() {
        val days = daysBefore(LocalDate(2027, 1, 3))
        assertEquals(7, days.size)
        assertEquals(LocalDate(2026, 12, 27), days.first())
        assertEquals(LocalDate(2027, 1, 2), days.last())
    }

    @Test
    fun aDayWithNothingLoggedIsNotCountedAsANo() {
        val logged = listOf(setOf("caffeine"), null, emptySet(), setOf("caffeine", "sick"))
        val week = logged.mapIndexed { index, tagIds -> LoggedDay(LocalDate(2026, 12, 20 + index), tagIds) }
        assertEquals("Yes on 2 of the 3 days logged in the last 4", weekWords("caffeine", week))
        assertEquals("Yes on 0 of the 3 days logged in the last 4", weekWords("alcohol", week))
        assertEquals("Nothing logged in the last 4 days", weekWords("sick", week.map { it.copy(tagIds = null) }))
    }

    @Test
    fun savingAgainPutsRightTheCountsAnEarlierTryLeft() {
        val state = CheckIn(amounts = mapOf("caffeine" to 1, "alcohol" to 2, "sick" to 3))
        val happened = setOf("caffeine", "alcohol")
        assertEquals(mapOf("alcohol" to 2), state.amountChanges(happened, emptyMap()))
        assertEquals(mapOf("caffeine" to null, "alcohol" to 2), state.amountChanges(happened, mapOf("caffeine" to 3)))
        assertEquals(mapOf("sick" to null), state.amountChanges(happened, mapOf("alcohol" to 2, "sick" to 3)))
    }
}

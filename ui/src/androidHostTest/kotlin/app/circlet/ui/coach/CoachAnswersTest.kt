package app.circlet.ui.coach

import app.circlet.core.AbsentReason
import app.circlet.core.Confidence
import app.circlet.core.Metric
import app.circlet.core.emptyDay
import app.circlet.ui.day.outlookLine
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachAnswersTest {
    private val empty = emptyDay(LocalDate(2026, 12, 22), AbsentReason.NOT_ENOUGH_DATA)
    private fun facts(day: app.circlet.core.DaySummary) = CoachFacts(day, listOf(day), emptyList(), emptyList(), null)
    private val scored = empty.copy(
        recovery = empty.recovery.copy(score = Metric.of(57, Confidence.HIGH)),
        targetStrain = empty.targetStrain.copy(score = Metric.of(11.5, Confidence.MEDIUM)),
        strain = empty.strain.copy(score = Metric.of(4.0, Confidence.MEDIUM)),
    )

    @Test
    fun aTypedQuestionFindsItsAnswer() {
        assertEquals(Question.RECOVERY, questionFor("why am I so tired, is my HRV low?"))
        assertEquals(Question.SLEEP, questionFor("When should I go to bed?"))
        assertEquals(Question.TRAIN, questionFor("can I go for a hard run"))
        assertNull(questionFor("what is the capital of France"))
    }

    @Test
    fun aDayWithNothingRecordedInventsNoNumbers() {
        for (question in Question.entries) {
            val lines = answer(question, facts(empty))
            assertTrue(question.name, lines.isNotEmpty())
            assertTrue("$question: $lines", lines.none { line -> line.any(Char::isDigit) })
        }
    }

    @Test
    fun trainingAdviceUsesTheTargetAndWhatIsLeft() {
        val lines = answer(Question.TRAIN, facts(scored))
        assertEquals("With recovery at 57%, aim for a day strain around 11.5.", lines[0])
        assertTrue(lines[1].contains("7.5 to go"))
    }

    @Test
    fun theOutlookSaysTheOneThingThatMatters() {
        assertNull(outlookLine(empty))
        assertEquals("Recovery is 57%. Keep it moderate: aim for 11.5 strain.", outlookLine(scored))
    }
}

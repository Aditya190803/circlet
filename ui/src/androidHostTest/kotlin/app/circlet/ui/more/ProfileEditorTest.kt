package app.circlet.ui.more

import app.circlet.core.MassUnit
import app.circlet.core.Profile
import app.circlet.core.Sex
import app.circlet.ui.design.dayOrLast
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileEditorTest {
    private val today = LocalDate(2026, 12, 25)
    private val empty = Profile(null, null, Sex.UNSPECIFIED, null, null, null, emptyList())

    @Test
    fun ageTurnsOnTheBirthday() {
        assertEquals(32, ageFrom(LocalDate(1994, 12, 25), today))
        assertEquals(31, ageFrom(LocalDate(1994, 12, 26), today))
        assertNull(ageFrom(LocalDate(2020, 1, 1), today))
        assertNull(ageFrom(LocalDate(1920, 1, 1), today))
    }

    @Test
    fun theDateWheelsStartFromWhatIsKnown() {
        assertEquals(LocalDate(1990, 3, 4), empty.copy(birthDate = LocalDate(1990, 3, 4), ageYears = 20).birthDateToShow(today))
        assertEquals(40, ageFrom(empty.copy(ageYears = 40).birthDateToShow(today), today))
    }

    @Test
    fun aShorterMonthKeepsTheNearestDay() {
        assertEquals(LocalDate(2024, 2, 29), YearMonth(2024, 2).dayOrLast(31))
        assertEquals(LocalDate(2023, 2, 28), YearMonth(2023, 2).dayOrLast(29))
        assertEquals(LocalDate(2023, 3, 15), YearMonth(2023, 3).dayOrLast(15))
    }

    @Test
    fun bodyMeasuresFollowTheUnit() {
        assertEquals("168 cm", heightWords(168.0, MassUnit.KILOGRAM))
        assertEquals("5 ft 6 in", heightWords(168.0, MassUnit.POUND))
        assertEquals("6 ft 0 in", heightWords(182.0, MassUnit.POUND))
        assertEquals("64.5 kg", weightWords(64.5, MassUnit.KILOGRAM))
        assertEquals("142.2 lb", weightWords(64.5, MassUnit.POUND))
    }

    @Test
    fun wheelsSplitANumberAndStayInRange() {
        assertEquals(64 to 5, splitNumber(64.5, 30..249, tenths = true))
        assertEquals(65 to 0, splitNumber(64.96, 30..249, tenths = true))
        assertEquals(30 to 0, splitNumber(12.0, 30..249, tenths = true))
        assertEquals(249 to 9, splitNumber(300.0, 30..249, tenths = true))
        assertEquals(168 to 0, splitNumber(167.6, 100..230, tenths = false))
    }

    @Test
    fun initialsComeFromTheFirstAndLastName() {
        assertNull(initials(null))
        assertNull(initials("  "))
        assertEquals("S", initials("sam"))
        assertEquals("SL", initials("Sam van der Lee"))
    }

    @Test
    fun aProfileSaysWhatItStillNeeds() {
        assertEquals(listOf("date of birth", "height", "weight"), empty.missing())
        assertEquals(listOf("date of birth"), empty.copy(ageYears = 30, sex = Sex.MALE, heightCm = 180.0, weightKg = 80.0).missing())
    }
}

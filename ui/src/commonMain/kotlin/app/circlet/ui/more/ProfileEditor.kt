package app.circlet.ui.more

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.MassUnit
import app.circlet.core.Profile
import app.circlet.core.Sex
import app.circlet.core.ageOn
import app.circlet.core.estimatedMaxHeartRate
import app.circlet.ui.design.DateWheel
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.QuietButton
import app.circlet.ui.design.Sheet
import app.circlet.ui.design.Space
import app.circlet.ui.design.TextEntry
import app.circlet.ui.design.Wheel
import app.circlet.ui.design.WheelWell
import app.circlet.ui.design.body
import app.circlet.ui.design.number
import app.circlet.ui.design.title
import kotlinx.datetime.LocalDate
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val POUNDS_PER_KILOGRAM = 2.20462
private const val CENTIMETRES_PER_INCH = 2.54

private val AGES = 10..100
private val HEIGHT_CM = 100..230
private val HEIGHT_INCHES = 40..90
private val WEIGHT_KG = 30..249
private val WEIGHT_LB = 67..549
private val MAX_HEART_RATE = 120..230
private val LEAN_PERCENT = 30..94

/** One answer in the profile, each with a sheet of its own. */
enum class ProfileItem { NAME, BIRTH_DATE, SEX, HEIGHT, WEIGHT, LEAN_MASS, MAX_HEART_RATE }

internal fun Double.trimmed(): String = ((this * 10).roundToInt() / 10.0).toString().removeSuffix(".0")

/** A height in centimetres, or in feet and inches for people who weigh themselves in pounds. */
internal fun heightWords(centimetres: Double, unit: MassUnit): String =
    if (unit == MassUnit.POUND) feetAndInches((centimetres / CENTIMETRES_PER_INCH).roundToInt()) else "${centimetres.trimmed()} cm"

private fun feetAndInches(inches: Int): String = "${inches / 12} ft ${inches % 12} in"

internal fun weightWords(kilograms: Double, unit: MassUnit): String =
    if (unit == MassUnit.POUND) "${(kilograms * POUNDS_PER_KILOGRAM).trimmed()} lb" else "${kilograms.trimmed()} kg"

/** The first letters of the first and last word of [name], or null without one. */
internal fun initials(name: String?): String? {
    val words = name.orEmpty().split(' ').filter { it.isNotBlank() }
    return listOfNotNull(words.firstOrNull(), words.drop(1).lastOrNull()).joinToString("") { it.take(1).uppercase() }.ifEmpty { null }
}

internal fun Sex.words(): String = when (this) {
    Sex.FEMALE -> "Female"
    Sex.MALE -> "Male"
    Sex.UNSPECIFIED -> "Not said"
}

/** The age a birth date gives on [today], or null when it is outside the ages Circlet scores. */
internal fun ageFrom(birth: LocalDate, today: LocalDate): Int? =
    Profile(birth, null, Sex.UNSPECIFIED, null, null, null, emptyList()).ageOn(today)?.takeIf { it in AGES }

/** Where the birth date wheels start: the stored date, or 1 January of the year the stored age points to. */
internal fun Profile.birthDateToShow(today: LocalDate): LocalDate =
    birthDate ?: LocalDate(today.year - (ageYears ?: 30).coerceIn(AGES), 1, 1)

/** The sheet that changes one [item]. [onSave] stores the profile and then runs its second argument, which closes the sheet. */
@Composable
fun ProfileSheet(
    item: ProfileItem,
    profile: Profile,
    unit: MassUnit,
    today: LocalDate,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (Profile, () -> Unit) -> Unit,
) {
    fun save(changed: Profile) = onSave(changed, onDismiss)
    val pounds = unit == MassUnit.POUND
    when (item) {
        ProfileItem.NAME -> {
            var name by remember { mutableStateOf(profile.name.orEmpty()) }
            Sheet("Name", onDismiss) {
                Note("Only shown in the app. Leave it empty to go without.")
                TextEntry(name, "Name", placeholder = "Your name") { name = it }
                Problem(error)
                Spacer(Modifier.height(Space.lg))
                PrimaryButton("Save") { save(profile.copy(name = name.trim().ifEmpty { null })) }
            }
        }
        ProfileItem.BIRTH_DATE -> BirthDateSheet(profile, today, error, onDismiss, ::save)
        ProfileItem.SEX -> Sheet("Sex", onDismiss) {
            Note("Calories, VO2 max and Circlet Age use formulas that differ by sex.")
            listOf(Sex.FEMALE, Sex.MALE, Sex.UNSPECIFIED).forEachIndexed { index, sex ->
                if (index > 0) Divider()
                ListRow(if (sex == Sex.UNSPECIFIED) "Prefer not to say" else sex.words(), onClick = { save(profile.copy(sex = sex)) }) {
                    if (sex == profile.sex) Icon(Glyph.Check, Palette.Teal, 18.dp)
                }
            }
            Problem(error)
        }
        ProfileItem.HEIGHT -> {
            val start = profile.heightCm ?: 170.0
            NumberSheet(
                "Height", "Used with your weight to estimate calories.", error,
                range = if (pounds) HEIGHT_INCHES else HEIGHT_CM,
                start = if (pounds) start / CENTIMETRES_PER_INCH else start,
                unit = if (pounds) "" else "cm",
                option = if (pounds) ::feetAndInches else Int::toString,
                onDismiss = onDismiss,
            ) { save(profile.copy(heightCm = if (pounds) it * CENTIMETRES_PER_INCH else it)) }
        }
        ProfileItem.WEIGHT -> {
            val start = profile.weightKg ?: 70.0
            NumberSheet(
                "Weight", "Calories scale with body weight, so keep it current.", error,
                range = if (pounds) WEIGHT_LB else WEIGHT_KG,
                start = if (pounds) start * POUNDS_PER_KILOGRAM else start,
                unit = if (pounds) "lb" else "kg",
                tenths = true,
                onDismiss = onDismiss,
            ) { save(profile.copy(weightKg = if (pounds) it / POUNDS_PER_KILOGRAM else it)) }
        }
        ProfileItem.LEAN_MASS -> NumberSheet(
            "Lean body mass", "The share of your weight that is not fat, from a smart scale or a body scan. Circlet Age uses it.", error,
            range = LEAN_PERCENT, start = profile.leanMassPercent ?: 75.0, unit = "%", tenths = true,
            clear = if (profile.leanMassPercent != null) "Remove" else null,
            onClear = { save(profile.copy(leanMassPercent = null)) },
            onDismiss = onDismiss,
        ) { save(profile.copy(leanMassPercent = it)) }
        ProfileItem.MAX_HEART_RATE -> {
            val estimate = profile.ageOn(today)?.let(::estimatedMaxHeartRate)
            NumberSheet(
                "Max heart rate",
                "Sets your zones and strain. Enter it only if you have measured it" + (estimate?.let { "; your age suggests $it bpm." } ?: "."),
                error,
                range = MAX_HEART_RATE, start = (profile.maxHeartRateBpm ?: estimate ?: 190).toDouble(), unit = "bpm",
                clear = if (profile.maxHeartRateBpm != null) "Use the estimate from my age" else null,
                onClear = { save(profile.copy(maxHeartRateBpm = null)) },
                onDismiss = onDismiss,
            ) { save(profile.copy(maxHeartRateBpm = it.roundToInt())) }
        }
    }
}

@Composable
private fun BirthDateSheet(profile: Profile, today: LocalDate, error: String?, onDismiss: () -> Unit, onSave: (Profile) -> Unit) {
    var birth by remember { mutableStateOf(profile.birthDateToShow(today)) }
    val age = ageFrom(birth, today)
    Sheet("Date of birth", onDismiss) {
        Note("Your age sets your heart rate zones and what your numbers are compared with. It moves up on your birthday by itself.")
        DateWheel(birth, (today.year - AGES.last)..(today.year - AGES.first)) { birth = it }
        Text(
            if (age != null) "$age years old" else "Circlet works for ages ${AGES.first} to ${AGES.last}",
            style = title(17.sp, if (age != null) Palette.White else Palette.Warn),
            modifier = Modifier.padding(top = Space.lg),
        )
        Problem(error)
        Spacer(Modifier.height(Space.lg))
        PrimaryButton("Save", enabled = age != null) { onSave(profile.copy(birthDate = birth, ageYears = null)) }
    }
}

/** A number on a wheel of whole values, with a second wheel for its first decimal when [tenths] is set. */
@Composable
private fun NumberSheet(
    name: String,
    note: String,
    error: String?,
    range: IntRange,
    start: Double,
    unit: String,
    option: (Int) -> String = Int::toString,
    tenths: Boolean = false,
    clear: String? = null,
    onClear: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
) {
    val (firstWhole, firstTenth) = remember { splitNumber(start, range, tenths) }
    var whole by remember { mutableIntStateOf(firstWhole) }
    var tenth by remember { mutableIntStateOf(firstTenth) }
    Sheet(name, onDismiss) {
        Note(note)
        WheelWell {
            Wheel(range.map(option), whole - range.first, name, width = if (unit.isEmpty()) 140.dp else 84.dp, loop = false) { whole = range.first + it }
            if (tenths) {
                Text(".", style = number(26.sp))
                Wheel((0..9).map { "$it" }, tenth, "Tenths", width = 48.dp) { tenth = it }
            }
            if (unit.isNotEmpty()) Text(unit, style = title(17.sp, Palette.Dim), modifier = Modifier.padding(start = Space.sm))
        }
        Problem(error)
        Spacer(Modifier.height(Space.lg))
        PrimaryButton("Save") { onSave(whole + tenth / 10.0) }
        if (clear != null) QuietButton(clear, onClick = onClear)
    }
}

/** [value] as a whole number inside [range] and its first decimal, which is zero without [tenths]. */
internal fun splitNumber(value: Double, range: IntRange, tenths: Boolean): Pair<Int, Int> {
    if (!tenths) return value.roundToInt().coerceIn(range) to 0
    val scaled = (value * 10).roundToInt().coerceIn(range.first * 10, range.last * 10 + 9)
    return floor(scaled / 10.0).toInt() to scaled % 10
}

@Composable
private fun ColumnScope.Note(text: String) {
    Text(text, style = body(13.sp, Palette.Dim), modifier = Modifier.padding(bottom = Space.lg))
}

@Composable
private fun ColumnScope.Problem(error: String?) {
    if (error != null) Text(error, style = body(13.sp, Palette.Warn), modifier = Modifier.padding(top = Space.md))
}

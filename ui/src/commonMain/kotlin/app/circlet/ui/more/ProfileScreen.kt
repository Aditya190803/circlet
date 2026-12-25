package app.circlet.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.MassUnit
import app.circlet.core.Profile
import app.circlet.core.UserSettings
import app.circlet.core.ageOn
import app.circlet.core.estimatedMaxHeartRate
import app.circlet.core.showsCycle
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.design.Card
import app.circlet.ui.design.DatePattern
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.MenuGroup
import app.circlet.ui.design.MenuRows
import app.circlet.ui.design.Palette
import app.circlet.ui.design.ProgressSteps
import app.circlet.ui.design.Space
import app.circlet.ui.design.ToggleRow
import app.circlet.ui.design.body
import app.circlet.ui.design.caps
import app.circlet.ui.design.defaultLocale
import app.circlet.ui.design.number
import app.circlet.ui.design.title
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.todayIn

/** Who the numbers are worked out for. Each row opens a sheet that changes that one answer and saves it. */
@Composable
fun ProfileScreen(
    profile: Profile,
    settings: UserSettings,
    error: String?,
    onSave: (Profile, () -> Unit) -> Unit,
    onSettings: (UserSettings) -> Unit,
    onZones: () -> Unit,
    onHealthspan: () -> Unit,
    onUnits: () -> Unit,
    onBack: () -> Unit,
) {
    val today = Clock.System.todayIn(LocalTimeFormat.current.zone)
    val unit = settings.mass
    var open by rememberSaveable { mutableStateOf<ProfileItem?>(null) }
    val edit = { item: ProfileItem -> open = item }
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Profile", onBack = onBack)
        ScreenColumn {
            ProfileHero(profile, today)
            MenuGroup("About you") {
                ListRow("Name", Glyph.Edit, value = profile.name ?: "Add", valueColor = answerColor(profile.name), onClick = { edit(ProfileItem.NAME) })
                Divider()
                AboutRows(profile, today, edit)
            }
            MenuGroup("Body") {
                MenuRows(
                    { HeightRow(profile, unit, edit) },
                    { WeightRow(profile, unit, edit) },
                    {
                        ListRow(
                            "Lean body mass", Glyph.Target, "Optional, from a smart scale or scan",
                            value = profile.leanMassPercent?.let { "${it.trimmed()}%" } ?: "Add", valueColor = answerColor(profile.leanMassPercent),
                            onClick = { edit(ProfileItem.LEAN_MASS) },
                        )
                    },
                )
            }
            MenuGroup("Heart") {
                MenuRows(
                    {
                        val estimate = profile.ageOn(today)?.let(::estimatedMaxHeartRate)
                        val shown = profile.maxHeartRateBpm ?: estimate
                        ListRow(
                            "Max heart rate", Glyph.Heart,
                            if (profile.maxHeartRateBpm != null) "Set by you" else "Estimated from your age",
                            value = shown?.let { "$it bpm" } ?: "Add", valueColor = answerColor(shown),
                            onClick = { edit(ProfileItem.MAX_HEART_RATE) },
                        )
                    },
                    { ListRow("Heart rate zones", Glyph.Pulse, value = if (profile.customZones.isEmpty()) "Automatic" else "Your own", onClick = onZones) },
                )
            }
            MenuGroup("Uses your profile") {
                MenuRows(
                    { ListRow("Circlet Age", Glyph.Clock, onClick = onHealthspan) },
                    {
                        ToggleRow("Cycle tracking", settings.showsCycle(profile.sex), "Shows the period log in Health and More", Glyph.Calendar) {
                            onSettings(settings.copy(cycleTracking = it))
                        }
                    },
                    { ListRow("Units", Glyph.Ruler, value = if (unit == MassUnit.POUND) "lb, ft" else "kg, cm", onClick = onUnits) },
                )
            }
            Text(
                "Your details set your zones, calories and strain, and changing one rescores your days. They stay on this phone and in your own cloud backup if you use one.",
                style = body(13.sp, Palette.Faint),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
    open?.let { ProfileSheet(it, profile, unit, today, error, onDismiss = { open = null }, onSave = onSave) }
}

/** The four answers every estimate starts from, as onboarding asks for them. */
@Composable
fun EssentialRows(profile: Profile, unit: MassUnit, today: LocalDate, onEdit: (ProfileItem) -> Unit) {
    MenuGroup(null) {
        AboutRows(profile, today, onEdit)
        Divider()
        MenuRows({ HeightRow(profile, unit, onEdit) }, { WeightRow(profile, unit, onEdit) })
    }
}

@Composable
private fun AboutRows(profile: Profile, today: LocalDate, onEdit: (ProfileItem) -> Unit) {
    MenuRows(
        {
            val birth = profile.birthDate
            val age = profile.ageOn(today)
            ListRow(
                "Date of birth", Glyph.Calendar,
                when {
                    birth != null -> age?.let { "$it years old" }
                    age != null -> "Age $age for now. A date keeps it right every year."
                    else -> null
                },
                value = birth?.words() ?: "Add", valueColor = answerColor(birth),
                onClick = { onEdit(ProfileItem.BIRTH_DATE) },
            )
        },
        { ListRow("Sex", Glyph.Person, value = profile.sex.words(), valueColor = Palette.White, onClick = { onEdit(ProfileItem.SEX) }) },
    )
}

@Composable
private fun HeightRow(profile: Profile, unit: MassUnit, onEdit: (ProfileItem) -> Unit) = ListRow(
    "Height", Glyph.Ruler, value = profile.heightCm?.let { heightWords(it, unit) } ?: "Add", valueColor = answerColor(profile.heightCm),
    onClick = { onEdit(ProfileItem.HEIGHT) },
)

@Composable
private fun WeightRow(profile: Profile, unit: MassUnit, onEdit: (ProfileItem) -> Unit) = ListRow(
    "Weight", Glyph.Strength, value = profile.weightKg?.let { weightWords(it, unit) } ?: "Add", valueColor = answerColor(profile.weightKg),
    onClick = { onEdit(ProfileItem.WEIGHT) },
)

/** An answer reads as text; a missing one as something to tap. */
@Composable
private fun answerColor(answer: Any?) = if (answer != null) Palette.White else Palette.Teal

private fun LocalDate.words(): String = DatePattern("d MMM yyyy", defaultLocale()).format(this)

/** What every estimate needs and is not there yet, in the order the rows ask for it. Sex is left out: not saying is an answer. */
internal fun Profile.missing(): List<String> = listOfNotNull(
    "date of birth".takeIf { birthDate == null },
    "height".takeIf { heightCm == null },
    "weight".takeIf { weightKg == null },
)

/** The user's initials on the account colour, or a person until they give a name. */
@Composable
fun Avatar(name: String?, size: Dp) {
    val letters = initials(name)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Palette.Avatar)
            .border(1.dp, Palette.Ghost, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (letters == null) Icon(Glyph.Person, Palette.OnColor, size / 2) else Text(letters, style = title((size.value * 0.38f).sp, Palette.OnColor))
    }
}

@Composable
private fun ProfileHero(profile: Profile, today: LocalDate) {
    val missing = profile.missing()
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(profile.name, 68.dp)
            Spacer(Modifier.width(Space.lg))
            Column(Modifier.weight(1f)) {
                val age = profile.ageOn(today)
                if (profile.name != null) Text(profile.name.orEmpty(), style = title(19.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row {
                    Text(age?.toString() ?: "–", style = number(if (profile.name == null) 40.sp else 26.sp), modifier = Modifier.alignByBaseline())
                    Text(" YEARS OLD", style = caps(11.sp, Palette.Dim), modifier = Modifier.alignByBaseline())
                }
                Text(
                    if (missing.isEmpty()) "Your profile is complete" else "Add your ${missing.joinToString(", ")}",
                    style = body(13.sp, if (missing.isEmpty()) Palette.Faint else Palette.Dim),
                )
            }
        }
        if (missing.isNotEmpty()) {
            Spacer(Modifier.height(Space.lg))
            ProgressSteps(3 - missing.size, 3, Palette.Teal, Modifier.fillMaxWidth())
        }
    }
}

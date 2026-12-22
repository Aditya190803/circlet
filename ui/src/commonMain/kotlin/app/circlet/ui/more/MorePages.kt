package app.circlet.ui.more

import app.circlet.core.Activity
import app.circlet.core.HomeScore
import app.circlet.core.SHORTEST_DETECTED_MINUTES
import app.circlet.core.ThemeStyle
import app.circlet.core.DistanceUnit
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.ClockStyle
import app.circlet.core.FoundStrap
import app.circlet.core.MassUnit
import app.circlet.core.Profile
import app.circlet.core.UserSettings
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.core.showsCycle
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.ListRow
import app.circlet.ui.design.MenuGroup
import app.circlet.ui.design.MenuRows
import app.circlet.ui.design.ToggleRow
import app.circlet.ui.design.caps
import app.circlet.ui.design.ErrorState
import app.circlet.ui.design.LocalTimeFormat
import app.circlet.ui.design.Palette
import app.circlet.ui.design.PrimaryButton
import app.circlet.ui.design.Segmented
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.StatRow
import app.circlet.ui.design.body
import app.circlet.ui.state.PairingPhase
import app.circlet.ui.strap.PairingFix
import app.circlet.ui.strap.StrapFinder
import kotlin.time.Clock
import kotlinx.datetime.todayIn

@Composable
fun ProfileScreen(
    profile: Profile,
    settings: UserSettings,
    error: String?,
    onSave: (Profile, () -> Unit) -> Unit,
    onSettings: (UserSettings) -> Unit,
    onZones: () -> Unit,
    onBack: () -> Unit,
) {
    val unit = settings.mass
    val today = Clock.System.todayIn(LocalTimeFormat.current.zone)
    val draft = rememberProfileDraft(profile, unit, today)
    var edited by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val parsed = draft.toProfile(profile, unit, today)
    Column(Modifier.fillMaxSize().imePadding()) {
        DetailHeader("Profile", onBack = onBack)
        ScreenColumn {
            MenuGroup(null) {
                ProfileFields(draft, unit, showOptional = true) {
                    edited = true
                    saved = false
                }
            }
            if (error != null) Text(error, style = body(13.sp, Palette.Warn), modifier = Modifier.padding(horizontal = 4.dp))
            if (edited) {
                PrimaryButton(if (saved) "Saved" else "Save changes", enabled = !saved && parsed != null) {
                    parsed?.let { onSave(it) { saved = true } }
                }
            }
            MenuGroup("Uses your profile") {
                MenuRows(
                    { ListRow("Heart rate zones", Glyph.Heart, onClick = onZones) },
                    {
                        ToggleRow("Cycle tracking", settings.showsCycle(draft.sex), "Shows the period log in Health and More", Glyph.Calendar) {
                            onSettings(settings.copy(cycleTracking = it))
                        }
                    },
                )
            }
            Text(
                "Your details set your zones, calories and strain. They stay on this phone and in your own cloud backup if you use one.",
                style = body(13.sp, Palette.Faint),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun UnitsScreen(settings: UserSettings, onChange: (UserSettings) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Display and units", onBack = onBack)
        ScreenColumn {
            MenuGroup(null) {
                val themes = listOf(ThemeStyle.MATCH_SYSTEM, ThemeStyle.LIGHT, ThemeStyle.DARK)
                val clocks = listOf(ClockStyle.MATCH_SYSTEM, ClockStyle.H12, ClockStyle.H24)
                val masses = listOf(MassUnit.KILOGRAM, MassUnit.POUND)
                MenuRows(
                    { Choice("Theme", listOf("Match phone", "Light", "Dark"), themes.indexOf(settings.theme)) { onChange(settings.copy(theme = themes[it])) } },
                    { Choice("Clock", listOf("Match phone", "12-hour", "24-hour"), clocks.indexOf(settings.clock)) { onChange(settings.copy(clock = clocks[it])) } },
                    { Choice("Distance", listOf("Kilometres", "Miles"), settings.distance.ordinal) { onChange(settings.copy(distance = DistanceUnit.entries[it])) } },
                    { Choice("Weight", listOf("Kilograms", "Pounds"), masses.indexOf(settings.mass)) { onChange(settings.copy(mass = masses[it])) } },
                )
            }
            MenuGroup("Hide scores on Home") {
                HomeScore.entries.forEachIndexed { index, score ->
                    if (index > 0) Divider()
                    ToggleRow(score.name.lowercase().replaceFirstChar { it.uppercase() }, score in settings.hiddenScores) { on ->
                        onChange(settings.copy(hiddenScores = if (on) settings.hiddenScores + score else settings.hiddenScores - score))
                    }
                }
            }
            Text(
                "A hidden score stays covered on Home until you tap it, and is left out of the widget and reminders.",
                style = body(13.sp, Palette.Faint), modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private val DETECT_CHOICES = listOf(0, SHORTEST_DETECTED_MINUTES, 20, 30)

/** What Circlet picks up on its own. */
@Composable
fun DetectionScreen(settings: UserSettings, onChange: (UserSettings) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Activity detection", onBack = onBack)
        ScreenColumn {
            MenuGroup(null) {
                Choice("Add activities on their own", listOf("Off", "12 min+", "20 min+", "30 min+"), DETECT_CHOICES.indexOfLast { it <= settings.detectMinutes }) {
                    onChange(settings.copy(detectMinutes = DETECT_CHOICES[it]))
                }
            }
            Text(
                "Circlet adds an activity when your heart rate stays raised for this long, and names walks and runs from your phone's steps. " +
                    "A change applies the next time a day is scored. Activities you start or edit yourself always stay, and strain counts the effort either way.",
                style = body(13.sp, Palette.Faint), modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** A setting with a few fixed answers: its name over the choices. */
@Composable
internal fun Choice(name: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.padding(vertical = 14.dp)) {
        Text(name.uppercase(), style = caps(11.sp))
        Spacer(Modifier.height(10.dp))
        Segmented(options, selected, onSelect = onSelect)
    }
}

@Composable
fun PairScreen(
    phase: PairingPhase,
    scanning: Boolean,
    found: List<FoundStrap>,
    onScan: () -> Unit,
    onPair: (FoundStrap) -> Unit,
    onFix: (PairingFix) -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Pair a strap", onBack = onBack)
        ScreenColumn {
            Text(
                "Remove the strap from the official app and from Android Bluetooth settings first. Then keep it within arm's reach and pick it below.",
                style = body(15.sp),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            Card { StrapFinder(phase, scanning, found, onScan, onPair, onFix) }
        }
    }
}

/** One `##` section of NOTICE.md: prose paragraphs and fenced licence text, in order. */
data class NoticeSection(val heading: String?, val blocks: List<NoticeBlock>)

data class NoticeBlock(val text: String, val fenced: Boolean)

/** Reads the small part of Markdown that NOTICE.md uses: `#` headings, paragraphs and fences. */
fun parseNotice(markdown: String): List<NoticeSection> {
    val sections = ArrayList<NoticeSection>()
    var heading: String? = null
    var blocks = ArrayList<NoticeBlock>()
    val pending = ArrayList<String>()
    var fenced = false
    fun flush() {
        if (pending.isNotEmpty()) blocks += NoticeBlock(pending.joinToString(if (fenced) "\n" else " ").trim('\n'), fenced)
        pending.clear()
    }
    fun close() {
        flush()
        if (heading != null || blocks.isNotEmpty()) sections += NoticeSection(heading, blocks)
        blocks = ArrayList()
    }
    for (line in markdown.lines()) {
        when {
            line.startsWith("```") -> {
                flush()
                fenced = !fenced
            }
            fenced -> pending += line
            line.startsWith("## ") -> {
                close()
                heading = line.removePrefix("## ").trim()
            }
            line.startsWith("# ") -> Unit
            line.isBlank() -> flush()
            else -> pending += line.trim()
        }
    }
    close()
    return sections
}

@Composable
fun AboutScreen(version: String, notice: String?, noticeMissing: Boolean, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        DetailHeader("About", onBack = onBack)
        ScreenColumn {
            Card("Circlet") {
                StatRow("Version", version)
                Spacer(Modifier.height(6.dp))
                Text(
                    "A local companion for WHOOP 4.0 and WHOOP 5.0 / MG straps. It is not made by, or affiliated with, WHOOP.",
                    style = body(14.sp),
                )
            }
            Card("How scores are made") {
                Text(
                    "Sleep, recovery and strain are calculated on this phone from the heart rate, beat-to-beat and movement data your strap records. " +
                        "A number that cannot be supported is left empty with the reason. " +
                        "They are independent estimates and not medical advice.",
                    style = body(14.sp),
                )
            }
            Card("Privacy") {
                Text(
                    "Your history is stored on this phone. If you connect your personal Firebase account, Circlet backs it up there over HTTPS, and your database rules restrict access to your signed-in account. The daily update check asks GitHub for the latest version and sends nothing about you. Nothing else leaves the phone.",
                    style = body(14.sp),
                )
            }
            when {
                noticeMissing -> ErrorState("The licence text is missing from this build.")
                notice == null -> Card("Licences") {
                    Skeleton(Modifier.fillMaxWidth().height(14.dp))
                    Spacer(Modifier.height(10.dp))
                    Skeleton(Modifier.fillMaxWidth(0.7f).height(14.dp))
                }
                else -> MenuGroup("Licences") {
                    val sections = remember(notice) { parseNotice(notice) }
                    sections.forEachIndexed { index, section ->
                        if (index > 0) Divider()
                        Licence(section)
                    }
                }
            }
        }
    }
}

/** One notice, closed until it is tapped: the full texts run to several screens. */
@Composable
private fun Licence(section: NoticeSection) {
    var open by rememberSaveable(section.heading) { mutableStateOf(false) }
    ListRow(section.heading ?: "Overview", onClick = { open = !open }) {
        Icon(if (open) Glyph.ChevronUp else Glyph.ChevronDown, Palette.Faint, 16.dp)
    }
    if (!open) return
    Column(Modifier.padding(bottom = 14.dp)) {
        section.blocks.forEachIndexed { i, block ->
            if (i > 0) Spacer(Modifier.height(10.dp))
            if (block.fenced) {
                Text(
                    block.text,
                    style = body(11.sp, Palette.Dim),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Shapes.chip)
                        .background(Palette.CardRaised)
                        .padding(12.dp),
                )
            } else {
                Text(block.text, style = body(14.sp))
            }
        }
    }
}

/** NOTICE.md as packaged into the app. Null while reading, [Result.failure] if absent. */
@Composable
expect fun rememberNotice(): Result<String>?

package app.circlet.ui.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.circlet.core.ThemeStyle
import kotlin.reflect.KProperty
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import org.jetbrains.compose.resources.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.ui.resources.Res
import app.circlet.ui.resources.barlow_bold
import app.circlet.ui.resources.barlow_medium
import app.circlet.ui.resources.barlow_semibold
import app.circlet.ui.resources.figtree
import app.circlet.core.SleepStage

/**
 * Every colour the app draws with. Text on [Card] or the background uses [White], [Dim] or
 * [Faint]; [Ghost] and [Track] are for outlines and tracks only because they fail text contrast.
 */
/** Recovery scores from this value up are green; from [RECOVERY_MID_FROM] up to it, yellow; below, red. */
const val RECOVERY_HIGH_FROM = 67
const val RECOVERY_MID_FROM = 34

/** A value for each theme, read through [Palette.light] so whatever draws with it follows a change of theme. */
private class Tone<T>(private val dark: T, private val light: T) {
    operator fun getValue(owner: Any?, property: KProperty<*>): T = if (Palette.light) light else dark
}

private fun <T> tone(dark: T, light: T) = Tone(dark, light)

private fun flat(top: Long, bottom: Long) = Brush.verticalGradient(listOf(Color(top), Color(bottom)))

object Palette {
    /** Set by [CircletTheme]. Every colour below follows it, so the whole app changes together. */
    var light by mutableStateOf(false)
        internal set

    /** A faint wash over whatever is underneath: a shaded column, an unticked row. */
    val Veil by tone(Color(0x14FFFFFF), Color(0x0F000000))
    val Mark by tone(Color(0x66FFFFFF), Color(0x66000000))
    val Muted by tone(Color(0xFF4A4F52), Color(0xFFC5CBCF))

    /** Set into a card: a segmented track, a status line. */
    val Inset by tone(Color(0xFF21272B), Color(0xFFE6EAEC))
    val Sunken by tone(Color(0xFF090B0D), Color(0xFFDDE3E6))
    val Note by tone(Color(0xFF243A4A), Color(0xFFDDEAF4))
    val ShimmerLow by tone(Color(0xFF282F34), Color(0xFFE3E8EA))
    val ShimmerHigh by tone(Color(0xFF3A444B), Color(0xFFF4F6F7))
    val BgTop by tone(Color(0xFF283339), Color(0xFFE9EEF1))
    val BgMid by tone(Color(0xFF1A2227), Color(0xFFEEF2F4))
    val BgBottom by tone(Color(0xFF101518), Color(0xFFF3F5F6))
    val Card by tone(Color(0xFF2A3033), Color(0xFFFFFFFF))
    val CardTop by tone(Color(0xFF31373B), Color(0xFFFFFFFF))
    val CardRaised by tone(Color(0xFF414548), Color(0xFFF1F4F5))
    val CardLine by tone(Color(0x14FFFFFF), Color(0x14000000))

    /** The recessed panel under a large dial that holds what fed the score. */
    val Well by tone(Color(0xFF13181C), Color(0xFFE9EDEF))
    val WellEdge by tone(Color(0x0FFFFFFF), Color(0x0F000000))
    val Nav by tone(Color(0xFF1F272D), Color(0xFFFFFFFF))
    val Chip by tone(Color(0xFF454F53), Color(0xFFFFFFFF))
    val Button by tone(Color(0xFF3A4146), Color(0xFFE6EAEC))
    val Track by tone(Color(0xFF343A3F), Color(0xFFDFE4E7))
    val Scrim by tone(Color(0xB3080B0D), Color(0x66101518))
    /** Text and marks: white on the dark theme, near-black ink on the light one. */
    val White by tone(Color.White, Color(0xFF14191C))

    /** Text and marks on a filled colour, white in both themes. */
    val OnColor = Color.White
    val Dim by tone(Color(0xFFC0C1C2), Color(0xFF454C50))
    val Faint by tone(Color(0xFF959799), Color(0xFF646B70))
    val Ghost by tone(Color(0x40FFFFFF), Color(0x33000000))
    val Strain by tone(Color(0xFF0093E7), Color(0xFF0077C2))
    /** [Strain] deepened until a white number on it passes 4.5:1. */
    val StrainTile = Color(0xFF0077C2)
    val StrainTarget by tone(Color(0xFF5A6166), Color(0xFFB7BFC4))
    val Sleep by tone(Color(0xFF7BA1BB), Color(0xFF4C7A98))
    val RecoveryHigh by tone(Color(0xFF19EC06), Color(0xFF0E8F3C))
    val RecoveryMid by tone(Color(0xFFFFDE00), Color(0xFFB87A00))
    val RecoveryLow by tone(Color(0xFFFF0026), Color(0xFFD61F3A))
    val RecoveryNone by tone(Color(0xFF597483), Color(0xFF6F8896))
    val Neutral by tone(Color(0xFF67AEE6), Color(0xFF2F7DBB))

    /** WHOOP's action colour: positive trends, toggles, "within range". */
    val Teal by tone(Color(0xFF00F19F), Color(0xFF00805A))
    val Coach by tone(Color(0xFF6E9CFF), Color(0xFF3D6FE0))

    /** [RecoveryLow] lifted until small text passes 4.5:1 on [Card]. */
    val Danger by tone(Color(0xFFFF5C73), Color(0xFFC4213F))
    val Warn by tone(Color(0xFFFFA722), Color(0xFFB25E00))
    val Awake by tone(Color(0xFFC8C8C8), Color(0xFF9AA1A5))
    val Light by tone(Color(0xFFA4A3F1), Color(0xFF7F7DE0))
    val Deep by tone(Color(0xFFFA95FA), Color(0xFFD25BD2))
    val Rem by tone(Color(0xFFAC5AED), Color(0xFF8E3FCB))

    // One blue that gets stronger with effort, so zones read as more or less of the same thing.
    private val Zone0 by tone(Color(0xFF52606A), Color(0xFFC3CCD2))
    private val Zone1 by tone(Color(0xFF2F6286), Color(0xFFA5D0EE))
    private val Zone2 by tone(Color(0xFF1C7DB9), Color(0xFF6BB3E2))
    private val Zone3 by tone(Color(0xFF0093E7), Color(0xFF2B8FCE))
    private val Zone4 by tone(Color(0xFF55BDF8), Color(0xFF0B6BAA))
    private val Zone5 by tone(Color(0xFFB4E3FF), Color(0xFF07466F))
    val Zones: List<Color> get() = listOf(Zone0, Zone1, Zone2, Zone3, Zone4, Zone5)
    val StressLow get() = Neutral
    val StressMid get() = Teal
    val StressHigh get() = Warn

    val Background by tone(
        Brush.verticalGradient(0f to Color(0xFF283339), 0.15f to Color(0xFF1A2227), 0.45f to Color(0xFF101518)),
        Brush.verticalGradient(0f to Color(0xFFE4EBEF), 0.3f to Color(0xFFF3F5F6)),
    )
    val CardFill by tone(flat(0xFF31373B, 0xFF2A3033), flat(0xFFFFFFFF, 0xFFFFFFFF))
    val CardRim by tone(flat(0x20FFFFFF, 0x06FFFFFF), flat(0x14000000, 0x1A000000))
    val NavRim by tone(flat(0x28FFFFFF, 0x0AFFFFFF), flat(0x14000000, 0x24000000))
    val NavFill by tone(flat(0xF0252F36, 0xF51A2228), flat(0xF7FFFFFF, 0xF7FFFFFF))
    val Outlook by tone(
        Brush.horizontalGradient(listOf(Color(0xFF887D6F), Color(0xFF6B6F6E), Color(0xFF4A5B68))),
        Brush.horizontalGradient(listOf(Color(0xFFF1E4D1), Color(0xFFE8EAE8), Color(0xFFD5E3EE))),
    )
    val Avatar = Brush.linearGradient(listOf(Color(0xFF8A4BFF), Color(0xFF5D22DF)))
    val HealthSky by tone(
        Brush.verticalGradient(0f to Color(0xFF27484F), 0.32f to Color(0xFF1F2C31), 0.8f to Color(0xFF101518)),
        Brush.verticalGradient(0f to Color(0xFFD3E9EA), 0.32f to Color(0xFFEAF1F2), 0.8f to Color(0xFFF3F5F6)),
    )

    /** WHOOP's journal sky: warm sand at the top fading into the app's own ground. */
    val JournalSky by tone(
        Brush.verticalGradient(
            0f to Color(0xFFC8AC8B), 0.1f to Color(0xFFC2A888), 0.2f to Color(0xFF999083), 0.27f to Color(0xFF6C6D69),
            0.34f to Color(0xFF4B565C), 0.42f to Color(0xFF2E414F), 0.55f to Color(0xFF1E2A31), 0.75f to Color(0xFF101518),
        ),
        Brush.verticalGradient(0f to Color(0xFFF3DFC4), 0.3f to Color(0xFFF3EBE0), 0.6f to Color(0xFFF3F5F6)),
    )

    fun recovery(value: Int?) = when {
        value == null -> RecoveryNone
        value >= RECOVERY_HIGH_FROM -> RecoveryHigh
        value >= RECOVERY_MID_FROM -> RecoveryMid
        else -> RecoveryLow
    }

    fun stage(stage: SleepStage) = when (stage) {
        SleepStage.AWAKE -> Awake
        SleepStage.LIGHT -> Light
        SleepStage.DEEP -> Deep
        SleepStage.REM -> Rem
    }

    fun stress(score: Double) = when {
        score >= 67 -> StressHigh
        score >= 34 -> StressMid
        else -> StressLow
    }
}

object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Horizontal inset of scrolling screens, and the gap between their cards. */
    val screen = 16.dp
    val cardGap = 12.dp

    /** Horizontal inset of onboarding and other full-page text. */
    val page = 24.dp

    /** Smallest touch target. */
    val touch = 48.dp
}

object Shapes {
    val card = RoundedCornerShape(10.dp)
    val control = RoundedCornerShape(10.dp)
    val chip = RoundedCornerShape(8.dp)
    val tile = RoundedCornerShape(6.dp)
    val bar = RoundedCornerShape(3.dp)
    val sheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val pill = CircleShape
}

/** Durations in milliseconds. Screens fade and rise in; they do not slide across. */
object Motion {
    const val ENTER = 240
    const val RISE = 280
    const val EXIT = 120
    const val RING = 1100
    const val STEP = 320
}

/** Font resources load inside composition, so [CircletTheme] provides the two families to everything under it. */
private data class Fonts(val barlow: FontFamily, val figtree: FontFamily)

private val LocalFonts = staticCompositionLocalOf { Fonts(FontFamily.Default, FontFamily.Default) }

@Composable
private fun fonts() = Fonts(
    barlow = FontFamily(
        Font(Res.font.barlow_medium, FontWeight.Medium),
        Font(Res.font.barlow_semibold, FontWeight.SemiBold),
        Font(Res.font.barlow_bold, FontWeight.Bold),
    ),
    figtree = FontFamily(figtree(300), figtree(400), figtree(500), figtree(600), figtree(700)),
)

@OptIn(ExperimentalTextApi::class)
@Composable
private fun figtree(weight: Int) =
    Font(Res.font.figtree, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Barlow: FontFamily
    @Composable @ReadOnlyComposable get() = LocalFonts.current.barlow

val Figtree: FontFamily
    @Composable @ReadOnlyComposable get() = LocalFonts.current.figtree

/** The smallest text the app sets, whatever a screen asks for. */
private const val SMALLEST_SP = 11.5f

private fun TextUnit.readable() = maxOf(value, SMALLEST_SP).sp

/** Names for rows, captions and small print, in sentence case. */
@Composable
@ReadOnlyComposable
fun label(size: TextUnit = 13.sp, color: Color = Palette.Dim) =
    TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Medium, fontSize = size.readable(), color = color)

/** WHOOP's headline style: bold capitals, tracked a tenth of an em. Card titles, row names, buttons. */
@Composable
@ReadOnlyComposable
fun caps(size: TextUnit = 11.sp, color: Color = Palette.White) =
    TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Bold, fontSize = maxOf(size.value, 11f).sp, color = color, letterSpacing = (size.value * 0.08f).sp)

/** Tabular numerals so values do not shift as they change. */
@Composable
@ReadOnlyComposable
fun number(size: TextUnit, color: Color = Palette.White) =
    TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = size.readable(), color = color, fontFeatureSettings = "tnum")

@Composable
@ReadOnlyComposable
fun body(size: TextUnit = 14.sp, color: Color = Palette.Dim) =
    TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Normal, fontSize = size, color = color, lineHeight = size * 1.38)

@Composable
@ReadOnlyComposable
fun title(size: TextUnit = 19.sp, color: Color = Palette.White) =
    TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = size, color = color, lineHeight = size * 1.2)

/** The thin, widely spaced CIRCLET mark above the dials. */
@Composable
@ReadOnlyComposable
fun wordmark(size: TextUnit = 16.sp, color: Color = Palette.White) =
    TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Light, fontSize = size, color = color, letterSpacing = (size.value * 0.3f).sp)

@Composable
fun CircletTheme(timeFormat: TimeFormat, style: ThemeStyle = ThemeStyle.DARK, content: @Composable () -> Unit) {
    val light = when (style) {
        ThemeStyle.DARK -> false
        ThemeStyle.LIGHT -> true
        ThemeStyle.MATCH_SYSTEM -> !isSystemInDarkTheme()
    }
    // Set before anything below reads it, so the first frame is already in the right theme.
    if (Palette.light != light) Palette.light = light
    SystemBarIcons(dark = light)
    val base = if (light) lightColorScheme() else darkColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
            primary = Palette.White,
            surface = Palette.Card,
            background = Palette.BgBottom,
            onSurface = Palette.White,
            onBackground = Palette.White,
        ),
    ) {
        CompositionLocalProvider(LocalTimeFormat provides timeFormat, LocalFonts provides fonts(), content = content)
    }
}

package app.circlet.ui.design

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

object Palette {
    val BgTop = Color(0xFF283339)
    val BgMid = Color(0xFF1A2227)
    val BgBottom = Color(0xFF101518)
    val Card = Color(0xFF2A3033)
    val CardTop = Color(0xFF31373B)
    val CardRaised = Color(0xFF414548)
    val CardLine = Color(0x14FFFFFF)

    /** The recessed panel under a large dial that holds what fed the score. */
    val Well = Color(0xFF13181C)
    val WellEdge = Color(0x0FFFFFFF)
    val Nav = Color(0xFF1F272D)
    val Chip = Color(0xFF454F53)
    val Button = Color(0xFF3A4146)
    val Track = Color(0xFF343A3F)
    val Scrim = Color(0xB3080B0D)
    val White = Color.White
    val Dim = Color(0xFFC0C1C2)
    val Faint = Color(0xFF959799)
    val Ghost = Color(0x40FFFFFF)
    val Strain = Color(0xFF0093E7)
    val StrainTarget = Color(0xFF5A6166)
    val Sleep = Color(0xFF7BA1BB)
    val RecoveryHigh = Color(0xFF19EC06)
    val RecoveryMid = Color(0xFFFFDE00)
    val RecoveryLow = Color(0xFFFF0026)
    val RecoveryNone = Color(0xFF597483)
    val Neutral = Color(0xFF67AEE6)

    /** WHOOP's action colour: positive trends, toggles, "within range". */
    val Teal = Color(0xFF00F19F)
    val Coach = Color(0xFF6E9CFF)

    /** [RecoveryLow] lifted until small text passes 4.5:1 on [Card]. */
    val Danger = Color(0xFFFF5C73)
    val Warn = Color(0xFFFFA722)
    val Awake = Color(0xFFC8C8C8)
    val Light = Color(0xFFA4A3F1)
    val Deep = Color(0xFFFA95FA)
    val Rem = Color(0xFFAC5AED)
    val Zones = listOf(
        Color(0xFF597483), Color(0xFFADC2CD), Color(0xFF479AC2),
        Color(0xFF59B996), Color(0xFFFCAC5D), Color(0xFFFF6422),
    )
    val StressLow = Neutral
    val StressMid = Teal
    val StressHigh = Warn

    val Background = Brush.verticalGradient(0f to BgTop, 0.15f to BgMid, 0.45f to BgBottom)
    val CardFill = Brush.verticalGradient(listOf(CardTop, Card))
    val CardRim = Brush.verticalGradient(listOf(Color(0x20FFFFFF), Color(0x06FFFFFF)))
    val NavRim = Brush.verticalGradient(listOf(Color(0x28FFFFFF), Color(0x0AFFFFFF)))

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

/** Names for rows, captions and small print, in sentence case and never under 10 sp. */
@Composable
@ReadOnlyComposable
fun label(size: TextUnit = 13.sp, color: Color = Palette.Dim) =
    TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Medium, fontSize = maxOf(size.value, 10f).sp, color = color)

/** WHOOP's headline style: bold capitals, tracked a tenth of an em. Card titles, row names, buttons. */
@Composable
@ReadOnlyComposable
fun caps(size: TextUnit = 11.sp, color: Color = Palette.White) =
    TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Bold, fontSize = size, color = color, letterSpacing = (size.value * 0.1f).sp)

/** Tabular numerals so values do not shift as they change. */
@Composable
@ReadOnlyComposable
fun number(size: TextUnit, color: Color = Palette.White) =
    TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = size, color = color, fontFeatureSettings = "tnum")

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
fun CircletTheme(timeFormat: TimeFormat, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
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

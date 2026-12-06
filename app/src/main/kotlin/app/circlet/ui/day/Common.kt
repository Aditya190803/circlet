package app.circlet.ui.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.DaySummary
import app.circlet.core.LinkState
import app.circlet.core.StrapState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.IconButton
import app.circlet.ui.design.Palette
import app.circlet.ui.design.Space
import app.circlet.ui.design.dateTitle
import app.circlet.ui.design.label
import app.circlet.ui.design.caps
import app.circlet.ui.design.number
import app.circlet.ui.design.Icon
import app.circlet.ui.design.narrowDay
import java.time.LocalDate
import kotlin.math.roundToInt

/** The scrolling body every tab and pushed screen shares: one column of cards. */
@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.screen),
        verticalArrangement = Arrangement.spacedBy(Space.cardGap),
    ) {
        content()
        Spacer(Modifier.height(Space.lg + app.circlet.ui.LocalBottomInset.current))
    }
}

/**
 * Title bar for a detail or pushed screen. A null [onBack] leaves the back slot empty;
 * [action] fills the slot opposite it with one touch-sized control.
 */
@Composable
fun DetailHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconButton(Glyph.ChevronLeft, "Back", onClick = onBack) else Spacer(Modifier.size(Space.touch))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title.uppercase(), style = caps(12.sp))
            if (subtitle != null) Text(subtitle, style = label(10.sp, Palette.Faint))
        }
        if (action != null) action() else Spacer(Modifier.width(Space.touch))
    }
}

/** Home's bar: profile, the date pill with its two arrows, and the strap's battery. */
@Composable
fun TopBar(
    date: LocalDate,
    today: LocalDate,
    strap: StrapState,
    onShift: (Long) -> Unit,
    onProfile: () -> Unit,
    onStrap: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(Space.touch)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Profile", onClick = onProfile),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF8A4BFF), Color(0xFF6A2BF0)))),
                contentAlignment = Alignment.Center,
            ) { Icon(Glyph.Person, Palette.White, 18.dp) }
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier
                .height(32.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF313B3F)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(Glyph.ChevronLeft, "Previous day", modifier = Modifier.size(36.dp)) { onShift(-1) }
            Box(
                Modifier
                    .height(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Palette.Chip)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text(dateTitle(date, today).uppercase(), style = caps(10.sp)) }
            IconButton(Glyph.ChevronRight, "Next day", tint = if (date < today) Palette.White else Palette.Ghost, enabled = date < today, modifier = Modifier.size(36.dp)) { onShift(1) }
        }
        Spacer(Modifier.weight(1f))
        val connected = strap.link == LinkState.CONNECTED
        val percent = strap.batteryPercent?.roundToInt()
        Row(
            Modifier
                .height(Space.touch)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Strap status", onClick = onStrap)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (connected && percent != null) "$percent%" else "",
                style = number(12.sp, if ((percent ?: 100) < 20) Palette.Danger else Palette.White),
            )
            Spacer(Modifier.width(6.dp))
            Box {
                Icon(Glyph.Strap, if (connected) Palette.White else Palette.Faint, 26.dp)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (connected) Palette.Teal else Palette.Faint),
                )
            }
        }
    }
}

/** A mean worth showing: two or more real values. */
fun average(values: List<Double>): Double? = if (values.size >= 2) values.average() else null

fun List<DaySummary>.dayLabels(): List<String> = map { it.date.narrowDay() }

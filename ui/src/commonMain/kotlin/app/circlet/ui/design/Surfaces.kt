package app.circlet.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.AbsentReason
import app.circlet.core.Metric

@Composable
fun Card(
    title: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(Shapes.card)
            .background(Palette.CardFill)
            .border(1.dp, Palette.CardRim, Shapes.card)
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.985f, role = Role.Button, onClick = onClick) else Modifier)
            .padding(16.dp),
    ) {
        if (title != null) {
            Row(Modifier.heightIn(min = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title.uppercase(), style = caps(11.sp), modifier = Modifier.weight(1f))
                trailing?.invoke()
            }
            Spacer(Modifier.height(14.dp))
        }
        content()
    }
}

@Composable
fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Palette.CardLine),
    )
}

/** A block with a smooth diagonal shimmer where content is still loading. */
@Composable
fun Skeleton(modifier: Modifier = Modifier) {
    val brush = shimmerBrush()
    Box(
        modifier
            .clip(Shapes.bar)
            .background(brush),
    )
}

/** The short dash that stands where a number would be. */
@Composable
fun AbsentDash(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = 22.dp, height = 3.dp)
            .clip(Shapes.bar)
            .background(Palette.Ghost),
    )
}

/** A small outlined word beside a name, such as ESTIMATE. */
@Composable
fun Tag(text: String, color: Color = Palette.Faint) {
    Text(
        text,
        style = label(9.sp, color),
        modifier = Modifier
            .border(1.dp, Palette.Ghost, Shapes.tile)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * One named value.
 * A null [value] draws the dash, and [absent] says why underneath the name.
 */
@Composable
fun StatRow(
    name: String,
    value: String?,
    unit: String = "",
    color: Color = Palette.White,
    note: String? = null,
    absent: AbsentReason? = null,
    tag: String? = null,
    loading: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(Shapes.tile)
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.985f, role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name.uppercase(), style = caps(10.sp))
                if (tag != null) {
                    Spacer(Modifier.width(8.dp))
                    Tag(tag)
                }
            }
            val under = if (value == null && !loading) absent?.words() ?: note else note
            if (under != null) {
                val reason = value == null && absent != null && !loading
                Text(
                    under,
                    style = if (reason) body(12.sp, Palette.Faint) else label(10.sp, Palette.Faint),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        when {
            loading -> Skeleton(Modifier.size(width = 48.dp, height = 16.dp))
            value == null -> AbsentDash()
            else -> {
                Text(value, style = number(20.sp, color))
            }
        }
        if (unit.isNotEmpty() && !loading) Text(" $unit", style = label(10.sp, Palette.Faint))
        if (onClick != null) Icon(Glyph.ChevronRight, Palette.Faint, 16.dp, Modifier.padding(start = 6.dp))
    }
}

/** [StatRow] fed straight from a core [Metric]: value and absent reason in one. */
@Composable
fun <T : Any> MetricRow(
    name: String,
    metric: Metric<T>,
    unit: String = "",
    color: Color = Palette.White,
    note: String? = null,
    tag: String? = null,
    onClick: (() -> Unit)? = null,
    format: (T) -> String,
) {
    StatRow(
        name = name,
        value = metric.value?.let(format),
        unit = unit,
        color = color,
        note = note,
        absent = metric.absentReason,
        tag = tag,
        onClick = onClick,
    )
}

/**
 * One value in a grid of statistics: the name above, the number below.
 * A null [value] draws the dash, and [absent] says why.
 */
@Composable
fun StatCell(
    name: String,
    value: String?,
    unit: String = "",
    absent: AbsentReason? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(vertical = 10.dp)) {
        Text(name.uppercase(), style = caps(9.5.sp, Palette.Faint), maxLines = 1)
        Spacer(Modifier.height(4.dp))
        if (value == null) {
            AbsentDash(Modifier.padding(vertical = 11.dp))
            if (absent != null) Text(absent.words(), style = body(12.sp, Palette.Faint))
        } else {
            Row {
                Text(value, style = number(20.sp), modifier = Modifier.alignByBaseline())
                if (unit.isNotEmpty()) Text(" $unit", style = label(10.sp, Palette.Faint), modifier = Modifier.alignByBaseline())
            }
        }
    }
}

/**
 * A large number over its caption, used in pairs across a card.
 * A null [value] draws the dash, and [absent] says why under the caption.
 */
@Composable
fun Figure(
    value: String?,
    caption: String,
    color: Color = Palette.White,
    absent: AbsentReason? = null,
    alignEnd: Boolean = false,
    loading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        when {
            loading -> Skeleton(Modifier.padding(vertical = 13.dp).size(width = 72.dp, height = 16.dp))
            value == null -> AbsentDash(Modifier.padding(vertical = 19.dp).size(width = 30.dp, height = 4.dp))
            else -> Text(value, style = number(30.sp, color))
        }
        Text(caption.uppercase(), style = caps(9.5.sp, Palette.Dim))
        if (value == null && absent != null && !loading) {
            Text(absent.words(), style = body(12.sp, Palette.Faint), modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Outline placeholder for a row that will exist once the strap has something to say. */
@Composable
fun GhostRow(glyph: Glyph, title: String, text: String) {
    Row(
        Modifier
            .heightIn(min = 56.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 64.dp, height = 36.dp)
                .border(1.dp, Palette.Ghost, Shapes.tile),
            contentAlignment = Alignment.Center,
        ) { Icon(glyph, Palette.Faint, 18.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title.uppercase(), style = caps(10.5.sp, Palette.Dim))
            Text(text, style = body(12.sp, Palette.Faint))
        }
    }
}

/** A row led by a filled tile holding its headline number: a sleep, a nap, an activity. Drawn as WHOOP's raised activity row. */
@Composable
fun TileRow(
    tile: String?,
    color: Color,
    title: String,
    subtitle: String,
    glyph: Glyph? = null,
    detail: String? = null,
    trailing: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(Shapes.card)
            .background(Palette.CardRaised)
            .border(1.dp, Palette.CardRim, Shapes.card)
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.98f, role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .size(width = 100.dp, height = 40.dp)
                .clip(Shapes.tile)
                .then(if (tile != null) Modifier.background(color) else Modifier.border(1.dp, Palette.Ghost, Shapes.tile)),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) Icon(glyph, Palette.OnColor, 19.dp, Modifier.padding(end = 8.dp), filled = true)
            if (tile != null) Text(tile, style = number(15.sp, Palette.OnColor)) else AbsentDash()
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title.uppercase(), style = caps(10.5.sp))
            if (detail != null) Text(detail, style = label(10.sp, Palette.Faint), modifier = Modifier.padding(top = 2.dp))
        }
        Text(
            trailing ?: subtitle,
            style = number(10.sp, Palette.Dim).copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End),
            modifier = Modifier.padding(horizontal = 8.dp).widthIn(max = 96.dp),
        )
        Box(Modifier.size(width = 2.5.dp, height = 24.dp).clip(Shapes.bar).background(color))
        Spacer(Modifier.width(2.dp))
    }
}

/** A settings-style row: glyph, name, optional line of detail, then a value, a control or a chevron. */
@Composable
fun ListRow(
    title: String,
    glyph: Glyph? = null,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color = Palette.Dim,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(Shapes.tile)
            .then(if (onClick != null) Modifier.pressable(enabled = enabled, pressedScale = 0.985f, role = Role.Button, onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            Icon(glyph, Palette.Dim, 22.dp)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title.uppercase(), style = caps(11.sp))
            if (subtitle != null) Text(subtitle, style = label(10.5.sp, Palette.Faint), modifier = Modifier.padding(top = 2.dp))
        }
        if (value != null) Text(value, style = label(12.sp, valueColor), modifier = Modifier.padding(start = 12.dp))
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        } else if (onClick != null) {
            Icon(Glyph.ChevronRight, Palette.Faint, 16.dp, Modifier.padding(start = 6.dp))
        }
    }
}

/**
 * The single contextual card a screen shows when something needs saying.
 * [footer] holds a progress bar or steps under the text.
 */
@Composable
fun NoticeCard(
    glyph: Glyph,
    heading: String,
    text: String,
    tint: Color = Palette.White,
    action: String? = null,
    onAction: () -> Unit = {},
    footer: (@Composable () -> Unit)? = null,
) {
    Card {
        Row {
            Icon(glyph, tint, 20.dp, Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(heading.uppercase(), style = caps(11.sp))
                Spacer(Modifier.height(6.dp))
                Text(text, style = body(13.sp))
            }
        }
        if (footer != null) {
            Spacer(Modifier.height(16.dp))
            footer()
        }
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            PrimaryButton(action, onClick = onAction)
        }
    }
}

/** A whole card that has nothing to show yet, and says what will fill it. */
@Composable
fun EmptyState(glyph: Glyph, heading: String, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .border(1.dp, Palette.Ghost, Shapes.pill),
            contentAlignment = Alignment.Center,
        ) { Icon(glyph, Palette.Faint, 24.dp) }
        Spacer(Modifier.height(12.dp))
        Text(heading.uppercase(), style = caps(10.5.sp, Palette.Dim))
        Spacer(Modifier.height(4.dp))
        Text(text, style = body(13.sp, Palette.Faint), textAlign = TextAlign.Center)
    }
}

/** Something failed that the user can retry. */
@Composable
fun ErrorState(text: String, onRetry: (() -> Unit)? = null) {
    NoticeCard(
        Glyph.Warning,
        "Something went wrong",
        text,
        tint = Palette.Warn,
        action = if (onRetry != null) "Try again" else null,
        onAction = onRetry ?: {},
    )
}

/** A small capitals heading over one card of rows, for menus and settings. Rows are separated by [Divider]s. */
@Composable
fun MenuGroup(title: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            Text(title.uppercase(), style = caps(11.sp, Palette.Dim), modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 10.dp))
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(Shapes.card)
                .background(Palette.CardFill)
                .border(1.dp, Palette.CardRim, Shapes.card)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            content = content,
        )
    }
}

/** Rows of a [MenuGroup] with a [Divider] between each pair; a null row is one that does not apply. */
@Composable
fun MenuRows(vararg rows: (@Composable () -> Unit)?) {
    rows.filterNotNull().forEachIndexed { index, row ->
        if (index > 0) Divider()
        row()
    }
}

/** A named switch, so what it turns on is readable without a paragraph beside it. */
@Composable
fun ToggleRow(title: String, checked: Boolean, subtitle: String? = null, glyph: Glyph? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListRow(title, glyph, subtitle, enabled = enabled) { Toggle(checked, title, enabled = enabled, onChange = onChange) }
}

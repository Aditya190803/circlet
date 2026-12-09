package app.circlet.ui.health

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.circlet.core.Healthspan
import app.circlet.core.HealthspanContributor
import app.circlet.core.HealthspanDomain
import app.circlet.core.HealthspanFactor
import app.circlet.ui.day.DetailHeader
import app.circlet.ui.day.ScreenColumn
import app.circlet.ui.day.SectionTitle
import app.circlet.ui.design.AbsentDash
import app.circlet.ui.design.Barlow
import app.circlet.ui.design.Card
import app.circlet.ui.design.Divider
import app.circlet.ui.design.EmptyState
import app.circlet.ui.design.Glyph
import app.circlet.ui.design.Icon
import app.circlet.ui.design.Palette
import app.circlet.ui.design.SecondaryButton
import app.circlet.ui.design.Shapes
import app.circlet.ui.design.Skeleton
import app.circlet.ui.design.body
import app.circlet.ui.design.caps
import app.circlet.ui.design.decimal
import app.circlet.ui.design.label
import app.circlet.ui.design.number
import app.circlet.ui.design.title
import app.circlet.ui.state.Loadable
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toJavaLocalDate

/** The card at the top of the Health tab: Circlet Age, how far it sits from the calendar, and Pace of Aging. */
@Composable
fun HealthspanCard(state: Loadable<Healthspan>, onOpen: () -> Unit, onOpenProfile: () -> Unit) {
    Card {
        when (state) {
            Loadable.Loading -> {
                Skeleton(Modifier.fillMaxWidth().height(120.dp))
            }
            is Loadable.Failed -> Text(state.message, style = body(13.sp))
            is Loadable.Ready -> {
                val healthspan = state.value
                val age = healthspan.age
                val chronological = healthspan.chronologicalAge
                when {
                    chronological == null -> AgeMissing(onOpenProfile)
                    chronological < 18.0 -> Text("Circlet Age is for adults, 18 and over.", style = body(13.sp))
                    age == null -> Gathering(healthspan)
                    else -> {
                        AgeHeadline(age, chronological)
                        if (healthspan.calibrating) CalibratingNote(Modifier.padding(top = 14.dp))
                        healthspan.pace?.let { PaceGauge(it, Modifier.padding(top = 18.dp)) }
                        Spacer(Modifier.height(16.dp))
                        SecondaryButton("Go to Healthspan", onClick = onOpen)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgeHeadline(age: Double, chronological: Double) {
    val (gap, words) = ageGap(age, chronological)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(age.decimal(), style = number(56.sp))
        Text("CIRCLET AGE", style = caps(12.sp))
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(gap, style = number(17.sp, gapColor(age - chronological)))
            Text(" $words", style = label(14.sp, gapColor(age - chronological)))
        }
    }
}

private fun gapColor(gap: Double): Color = when {
    gap >= 0.05 -> Palette.Warn
    gap <= -0.05 -> Palette.Teal
    else -> Palette.White
}

@Composable
private fun CalibratingNote(modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(Shapes.chip)
            .background(Color(0xFF243A4A))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Glyph.Clock, Palette.Neutral, 18.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            "Your Healthspan is calibrating, so changes in your Circlet Age are normal. It settles as Circlet collects more data.",
            style = body(12.sp, Palette.Neutral),
        )
    }
}

@Composable
private fun Gathering(healthspan: Healthspan) {
    EmptyState(
        Glyph.Clock,
        "Circlet Age needs three weeks",
        "${healthspan.trackedDays} of ${healthspan.daysNeeded} days tracked. Keep wearing your strap, sleep included.",
    )
}

@Composable
private fun AgeMissing(onOpenProfile: () -> Unit) {
    EmptyState(Glyph.Person, "Add your birth date", "Circlet Age compares your habits with targets for your age and sex.")
    Spacer(Modifier.height(12.dp))
    SecondaryButton("Open profile", onClick = onOpenProfile)
}

/** WHOOP's speedometer: −1x on the left, 3x on the right, ticks across, a white line at the value. */
@Composable
private fun PaceGauge(pace: Double, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val axis = TextStyle(fontFamily = Barlow, fontSize = 10.sp, color = Palette.Faint)
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PACE OF AGING", style = caps(11.sp), modifier = Modifier.weight(1f))
            Text(paceWord(pace).uppercase(), style = caps(10.sp, paceColor(pace)))
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Slow", style = label(11.sp, Palette.Dim))
            Text("${pace.decimal()}x", style = number(20.sp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text("Fast", style = label(11.sp, Palette.Dim))
        }
        Canvas(Modifier.fillMaxWidth().height(46.dp).padding(top = 6.dp)) {
            val ticks = 64
            val bar = 26.dp.toPx()
            val marker = ((pace + 1.0) / 4.0).toFloat().coerceIn(0f, 1f) * size.width
            for (i in 0..ticks) {
                val x = size.width * i / ticks
                val near = abs(x - marker) < size.width / ticks * 2.5f
                drawLine(
                    if (near) Palette.White else Color(0x66FFFFFF), Offset(x, 0f), Offset(x, bar),
                    if (near) 2.dp.toPx() else 1.dp.toPx(),
                )
            }
            drawLine(Palette.White, Offset(marker, -3.dp.toPx()), Offset(marker, bar + 3.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
            for ((value, text) in listOf(-1.0 to "-1.0x", 1.0 to "1.0x", 3.0 to "3.0x")) {
                val layout = measurer.measure(text, axis)
                val x = ((value + 1.0) / 4.0).toFloat() * size.width - layout.size.width / 2f
                drawText(layout, topLeft = Offset(x.coerceIn(0f, size.width - layout.size.width), bar + 5.dp.toPx()))
            }
        }
    }
}

private fun paceColor(pace: Double): Color = when {
    pace > 1.05 -> Palette.Warn
    pace < 0.95 -> Palette.Teal
    else -> Palette.White
}

/** Circlet Age in full: the headline, each factor against its target, and how the age has moved week to week. */
@Composable
fun HealthspanScreen(state: Loadable<Healthspan>, onBack: () -> Unit, onOpenProfile: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        DetailHeader("Healthspan", onBack = onBack)
        ScreenColumn {
            val healthspan = (state as? Loadable.Ready)?.value
            val age = healthspan?.age
            val chronological = healthspan?.chronologicalAge
            if (healthspan == null || age == null || chronological == null) {
                HealthspanCard(state, onOpen = {}, onOpenProfile = onOpenProfile)
                return@ScreenColumn
            }
            HeaderRow(age, chronological, healthspan.pace)
            if (healthspan.calibrating) CalibratingNote()
            for (domain in HealthspanDomain.entries) {
                DomainTitle(domain)
                Card {
                    healthspan.contributors.filter { it.factor.domain == domain }.forEachIndexed { i, contributor ->
                        if (i > 0) Divider()
                        FactorRow(contributor)
                    }
                }
            }
            if (healthspan.history.size >= 2) {
                SectionTitle("Trend View")
                Card("Circlet age trend") { AgeTrend(healthspan) }
                val paces = healthspan.history.mapNotNull { point -> point.pace?.let { point.date to it } }
                if (paces.size >= 2) Card("Pace of aging trend") { PaceTrend(paces) }
            }
            Card("How Circlet Age works") {
                Text(
                    "Each factor's six-month average is compared with a healthy target for your age and sex. " +
                        "Below the target adds years and above it takes them away, in proportion to how strongly that habit " +
                        "relates to long-term health in published studies. Circlet Age is your age plus those years. " +
                        "Pace of Aging asks where the last 30 days would take that age if they continued for six months: " +
                        "1.0x keeps pace with the calendar.",
                    style = body(13.sp),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "This follows the method WHOOP published for WHOOP Age, worked out on your phone. It is an estimate " +
                        "for motivation, not a medical measure or a prediction of lifespan.",
                    style = body(12.sp, Palette.Faint),
                )
            }
        }
    }
}

@Composable
private fun HeaderRow(age: Double, chronological: Double, pace: Double?) {
    val (gap, words) = ageGap(age, chronological)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(gap, style = number(22.sp, gapColor(age - chronological)))
            Text(words.uppercase(), style = caps(10.sp))
        }
        Column(Modifier.weight(1.2f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(age.decimal(), style = number(44.sp))
            Text("CIRCLET AGE", style = caps(10.sp, Palette.Dim))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (pace == null) AbsentDash() else Text("${pace.decimal()}x", style = number(22.sp, paceColor(pace)))
            Text("PACE OF AGING", style = caps(10.sp))
        }
    }
}

@Composable
private fun DomainTitle(domain: HealthspanDomain) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(domain.title(), style = title(21.sp), modifier = Modifier.weight(1f))
        Text("▼ ", style = label(10.sp, Palette.White))
        Text("6 Month avg.", style = label(12.sp, Palette.Dim))
        Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(16.dp).background(Palette.CardLine))
        Text("▲ ", style = label(10.sp, Palette.Faint))
        Text("30 Day avg.", style = label(12.sp, Palette.Dim))
    }
}

@Composable
private fun FactorRow(contributor: HealthspanContributor) {
    val factor = contributor.factor
    val scale = factor.scale()
    val value = contributor.sixMonth
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        Text(factor.title().uppercase(), style = caps(11.sp))
        Row(verticalAlignment = Alignment.Bottom) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val width = maxWidth
                Column {
                    if (value != null) {
                        val (figure, unit) = factor.reading(value)
                        Row(
                            Modifier
                                .padding(top = 10.dp)
                                .offset(x = (width * scale.position(value) - 30.dp).coerceIn(0.dp, width - 110.dp)),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(figure, style = number(17.sp))
                            if (unit.isNotEmpty()) Text(" $unit", style = label(11.sp, Palette.Dim), modifier = Modifier.padding(bottom = 2.dp))
                        }
                    } else {
                        Text(
                            if (factor == HealthspanFactor.LEAN_BODY_MASS) "Add it in Profile from a smart scale or body scan" else "Not enough data yet",
                            style = label(11.sp, Palette.Faint),
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    FactorBar(contributor, Modifier.padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        val betterHigh = !contributor.lowerIsBetter
                        Text(scale.lowLabel, style = number(11.sp, if (betterHigh) Palette.Warn else Palette.Teal), modifier = Modifier.weight(1f))
                        Text(scale.highLabel, style = number(11.sp, if (betterHigh) Palette.Teal else Palette.Warn))
                    }
                }
            }
            Column(Modifier.width(76.dp).padding(start = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val years = contributor.years
                if (years == null) AbsentDash() else Text(signedYears(years), style = number(20.sp, gapColor(years)))
                Text("years", style = label(12.sp, Palette.Dim))
            }
        }
    }
}

/** Ten segments shading from orange on the side that adds years to teal on the side that takes them away. */
@Composable
private fun FactorBar(contributor: HealthspanContributor, modifier: Modifier = Modifier) {
    val scale = contributor.factor.scale()
    val target = contributor.target?.let(scale::position)
    val six = contributor.sixMonth?.let(scale::position)
    val thirty = contributor.thirtyDay?.let(scale::position)
    Canvas(modifier.fillMaxWidth().height(16.dp)) {
        val segments = 10
        val gap = 2.dp.toPx()
        val y = size.height - 3.dp.toPx()
        val width = (size.width - gap * (segments - 1)) / segments
        for (i in 0 until segments) {
            val middle = (i + 0.5f) / segments
            val color = if (target == null) Palette.Track else segmentColor(middle, target, contributor.lowerIsBetter)
            val x = i * (width + gap)
            drawLine(color, Offset(x, y), Offset(x + width, y), 4.dp.toPx(), StrokeCap.Round)
        }
        six?.let { pointer(it * size.width, y - 4.dp.toPx(), 7.dp.toPx(), down = true, color = Palette.White) }
        thirty?.let { pointer(it * size.width, y + 1.dp.toPx(), 4.dp.toPx(), down = false, color = Color(0xFFB0B4B6)) }
    }
}

private fun segmentColor(at: Float, target: Float, lowerIsBetter: Boolean): Color {
    val better = if (lowerIsBetter) at < target else at > target
    val edge = if (better) (if (lowerIsBetter) target else 1f - target) else (if (lowerIsBetter) 1f - target else target)
    val depth = if (edge <= 0f) 1f else (abs(at - target) / edge).coerceIn(0f, 1f)
    val muted = Color(0xFF4A4F52)
    return lerp(muted, if (better) Palette.Teal else Palette.Warn, 0.35f + 0.65f * depth)
}

private fun DrawScope.pointer(x: Float, tipY: Float, size: Float, down: Boolean, color: Color) {
    val path = Path().apply {
        if (down) {
            moveTo(x - size, tipY - size * 1.3f); lineTo(x + size, tipY - size * 1.3f); lineTo(x, tipY)
        } else {
            moveTo(x - size, tipY + size * 1.3f); lineTo(x + size, tipY + size * 1.3f); lineTo(x, tipY)
        }
        close()
    }
    drawPath(path, color)
    if (down) drawPath(path, Palette.BgBottom, style = Stroke(1.dp.toPx()))
}

/** Weekly Circlet Age as a step line against the calendar age. */
@Composable
private fun AgeTrend(healthspan: Healthspan) {
    val points = healthspan.history
    val ageColor = if (points.last().age > points.last().chronologicalAge) Palette.Warn else Palette.Teal
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
        Box(Modifier.width(12.dp).height(12.dp).background(ageColor))
        Text("  YOUR CIRCLET AGE", style = caps(10.sp))
        Spacer(Modifier.width(18.dp))
        Box(Modifier.width(12.dp).height(12.dp).background(Palette.White))
        Text("  CHRONOLOGICAL AGE", style = caps(10.sp))
    }
    val values = points.flatMap { listOf(it.age, it.chronologicalAge) }
    WeeklyChart(
        dates = points.map { it.date },
        low = values.min() - 1.0,
        high = values.max() + 1.0,
        format = { it.decimal() },
    ) { x, y ->
        val age = Path()
        points.forEachIndexed { i, point ->
            if (i == 0) age.moveTo(x(i), y(point.age)) else {
                age.lineTo(x(i), y(points[i - 1].age))
                age.lineTo(x(i), y(point.age))
            }
        }
        drawPath(age, ageColor, style = Stroke(2.dp.toPx()))
        val calendar = Path()
        points.forEachIndexed { i, point -> if (i == 0) calendar.moveTo(x(i), y(point.chronologicalAge)) else calendar.lineTo(x(i), y(point.chronologicalAge)) }
        drawPath(calendar, Palette.White, style = Stroke(1.5.dp.toPx()))
        drawCircle(Palette.White, 4.dp.toPx(), Offset(x(points.lastIndex), y(points.last().chronologicalAge)), style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun PaceTrend(paces: List<Pair<LocalDate, Double>>) {
    WeeklyChart(dates = paces.map { it.first }, low = -1.0, high = 3.0, steps = 4, format = { "${it.decimal()}x" }) { x, y ->
        val line = Path()
        paces.forEachIndexed { i, (_, pace) -> if (i == 0) line.moveTo(x(i), y(pace)) else line.lineTo(x(i), y(pace)) }
        drawPath(line, Palette.Neutral, style = Stroke(2.dp.toPx()))
    }
}

/** Gridlines at [steps] + 1 levels, month names along the bottom, and [draw] given x by index and y by value. */
@Composable
private fun WeeklyChart(
    dates: List<LocalDate>,
    low: Double,
    high: Double,
    steps: Int = 3,
    format: (Double) -> String,
    draw: DrawScope.(x: (Int) -> Float, y: (Double) -> Float) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val axis = TextStyle(fontFamily = Barlow, fontSize = 10.sp, color = Palette.Faint)
    val months = DateTimeFormatter.ofPattern("MMM")
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val left = 38.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        val top = 6.dp.toPx()
        fun y(value: Double) = bottom - ((value - low) / (high - low)).toFloat() * (bottom - top)
        fun x(i: Int) = left + 6.dp.toPx() + (size.width - left - 12.dp.toPx()) * i / (dates.size - 1).coerceAtLeast(1)
        for (k in 0..steps) {
            val value = low + (high - low) * k / steps
            drawLine(Color(0x1AFFFFFF), Offset(left, y(value)), Offset(size.width, y(value)), 1f)
            drawText(measurer, format(value), Offset(0f, y(value) - 7.dp.toPx()), axis)
        }
        dates.forEachIndexed { i, date ->
            if (i == 0 || date.month != dates[i - 1].month) {
                val month = measurer.measure(date.toJavaLocalDate().format(months), axis)
                val left = (x(i) - month.size.width / 2f).coerceIn(0f, size.width - month.size.width)
                drawText(month, topLeft = Offset(left, bottom + 6.dp.toPx()))
            }
        }
        draw(::x, ::y)
    }
}

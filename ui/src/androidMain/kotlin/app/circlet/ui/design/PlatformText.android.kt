package app.circlet.ui.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalTime
import kotlinx.datetime.toJavaYearMonth
import kotlinx.datetime.toJavaZoneId

actual typealias Locale = java.util.Locale

actual fun defaultLocale(): Locale = java.util.Locale.getDefault()

actual val usLocale: Locale = java.util.Locale.US

@Composable
actual fun configurationLocale(): Locale = LocalConfiguration.current.locales[0]

actual class DatePattern actual constructor(pattern: String, locale: Locale?) {
    private val formatter =
        if (locale == null) DateTimeFormatter.ofPattern(pattern) else DateTimeFormatter.ofPattern(pattern, locale)

    actual fun format(date: LocalDate): String = date.toJavaLocalDate().format(formatter)

    actual fun format(time: LocalTime): String = time.toJavaLocalTime().format(formatter)

    actual fun format(month: YearMonth): String = month.toJavaYearMonth().format(formatter)

    actual fun format(instant: Instant, zone: TimeZone): String = formatter.format(instant.toJavaInstant().atZone(zone.toJavaZoneId()))
}

actual fun DayOfWeek.displayName(style: DayNameStyle, locale: Locale): String =
    java.time.DayOfWeek.of(isoDayNumber).getDisplayName(
        when (style) {
            DayNameStyle.SHORT -> TextStyle.SHORT
            DayNameStyle.NARROW -> TextStyle.NARROW
        },
        locale,
    )

actual fun String.format(vararg args: Any?): String = java.lang.String.format(this, *args)

actual fun String.format(locale: Locale, vararg args: Any?): String = java.lang.String.format(locale, this, *args)

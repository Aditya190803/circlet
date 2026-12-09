package app.circlet.ui.design

import androidx.compose.runtime.Composable
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth

/** `java.util.Locale` on Android, an `NSLocale` on iOS. */
expect class Locale

/** `Locale.getDefault()`. */
expect fun defaultLocale(): Locale

/** `Locale.US`. */
expect val usLocale: Locale

/** The locale of the current configuration, `LocalConfiguration.current.locales[0]` on Android. */
@Composable
expect fun configurationLocale(): Locale

/**
 * A `java.time` pattern such as "EEE d MMM": `DateTimeFormatter` on Android, `NSDateFormatter` on iOS.
 * A null [locale] formats in the default formatting locale, as `DateTimeFormatter.ofPattern(pattern)` does.
 */
expect class DatePattern(pattern: String, locale: Locale? = null) {
    fun format(date: LocalDate): String

    fun format(time: LocalTime): String

    fun format(month: YearMonth): String

    fun format(instant: Instant, zone: TimeZone): String
}

enum class DayNameStyle { SHORT, NARROW }

/** The weekday's name, as `java.time.DayOfWeek.getDisplayName` writes it. */
expect fun DayOfWeek.displayName(style: DayNameStyle, locale: Locale): String

/** `String.format` in the default locale. iOS covers the `%d`, `%s` and `%f` forms the screens use. */
expect fun String.format(vararg args: Any?): String

/** `String.format(locale, …)`. */
expect fun String.format(locale: Locale, vararg args: Any?): String

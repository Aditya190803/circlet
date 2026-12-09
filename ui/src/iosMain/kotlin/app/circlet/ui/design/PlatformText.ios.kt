package app.circlet.ui.design

import androidx.compose.runtime.Composable
import app.circlet.core.fixedDecimal
import kotlin.math.abs
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toInstant
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.decimalSeparator
import platform.Foundation.groupingSeparator
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.Foundation.timeZoneWithName

actual class Locale(val ns: NSLocale)

actual fun defaultLocale(): Locale = Locale(NSLocale.currentLocale)

actual val usLocale: Locale = Locale(NSLocale(localeIdentifier = "en_US"))

@Composable
actual fun configurationLocale(): Locale = defaultLocale()

actual class DatePattern actual constructor(pattern: String, locale: Locale?) {
    private val utc by lazy { formatter(pattern, locale, NSTimeZone.timeZoneForSecondsFromGMT(0)) }
    private val zoned by lazy { formatter(pattern, locale, null) }

    actual fun format(date: LocalDate): String = utc.stringFromDate(date.atStartOfDayIn(TimeZone.UTC).toNSDate())

    actual fun format(time: LocalTime): String = utc.stringFromDate(LocalDate(2000, 1, 1).atTime(time).toInstant(TimeZone.UTC).toNSDate())

    actual fun format(month: YearMonth): String = format(LocalDate(month.year, month.month, 1))

    actual fun format(instant: Instant, zone: TimeZone): String {
        // Fixed-offset zones such as TimeZone.UTC ("Z") have no NSTimeZone name.
        zoned.timeZone = NSTimeZone.timeZoneWithName(zone.id)
            ?: NSTimeZone.timeZoneForSecondsFromGMT(zone.offsetAt(instant).totalSeconds.toLong())
        return zoned.stringFromDate(instant.toNSDate())
    }

    private fun formatter(pattern: String, locale: Locale?, zone: NSTimeZone?) = NSDateFormatter().apply {
        this.locale = (locale ?: defaultLocale()).ns
        dateFormat = pattern
        if (zone != null) timeZone = zone
    }
}

private fun Instant.toNSDate(): NSDate =
    NSDate.dateWithTimeIntervalSince1970(epochSeconds.toDouble() + nanosecondsOfSecond / 1e9)

actual fun DayOfWeek.displayName(style: DayNameStyle, locale: Locale): String {
    val formatter = NSDateFormatter().apply { this.locale = locale.ns }
    val names = when (style) {
        DayNameStyle.SHORT -> formatter.shortWeekdaySymbols
        DayNameStyle.NARROW -> formatter.veryShortWeekdaySymbols
    }
    // Foundation lists Sunday first.
    return names[isoDayNumber % 7] as String
}

actual fun String.format(vararg args: Any?): String = printf(this, defaultLocale(), args)

actual fun String.format(locale: Locale, vararg args: Any?): String = printf(this, locale, args)

/** `%[0][,][width][.precision](d|f|s)` and `%%`: the forms the shared screens use. */
private fun printf(pattern: String, locale: Locale, args: Array<out Any?>): String {
    val out = StringBuilder()
    var next = 0
    var i = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c != '%') {
            out.append(c)
            i++
            continue
        }
        i++
        if (pattern[i] == '%') {
            out.append('%')
            i++
            continue
        }
        var zero = false
        var grouped = false
        while (pattern[i] == '0' || pattern[i] == ',') {
            if (pattern[i] == '0') zero = true else grouped = true
            i++
        }
        val widthStart = i
        while (pattern[i].isDigit()) i++
        val width = pattern.substring(widthStart, i).toIntOrNull() ?: 0
        var precision: Int? = null
        if (pattern[i] == '.') {
            val start = ++i
            while (pattern[i].isDigit()) i++
            precision = pattern.substring(start, i).toInt()
        }
        val arg = args[next++]
        val text = when (val conversion = pattern[i++]) {
            'd' -> integer((arg as Number).toLong(), grouped, locale)
            'f' -> fixedDecimal((arg as Number).toDouble(), precision ?: 6).replace(".", locale.ns.decimalSeparator)
            's' -> arg.toString()
            else -> error("Unsupported conversion %$conversion")
        }
        out.append(pad(text, width, zero))
    }
    return out.toString()
}

private fun integer(value: Long, grouped: Boolean, locale: Locale): String {
    val digits = abs(value).toString()
    val body = if (!grouped) digits else digits.reversed().chunked(3).joinToString(locale.ns.groupingSeparator).reversed()
    return if (value < 0) "-$body" else body
}

private fun pad(text: String, width: Int, zero: Boolean): String = when {
    text.length >= width -> text
    !zero -> text.padStart(width)
    text.startsWith('-') -> "-" + text.drop(1).padStart(width - 1, '0')
    else -> text.padStart(width, '0')
}

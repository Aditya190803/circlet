package app.circlet.core

/** `String.format(Locale.ROOT, "%.<digits>f", value)`: half-up rounding of the shortest decimal form. */
internal expect fun fixedDecimal(value: Double, digits: Int): String

/**
 * Rounds a plain or scientific decimal string (as `Double.toString` writes it) half-up to [digits]
 * places, the way `java.util.Formatter` rounds a double's shortest representation.
 */
internal fun roundHalfUp(text: String, digits: Int): String {
    val negative = text.startsWith('-')
    val body = text.removePrefix("-").removePrefix("+")
    val mantissa = body.substringBefore('E').substringBefore('e')
    val exponent = body.substringAfter('E', body.substringAfter('e', "0")).toInt()
    val intPart = mantissa.substringBefore('.')
    val fracPart = mantissa.substringAfter('.', "")
    // Shift the decimal point by the exponent, keeping all digits as a string.
    val allDigits = intPart + fracPart
    val pointAt = intPart.length + exponent
    val padded = when {
        pointAt <= 0 -> "0".repeat(1 - pointAt) + allDigits
        pointAt > allDigits.length -> allDigits + "0".repeat(pointAt - allDigits.length)
        else -> allDigits
    }
    val point = maxOf(pointAt, 1)
    val whole = padded.substring(0, point)
    val frac = padded.substring(point).padEnd(digits + 1, '0')
    val kept = (whole + frac.substring(0, digits)).toCharArray()
    if (frac[digits] >= '5') {
        var i = kept.size - 1
        while (i >= 0) {
            if (kept[i] == '9') { kept[i] = '0'; i-- } else { kept[i] = kept[i] + 1; break }
        }
        if (i < 0) return format(negative, "1" + kept.concatToString(), whole.length + 1, digits)
    }
    return format(negative, kept.concatToString(), whole.length, digits)
}

private fun format(negative: Boolean, digitsOnly: String, wholeLength: Int, digits: Int): String {
    val whole = digitsOnly.substring(0, wholeLength).trimStart('0').ifEmpty { "0" }
    val frac = digitsOnly.substring(wholeLength)
    val number = if (digits == 0) whole else "$whole.$frac"
    return if (negative) "-$number" else number
}

package app.circlet.core

internal actual fun fixedDecimal(value: Double, digits: Int): String = when {
    value.isNaN() -> "NaN"
    value.isInfinite() -> if (value < 0) "-Infinity" else "Infinity"
    else -> roundHalfUp(value.toString(), digits)
}

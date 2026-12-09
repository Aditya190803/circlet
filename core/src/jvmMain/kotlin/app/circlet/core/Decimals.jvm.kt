package app.circlet.core

import java.util.Locale

internal actual fun fixedDecimal(value: Double, digits: Int): String = String.format(Locale.ROOT, "%.${digits}f", value)

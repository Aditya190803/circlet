package app.circlet.ui.design

import kotlin.math.roundToInt

/** The bar a touch at [fraction] of the row's width reads, of [count] bars spread evenly across it. Null with no bars. */
internal fun heldBar(fraction: Float, count: Int): Int? =
    if (count <= 0) null else (fraction.coerceIn(0f, 1f) * count).toInt().coerceIn(0, count - 1)

/** What the readout says for a held bar: its [text], the value itself when the screen gave none, or that the day has no reading. */
internal fun barReading(value: Float?, text: String): String = when {
    value == null -> "No reading"
    text.isNotBlank() -> text
    else -> value.roundToInt().toString()
}

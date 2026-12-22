package app.circlet.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import app.circlet.core.HALF_HOURS_PER_DAY

private const val WIDTH = 720
private const val HEIGHT = 200
private const val BAR = 0xFF0093E7.toInt()
private const val EMPTY = 0x26FFFFFF

/** What the steps widget shows. */
data class StepsReading(val steps: Int?, val goal: Int?, val slots: List<Double?>)

/** The day as a bar per half hour. A slot with no steps yet keeps a dot, so the day reads left to right. */
internal fun stepsPicture(slots: List<Double?>): Bitmap {
    val picture = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val slot = WIDTH.toFloat() / HALF_HOURS_PER_DAY
    val bar = slot * 0.66f
    val top = slots.filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: 1.0
    for (index in 0 until HALF_HOURS_PER_DAY) {
        val value = slots.getOrNull(index) ?: 0.0
        val height = (HEIGHT * value / top).toFloat().coerceAtLeast(bar / 2)
        paint.color = if (value > 0) BAR else EMPTY
        val left = index * slot + (slot - bar) / 2
        canvas.drawRoundRect(RectF(left, HEIGHT - height, left + bar, HEIGHT.toFloat()), bar / 3, bar / 3, paint)
    }
    return picture
}

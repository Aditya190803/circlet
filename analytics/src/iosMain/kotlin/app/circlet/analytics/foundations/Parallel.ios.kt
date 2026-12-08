package app.circlet.analytics.foundations

actual fun <T> orderedMap(count: Int, minTotal: Int, make: (Int) -> T): List<T> =
    if (count <= 0) emptyList() else List(count, make)

actual fun fillOrdered(count: Int, minTotal: Int, block: (Int) -> Unit) {
    for (i in 0 until count) block(i)
}

internal actual fun <A, B, C, D, E, F, R> parallel6(
    fa: () -> A,
    fb: () -> B,
    fc: () -> C,
    fd: () -> D,
    fe: () -> E,
    ff: () -> F,
    combine: (A, B, C, D, E, F) -> R,
): R = combine(fa(), fb(), fc(), fd(), fe(), ff())

internal actual fun scratchDoubleArray(minSize: Int): DoubleArray = DoubleArray(minSize)

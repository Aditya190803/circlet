package app.circlet.analytics.foundations

// Always the sequential path; callback exceptions propagate unwrapped, exactly as on the
// JVM when it runs sequentially (one core, or fewer than minTotal items).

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

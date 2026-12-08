// Ordered data-parallel loops for the day pipeline.
// Every index is computed by the same function as the sequential loop and the
// results are assembled in index order, so the numbers are bit-identical to a
// plain loop. Only the wall time changes. The sequential path stays for small
// inputs, where pool hand-off would cost more than the work itself.

package app.circlet.analytics.foundations

/** Minimum items per worker before a parallel loop pays for itself. */
const val PARALLEL_MIN_CHUNK = 32

/**
 * [make] applied to every index in `0 until count`, results in order.
 * Sequential below [minTotal]; above it the range is split across workers on platforms with a pool.
 */
expect fun <T> orderedMap(count: Int, minTotal: Int = PARALLEL_MIN_CHUNK * 2, make: (Int) -> T): List<T>

/**
 * Like [orderedMap] but fills caller-owned [out] arrays by index instead of
 * boxing one result object per index. The block must write only `out[*][i]`.
 */
expect fun fillOrdered(count: Int, minTotal: Int = PARALLEL_MIN_CHUNK * 2, block: (Int) -> Unit)

internal expect fun <A, B, C, D, E, F, R> parallel6(
    fa: () -> A,
    fb: () -> B,
    fc: () -> C,
    fd: () -> D,
    fe: () -> E,
    ff: () -> F,
    combine: (A, B, C, D, E, F) -> R,
): R

internal expect fun scratchDoubleArray(minSize: Int): DoubleArray

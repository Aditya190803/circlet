package app.circlet.analytics.foundations

import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * The pool the day pipeline parallels onto. Deliberately smaller than the
 * machine: a fresh JVM spends the first day compiling the pipeline itself,
 * and twelve workers starve those compiler threads. Six leaves the compilers
 * and the collector room while keeping the wall time down. Daemon threads so
 * an idle pool never holds a process open.
 */
internal val workerPool: ExecutorService by lazy {
    val threads = minOf(6, maxOf(2, Runtime.getRuntime().availableProcessors()))
    Executors.newFixedThreadPool(threads) { work ->
        Thread(work, "circlet-comp").apply { isDaemon = true }
    }
}

actual fun <T> orderedMap(count: Int, minTotal: Int, make: (Int) -> T): List<T> {
    if (count <= 0) return emptyList()
    val cores = Runtime.getRuntime().availableProcessors()
    if (cores < 2 || count < minTotal) return List(count, make)
    val chunks = minOf(cores, (count + minTotal - 1) / minTotal).coerceAtLeast(2)
    val size = (count + chunks - 1) / chunks
    val pool = workerPool
    val futures = ArrayList<Future<List<T>>>(chunks)
    var start = 0
    while (start < count) {
        val s = start
        val e = minOf(start + size, count)
        futures.add(pool.submit<List<T>> { List(e - s) { make(s + it) } })
        start = e
    }
    val out = ArrayList<T>(count)
    for (future in futures) out.addAll(future.get())
    return out
}

actual fun fillOrdered(count: Int, minTotal: Int, block: (Int) -> Unit) {
    if (count <= 0) return
    val cores = Runtime.getRuntime().availableProcessors()
    if (cores < 2 || count < minTotal) {
        for (i in 0 until count) block(i)
        return
    }
    val chunks = minOf(cores, (count + minTotal - 1) / minTotal).coerceAtLeast(2)
    val size = (count + chunks - 1) / chunks
    val pool = workerPool
    val futures = ArrayList<Future<*>>(chunks)
    var start = 0
    while (start < count) {
        val s = start
        val e = minOf(start + size, count)
        futures.add(
            pool.submit {
                for (i in s until e) block(i)
            },
        )
        start = e
    }
    for (future in futures) future.get()
}

internal actual fun <A, B, C, D, E, F, R> parallel6(
    fa: () -> A,
    fb: () -> B,
    fc: () -> C,
    fd: () -> D,
    fe: () -> E,
    ff: () -> F,
    combine: (A, B, C, D, E, F) -> R,
): R {
    val pool = workerPool
    val futureA = pool.submit<A> { fa() }
    val futureB = pool.submit<B> { fb() }
    val futureC = pool.submit<C> { fc() }
    val futureD = pool.submit<D> { fd() }
    val futureE = pool.submit<E> { fe() }
    val futureF = pool.submit<F> { ff() }
    return combine(
        futureA.joinSame(),
        futureB.joinSame(),
        futureC.joinSame(),
        futureD.joinSame(),
        futureE.joinSame(),
        futureF.joinSame(),
    )
}

private val slideScratch = ThreadLocal.withInitial { DoubleArray(128) }

internal actual fun scratchDoubleArray(minSize: Int): DoubleArray {
    val have = slideScratch.get()
    if (have.size >= minSize) return have
    val bigger = DoubleArray(minSize)
    slideScratch.set(bigger)
    return bigger
}

/**
 * Waits for one common-pool task, rethrowing its failure unwrapped so a
 * parallel section reports the same exception the sequential code would.
 */
internal fun <T> Future<T>.joinSame(): T {
    try {
        return get()
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw e
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }
}

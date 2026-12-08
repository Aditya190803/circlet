package app.circlet.strap

internal interface PlatformLock {
    fun lock()
    fun unlock()
}

internal expect fun createPlatformLock(): PlatformLock

internal inline fun <T> PlatformLock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}

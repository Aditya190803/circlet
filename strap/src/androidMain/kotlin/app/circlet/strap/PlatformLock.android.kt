package app.circlet.strap

import java.util.concurrent.locks.ReentrantLock

internal actual fun createPlatformLock(): PlatformLock = object : PlatformLock {
    private val delegate = ReentrantLock()

    override fun lock() = delegate.lock()

    override fun unlock() = delegate.unlock()
}

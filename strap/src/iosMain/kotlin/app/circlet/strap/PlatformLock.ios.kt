package app.circlet.strap

import platform.Foundation.NSRecursiveLock

internal actual fun createPlatformLock(): PlatformLock = object : PlatformLock {
    private val delegate = NSRecursiveLock()

    override fun lock() {
        delegate.lock()
    }

    override fun unlock() {
        delegate.unlock()
    }
}

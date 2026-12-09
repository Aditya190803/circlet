package app.circlet.strap.diag

import app.circlet.strap.createPlatformLock
import app.circlet.strap.withLock
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

internal class IosCounterStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
    private val prefix: String = "circlet_sync_diag.",
) : CounterStore {
    private val lock = createPlatformLock()

    override fun get(key: String): Long = lock.withLock {
        defaults.integerForKey(prefix + key)
    }

    override fun add(key: String, delta: Long) = lock.withLock {
        val fullKey = prefix + key
        defaults.setInteger(defaults.integerForKey(fullKey) + delta, forKey = fullKey)
    }
}

/**
 * Two-file text log matching Android's `RotatingLog`: `sync.log` rotates to `sync.log.1`
 * once it reaches [maxBytes]. I/O failures are ignored so diagnostics never disrupt a sync.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosRotatingLog(
    private val dirPath: String,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) : LogStore {
    private val lock = createPlatformLock()
    private val fm get() = NSFileManager.defaultManager
    private val currentPath get() = "$dirPath/sync.log"
    private val previousPath get() = "$dirPath/sync.log.1"

    override fun append(line: String) = lock.withLock {
        try {
            fm.createDirectoryAtPath(
                path = dirPath,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
            if (fileSize(currentPath) >= maxBytes) {
                if (fm.fileExistsAtPath(previousPath)) {
                    fm.removeItemAtPath(previousPath, error = null)
                }
                fm.moveItemAtPath(currentPath, toPath = previousPath, error = null)
            }
            val payload = "$line\n"
            val nsPayload = NSString.create(string = payload)
            if (!fm.fileExistsAtPath(currentPath)) {
                nsPayload.writeToFile(
                    path = currentPath,
                    atomically = false,
                    encoding = NSUTF8StringEncoding,
                    error = null,
                )
            } else {
                val data = nsPayload.dataUsingEncoding(NSUTF8StringEncoding) ?: return@withLock
                val handle = NSFileHandle.fileHandleForWritingAtPath(currentPath) ?: return@withLock
                // The legacy seekToEndOfFile / writeData / closeFile raise an Objective-C exception on
                // I/O failure such as a full disk, which Kotlin cannot catch. These report through NSError.
                if (handle.seekToEndReturningOffset(null, error = null)) {
                    handle.writeData(data, error = null)
                }
                handle.closeAndReturnError(null)
            }
        } catch (_: Throwable) {
            return@withLock
        }
    }

    override fun lines(): List<String> = lock.withLock {
        try {
            listOf(previousPath, currentPath)
                .filter { fm.fileExistsAtPath(it) }
                .flatMap { readLines(it) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun fileSize(path: String): Long {
        if (!fm.fileExistsAtPath(path)) return 0L
        val attrs = fm.attributesOfItemAtPath(path, error = null) ?: return 0L
        return (attrs[NSFileSize] as? NSNumber)?.longLongValue ?: 0L
    }

    private fun readLines(path: String): List<String> {
        val text = NSString.stringWithContentsOfFile(
            path = path,
            encoding = NSUTF8StringEncoding,
            error = null,
        ) ?: return emptyList()
        if (text.isEmpty()) return emptyList()
        return text.trimEnd('\n', '\r').split('\n').map { it.trimEnd('\r') }
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 256L * 1024
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun openIosSyncDiagnostics(): StoredSyncDiagnostics {
    val fm = NSFileManager.defaultManager
    val baseUrl = fm.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    ) ?: fm.URLForDirectory(
        directory = NSCachesDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    val basePath = baseUrl?.path ?: NSTemporaryDirectory().trimEnd('/')
    return StoredSyncDiagnostics(IosCounterStore(), IosRotatingLog("$basePath/circlet/diag"))
}

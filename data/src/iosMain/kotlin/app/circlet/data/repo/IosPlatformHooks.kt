package app.circlet.data.repo

import app.circlet.core.BackupSettings
import app.circlet.core.StepReading
import app.circlet.data.db.CircletDatabase
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.datetime.LocalDate
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

internal class IosPlatformDataHooks : PlatformDataHooks {
    override fun readDeviceChecks(): DevicePermissionChecks = DevicePermissionChecks(
        scan = false,
        connect = false,
        notifications = false,
        battery = false,
        companion = false,
    )

    override fun readPhoneSteps(date: LocalDate): List<StepReading> = emptyList()

    override val portability: PlatformPortability = object : PlatformPortability {
        override fun captureSnapshot(database: CircletDatabase): StagedSnapshot =
            throw UnsupportedOperationException("Database snapshot export is not yet available on iOS")

        @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
        override fun writeCsvZip(uri: String, bytes: ByteArray) {
            val path = filePath(uri)
            val data = if (bytes.isEmpty()) {
                NSData()
            } else {
                bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
            }
            check(data.writeToFile(path, atomically = true)) { "Could not write export file" }
        }

        override fun rememberBackupPermission(folderUri: String) = Unit

        override fun scheduleBackup(backup: BackupSettings) = Unit

        @OptIn(ExperimentalForeignApi::class)
        override fun readDocument(uri: String): ByteArray {
            val path = filePath(uri)
            val data = NSData.dataWithContentsOfFile(path) ?: error("unreadable")
            val size = data.length.toInt()
            if (size == 0) return ByteArray(0)
            val result = ByteArray(size)
            result.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
            return result
        }

        override fun stageRestore(uri: String): StagedRestore =
            throw UnsupportedOperationException("Database snapshot restore is not yet available on iOS")
    }
}

/** A plain path as given; a file URL through Foundation, so escapes such as `%20` become the real name. */
private fun filePath(uri: String): String =
    if (uri.startsWith("file:")) NSURL.URLWithString(uri)?.path ?: error("Not a file URL: $uri") else uri

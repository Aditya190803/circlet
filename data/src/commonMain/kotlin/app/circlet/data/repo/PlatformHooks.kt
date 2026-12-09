package app.circlet.data.repo

import app.circlet.core.BackupSettings
import app.circlet.core.CloudSyncController
import app.circlet.core.ExportResult
import app.circlet.core.StepReading
import app.circlet.data.db.CircletDatabase
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

internal data class DevicePermissionChecks(
    val scan: Boolean,
    val connect: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
    val companion: Boolean,
)

internal interface StagedSnapshot {
    val byteCount: Long
    fun writeToCache(name: String): String
    fun writeToFolderAndRotate(folder: String, name: String, prefix: String, keep: Int)
    fun cleanup()
}

internal interface StagedRestore {
    fun validate(): String?
    fun apply(database: CircletDatabase)
    fun cleanup()
}

internal interface PlatformPortability {
    fun captureSnapshot(database: CircletDatabase): StagedSnapshot
    fun writeCsvZip(uri: String, bytes: ByteArray)
    fun rememberBackupPermission(folderUri: String)
    fun scheduleBackup(backup: BackupSettings)
    fun readDocument(uri: String): ByteArray
    fun stageRestore(uri: String): StagedRestore
}

internal interface PlatformDataHooks {
    fun readDeviceChecks(): DevicePermissionChecks
    fun readPhoneSteps(date: LocalDate): List<StepReading>
    val portability: PlatformPortability
}

internal interface CloudBridge {
    val controller: CloudSyncController
    val needsRestore: Boolean
    var onReload: suspend () -> Unit
    suspend fun initialize()
    suspend fun <T> local(block: suspend () -> T): T
    suspend fun ensureSamples(date: LocalDate, zone: TimeZone): Boolean
    suspend fun loadForExport()
    fun startWorker()
}

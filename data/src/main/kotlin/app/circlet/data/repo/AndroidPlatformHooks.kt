package app.circlet.data.repo

import android.content.Context
import android.net.Uri
import app.circlet.core.BackupSettings
import app.circlet.core.CloudSyncController
import app.circlet.core.ExportResult
import app.circlet.core.StepReading
import app.circlet.data.backup.DocumentStore
import app.circlet.data.backup.restoreSnapshot
import app.circlet.data.backup.rotate
import app.circlet.data.backup.scheduleBackup
import app.circlet.data.backup.snapshotFile
import app.circlet.data.backup.validateSnapshot
import app.circlet.data.cloud.CloudMirror
import app.circlet.data.cloud.FirebaseCloud
import app.circlet.data.cloud.FirebaseCloudSession
import app.circlet.data.db.CircletDatabase
import app.circlet.data.pipeline.phoneStepsDir
import app.circlet.data.pipeline.readPhoneSteps
import java.io.File
import java.io.IOException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

internal class AndroidPlatformDataHooks(
    private val context: Context,
    private val documents: DocumentStore = DocumentStore(context),
) : PlatformDataHooks {
    override fun readDeviceChecks(): DevicePermissionChecks = readDeviceChecks(context)

    override fun readPhoneSteps(date: LocalDate): List<StepReading> =
        readPhoneSteps(phoneStepsDir(context.filesDir), date)

    override val portability: PlatformPortability = object : PlatformPortability {
        override fun captureSnapshot(database: CircletDatabase): StagedSnapshot {
            val snapshot = snapshotFile(database, context)
            return object : StagedSnapshot {
                override val byteCount: Long get() = snapshot.length()
                override fun writeToCache(name: String): String =
                    documents.write(context.cacheDir.absolutePath, name, snapshot)
                override fun writeToFolderAndRotate(folder: String, name: String, prefix: String, keep: Int) {
                    documents.write(folder, name, snapshot)
                    rotate(documents, folder, prefix, keep)
                }
                override fun cleanup() {
                    snapshot.delete()
                }
            }
        }

        override fun writeCsvZip(uri: String, bytes: ByteArray) {
            val output = context.contentResolver.openOutputStream(Uri.parse(uri), "wt")
                ?: throw IOException("cannot write there")
            output.use { it.write(bytes) }
        }

        override fun rememberBackupPermission(folderUri: String) {
            documents.rememberPermission(folderUri)
        }

        override fun scheduleBackup(backup: BackupSettings) {
            scheduleBackup(context, backup)
        }

        override fun readDocument(uri: String): ByteArray = documents.read(uri)

        override fun stageRestore(uri: String): StagedRestore {
            val incoming = File.createTempFile("circlet-incoming", ".db", context.cacheDir)
            try {
                documents.copyTo(uri, incoming)
            } catch (error: Exception) {
                incoming.delete()
                throw error
            }
            return object : StagedRestore {
                override fun validate(): String? = validateSnapshot(incoming)
                override fun apply(database: CircletDatabase) = restoreSnapshot(database, incoming, context)
                override fun cleanup() {
                    incoming.delete()
                }
            }
        }
    }
}

internal class AndroidCloudBridge(
    database: CircletDatabase,
    private val session: FirebaseCloudSession,
) : CloudBridge {
    private val mirror = CloudMirror(database, session)

    override val controller: CloudSyncController
        get() = FirebaseCloud.get(session.context)

    override val needsRestore: Boolean
        get() = mirror.needsRestore

    override var onReload: suspend () -> Unit
        get() = mirror.onReload
        set(value) {
            mirror.onReload = value
        }

    override suspend fun initialize() {
        mirror.initialize()
    }

    override suspend fun <T> local(block: suspend () -> T): T = mirror.local(block)

    override suspend fun ensureSamples(date: LocalDate, zone: TimeZone): Boolean =
        mirror.ensureSamples(date, zone)

    override suspend fun loadForExport() {
        mirror.loadForExport()
    }

    override fun startWorker() {
        session.startWorker()
    }
}

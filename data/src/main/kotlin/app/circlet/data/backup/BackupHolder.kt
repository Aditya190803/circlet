package app.circlet.data.backup

import app.circlet.data.CircletData
import kotlin.concurrent.Volatile

internal const val BACKUP_WORK = "circlet-backup"
internal const val BACKUP_KEEP = 7
internal const val BACKUP_PREFIX = "circlet-backup-"

internal object CircletDataHolder {
    @Volatile
    var current: CircletData? = null
}

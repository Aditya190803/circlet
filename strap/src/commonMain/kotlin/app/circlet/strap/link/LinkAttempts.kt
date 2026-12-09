package app.circlet.strap.link

/**
 * Numbers a transport's connection attempts. A cleanup that captured an older number no longer
 * owns the link, even when the platform hands the next attempt the same peripheral object.
 */
internal class LinkAttempts {
    private var next = 0L

    var current: Long? = null
        private set

    /** Starts an attempt; every earlier number stops owning the link. */
    fun begin(): Long = (++next).also { current = it }

    /** Ends the current attempt without starting another. */
    fun end() {
        current = null
    }

    fun owns(attempt: Long?): Boolean = attempt != null && attempt == current
}

/** What to undo from a system state restoration once the persisted pairing is known. */
internal data class RestoredCleanup(val cancel: List<String>, val stopScan: Boolean)

/**
 * The system may restore a connection or scan the app started before it persisted a pairing.
 * Links to anything but [paired] are cancelled, and a restored scan stops unless the app asked for one.
 */
internal fun restoredCleanup(
    restored: Collection<String>,
    restoredScan: Boolean,
    paired: String?,
    scanRequested: Boolean,
): RestoredCleanup = RestoredCleanup(
    cancel = restored.filterNot { paired != null && it.equals(paired, ignoreCase = true) },
    stopScan = restoredScan && !scanRequested,
)

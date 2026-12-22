package app.circlet.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import app.circlet.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Finds newer releases on GitHub and installs them over this app with Android's package installer.
 * Android itself refuses an APK signed with a different key, so a tampered download cannot replace the app.
 */
class Updater private constructor(private val context: Context) {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val checkedAt: Instant) : State
        data class Available(val release: Release) : State
        /** Android has not yet been told to allow installs from Circlet. */
        data class NeedsPermission(val release: Release) : State
        data class Downloading(val release: Release, val fraction: Float?) : State
        data class Installing(val release: Release) : State
        data class Failed(val message: String, val release: Release?) : State
    }

    private val prefs = context.getSharedPreferences("circlet_updates", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** The release to offer in the start-up sheet, until the user installs or dismisses it. */
    private val _prompt = MutableStateFlow<Release?>(null)
    val prompt: StateFlow<Release?> = _prompt.asStateFlow()

    private val _automatic = MutableStateFlow(prefs.getBoolean(KEY_AUTOMATIC, true))
    val automatic: StateFlow<Boolean> = _automatic.asStateFlow()

    val installed: String = BuildConfig.VERSION_NAME

    /** Debug and dev builds have their own package names, so a release APK would not replace them. */
    val supported: Boolean = BuildConfig.BUILD_TYPE == "release"

    fun setAutomatic(on: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOMATIC, on).apply()
        _automatic.value = on
    }

    /** Checks at most once a day, and only when automatic checks are on. */
    fun checkIfDue(now: Instant = Clock.System.now()) {
        if (!supported || !_automatic.value) return
        val last = Instant.fromEpochMilliseconds(prefs.getLong(KEY_LAST_CHECK, 0))
        if (now - last < CHECK_EVERY) return
        check(fromUser = false)
    }

    fun check(fromUser: Boolean = true) {
        if (!supported || job?.isActive == true) return
        job = scope.launch {
            _state.value = State.Checking
            _state.value = try {
                val release = fetchLatest()
                prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
                if (release != null && Releases.isNewer(release.version, installed)) {
                    if (!fromUser && prefs.getString(KEY_DISMISSED, null) != release.version) _prompt.value = release
                    State.Available(release)
                } else {
                    State.UpToDate(Clock.System.now())
                }
            } catch (failed: IOException) {
                if (fromUser) State.Failed("Couldn't reach GitHub. Check your connection and try again.", null) else State.Idle
            } catch (failed: org.json.JSONException) {
                State.Failed("GitHub sent a reply Circlet couldn't read.", null)
            }
        }
    }

    /** Hides the start-up sheet for [release] until a later version appears. */
    fun dismiss(release: Release) {
        prefs.edit().putString(KEY_DISMISSED, release.version).apply()
        _prompt.value = null
    }

    fun install(release: Release) {
        if (job?.isActive == true) return
        _prompt.value = null
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.value = State.NeedsPermission(release)
            return
        }
        job = scope.launch {
            _state.value = State.Downloading(release, null)
            // commit() sets Installing before it hands the session over, and the installer's verdict can
            // arrive before commit() returns, so success must not set the state again.
            try {
                commit(release)
            } catch (failed: UpdateFailure) {
                _state.value = State.Failed(failed.message.orEmpty(), release)
            } catch (failed: IOException) {
                _state.value = State.Failed("The download stopped. Try again on a steadier connection.", release)
            }
        }
    }

    /** Android's page for allowing installs from Circlet. */
    fun permissionSettings(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** Carries on with the update once the user is back from [permissionSettings] having allowed it. */
    fun resumeAfterPermission() {
        val waiting = state.value as? State.NeedsPermission ?: return
        if (context.packageManager.canRequestPackageInstalls()) install(waiting.release)
    }

    /** Called by [InstallResultReceiver] with the installer's verdict. */
    internal fun onInstallResult(status: Int, detail: String?) {
        val release = (state.value as? State.Installing)?.release
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> State.UpToDate(Clock.System.now())
            PackageInstaller.STATUS_FAILURE_ABORTED -> release?.let { State.Available(it) } ?: State.Idle
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_CONFLICT ->
                State.Failed("Android refused the update because it is signed differently from the app you have. Install it by hand from GitHub.", release)
            PackageInstaller.STATUS_FAILURE_STORAGE -> State.Failed("There isn't enough free space to install the update.", release)
            else -> State.Failed("The update didn't install" + (detail?.let { ": $it" } ?: "."), release)
        }
    }

    private fun fetchLatest(): Release? {
        val connection = open(Releases.LATEST)
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            return when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> Releases.parse(connection.inputStream.bufferedReader().use { it.readText() })
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> throw IOException("GitHub answered ${connection.responseCode}")
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Streams the APK straight into an installer session, checking its hash before committing. */
    private fun commit(release: Release) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (release.apkBytes > 0) setSize(release.apkBytes)
            // Android skips its confirmation once Circlet itself installed the version being replaced.
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        val session = installer.openSession(id)
        try {
            val connection = open(release.apkUrl)
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) throw UpdateFailure("GitHub didn't send the update (${connection.responseCode}). Try again later.")
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkBytes.takeIf { it > 0 }
                val digest = MessageDigest.getInstance("SHA-256")
                session.openWrite("circlet.apk", 0, total ?: -1).use { out ->
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            done += read
                            _state.value = State.Downloading(release, total?.let { (done.toFloat() / it).coerceAtMost(1f) })
                        }
                    }
                    session.fsync(out)
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                if (release.sha256 != null && hash != release.sha256) throw UpdateFailure("The download was damaged on the way. Try again.")
            } finally {
                connection.disconnect()
            }
            _state.value = State.Installing(release)
            val callback = PendingIntent.getBroadcast(
                context,
                id,
                Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(callback.intentSender)
            session.close()
        } catch (failed: Exception) {
            session.abandon()
            throw failed as? IOException ?: IOException(failed.message, failed)
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Circlet-Android")
        }

    /** A failure whose message is written for the user. */
    private class UpdateFailure(message: String) : IOException(message)

    companion object {
        private const val KEY_AUTOMATIC = "automatic"
        private const val KEY_LAST_CHECK = "last_check"
        private const val KEY_DISMISSED = "dismissed_version"
        private val CHECK_EVERY = 20.hours

        @Volatile private var instance: Updater? = null

        fun get(context: Context): Updater =
            instance ?: synchronized(this) { instance ?: Updater(context.applicationContext).also { instance = it } }
    }
}

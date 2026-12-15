package app.circlet.strap.bg

import android.Manifest
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import app.circlet.core.CallSource
import app.circlet.strap.StrapModule
import app.circlet.strap.call.CallNotice
import app.circlet.strap.call.ringing
import app.circlet.strap.call.sourceOf

/**
 * Reads incoming-call notifications so the strap can buzz while a call rings.
 * Only call notifications from the phone and WhatsApp are looked at; nothing is stored or forwarded.
 * Phone state can change after the dialer posts, so state changes recheck the active notifications.
 */
class CallListener : NotificationListenerService() {
    private val modeChanged = AudioManager.OnModeChangedListener { recheck() }
    private val phoneStateChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) recheck()
        }
    }
    private var watchingPhoneState = false
    private var watchingMode = false

    override fun onListenerConnected() {
        // AudioManager throws when a listener is added twice or removed when it is not registered,
        // and onDestroy follows onListenerDisconnected when notification access is revoked.
        if (!watchingMode) {
            audio()?.addOnModeChangedListener(mainExecutor, modeChanged)
            watchingMode = true
        }
        if (!watchingPhoneState) {
            // PHONE_STATE is a protected system broadcast and is exempt from receiver export flags.
            registerReceiver(phoneStateChanged, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED))
            watchingPhoneState = true
        }
        recheck()
    }

    override fun onListenerDisconnected() {
        if (watchingMode) {
            audio()?.removeOnModeChangedListener(modeChanged)
            watchingMode = false
        }
        if (watchingPhoneState) {
            unregisterReceiver(phoneStateChanged)
            watchingPhoneState = false
        }
    }

    override fun onDestroy() {
        onListenerDisconnected()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val calls = StrapModule.calls ?: return
        val source = sourceOf(sbn.packageName, defaultDialer()) ?: return
        calls.posted(sbn.key, source, ringing(notice(sbn, source)))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        StrapModule.calls?.removed(sbn.key)
    }

    private fun recheck() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        active.forEach(::onNotificationPosted)
    }

    private fun audio(): AudioManager? = getSystemService(AudioManager::class.java)

    private fun defaultDialer(): String? = getSystemService(TelecomManager::class.java)?.defaultDialerPackage

    @Suppress("DEPRECATION") // This query covers the entire device, including calls on a second SIM.
    private fun phoneRinging(): Boolean {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return audio()?.mode == AudioManager.MODE_RINGTONE
        }
        val state = try {
            getSystemService(TelephonyManager::class.java)?.callState
        } catch (_: SecurityException) {
            null
        }
        return when (state) {
            null -> audio()?.mode == AudioManager.MODE_RINGTONE
            else -> state == TelephonyManager.CALL_STATE_RINGING
        }
    }

    private fun notice(sbn: StatusBarNotification, source: CallSource): CallNotice {
        val notification = sbn.notification
        val extras = notification.extras
        return CallNotice(
            packageName = sbn.packageName,
            category = notification.category,
            callType = extras.getInt(Notification.EXTRA_CALL_TYPE, 0).takeIf { it != 0 },
            fullScreen = notification.fullScreenIntent != null,
            chronometer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER),
            phoneRinging = source == CallSource.PHONE && phoneRinging(),
        )
    }
}

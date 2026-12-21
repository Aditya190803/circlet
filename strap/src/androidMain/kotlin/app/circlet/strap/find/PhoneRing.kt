package app.circlet.strap.find

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import app.circlet.strap.StrapModule

/** How long the phone rings when nobody stops it. */
internal const val PHONE_RING_MILLIS = 60_000L

private const val CHANNEL = "circlet_find_phone"
private const val NOTIFICATION_ID = 4_107
private const val ACTION_STOP = "app.circlet.strap.find.STOP"

/**
 * Rings this phone on the alarm stream, which plays in silent and vibrate mode. With Do Not
 * Disturb access, Do Not Disturb is lifted while it rings and put back afterwards, so a rule that
 * blocks alarms cannot mute it. The alarm volume goes to full while it rings and back afterwards. A notification carries Stop; swiping it away stops too.
 * Called on the main thread.
 */
internal class PhoneRing(private val context: Context, private val onStopped: () -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notes = context.getSystemService(NotificationManager::class.java)
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { stop() }
    private var player: MediaPlayer? = null
    private var restoreVolume: Int? = null
    private var restoreFilter: Int? = null

    fun start() {
        if (restoreVolume != null) return
        liftDoNotDisturb()
        restoreVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attributes())
                setDataSource(context, sound())
                isLooping = true
                prepare()
                start()
            }
        }.getOrNull()
        vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400), 0))
        postNotification()
        handler.postDelayed(timeout, PHONE_RING_MILLIS)
    }

    fun stop() {
        handler.removeCallbacks(timeout)
        val wasRinging = player != null || restoreVolume != null || restoreFilter != null
        player?.runCatching { stop(); release() }
        player = null
        vibrator.cancel()
        restoreVolume?.let { runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } }
        restoreVolume = null
        restoreFilter?.let { runCatching { notes.setInterruptionFilter(it) } }
        restoreFilter = null
        notes.cancel(NOTIFICATION_ID)
        if (wasRinging) onStopped()
    }

    private fun liftDoNotDisturb() {
        if (!notes.isNotificationPolicyAccessGranted) return
        val current = notes.currentInterruptionFilter
        if (current == NotificationManager.INTERRUPTION_FILTER_ALL || current == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return
        if (runCatching { notes.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }.isSuccess) restoreFilter = current
    }

    private fun vibrate(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, attributes())
        }
    }

    private fun attributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun sound() = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
        ?: Settings.System.DEFAULT_ALARM_ALERT_URI

    private fun postNotification() {
        val manager = notes
        val channel = NotificationChannel(CHANNEL, "Find my phone", NotificationManager.IMPORTANCE_HIGH)
        channel.description = "Shows while double taps on the strap ring this phone"
        channel.setSound(null, null)
        channel.enableVibration(false)
        manager.createNotificationChannel(channel)
        val stop = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID,
            Intent(context, FindPhoneReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Here's your phone")
            .setContentText("Double tap the strap, or tap Stop.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(stop)
            .setDeleteIntent(stop)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, note) }
    }
}

/** Stop on the find-my-phone notification. */
class FindPhoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_STOP) StrapModule.ring?.stop()
    }
}

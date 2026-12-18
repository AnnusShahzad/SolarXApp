package io.github.annusshahzad.solarx.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.annusshahzad.solarx.MainActivity
import io.github.annusshahzad.solarx.R

/**
 * System notifications for poll-interval validation failures and grid-import alerts,
 * plus a looping alarm ringtone while grid import stays above the threshold.
 */
class AlertNotifier(context: Context) {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)
    private var alarmRingtone: Ringtone? = null

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = appContext.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SETTINGS,
                appContext.getString(R.string.notification_channel_settings),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_GRID_ALERT,
                appContext.getString(R.string.notification_channel_grid),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = appContext.getString(R.string.notification_channel_grid_desc)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), alarmAttrs)
                enableVibration(true)
            },
        )
    }

    fun notifyPollIntervalRejected(rawInput: String, keptMs: Int) {
        ensureChannels()
        val title = appContext.getString(R.string.notification_poll_invalid_title)
        val body = appContext.getString(
            R.string.notification_poll_invalid_body,
            rawInput.ifBlank { "(empty)" }.take(32),
            keptMs,
        )
        post(CHANNEL_SETTINGS, NOTIFY_POLL_INVALID, title, body, NotificationCompat.PRIORITY_DEFAULT)
    }

    fun notifyGridImportAlert(importW: Int, thresholdW: Int) {
        ensureChannels()
        val title = appContext.getString(R.string.notification_grid_alert_title)
        val body = appContext.getString(R.string.notification_grid_alert_body, importW, thresholdW)
        post(
            channelId = CHANNEL_GRID_ALERT,
            id = NOTIFY_GRID_ALERT,
            title = title,
            body = body,
            priority = NotificationCompat.PRIORITY_HIGH,
            category = NotificationCompat.CATEGORY_ALARM,
            ongoing = true,
        )
        startAlarmSound()
    }

    fun clearGridImportAlert() {
        manager.cancel(NOTIFY_GRID_ALERT)
        stopAlarmSound()
    }

    fun startAlarmSound() {
        if (alarmRingtone?.isPlaying == true) return
        stopAlarmSound()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        alarmRingtone = RingtoneManager.getRingtone(appContext, uri)?.also { tone ->
            tone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            tone.isLooping = true
            tone.play()
        }
    }

    fun stopAlarmSound() {
        runCatching { alarmRingtone?.stop() }
        alarmRingtone = null
    }

    private fun post(
        channelId: String,
        id: Int,
        title: String,
        body: String,
        priority: Int,
        category: String = NotificationCompat.CATEGORY_STATUS,
        ongoing: Boolean = false,
    ) {
        if (!manager.areNotificationsEnabled()) return
        val launch = PendingIntent.getActivity(
            appContext,
            id,
            Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setCategory(category)
            .setContentIntent(launch)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { manager.notify(id, notification) }
    }

    companion object {
        const val CHANNEL_SETTINGS = "solarx_settings"
        const val CHANNEL_GRID_ALERT = "solarx_grid_alert"
        const val NOTIFY_POLL_INVALID = 1001
        const val NOTIFY_GRID_ALERT = 1002
    }
}

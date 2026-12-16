package me.tewodros.vibecalendaralarm.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import me.tewodros.vibecalendaralarm.R
import me.tewodros.vibecalendaralarm.ui.AlarmActivity
import me.tewodros.vibecalendaralarm.ui.Format

object AlarmNotifications {

    /** Ringing alarm, owned by [AlarmService]. Silent: the service plays the sound itself. */
    const val CHANNEL_RINGING = "alarm_ringing"

    /** Used only if the service cannot start; the channel plays the alarm sound. */
    const val CHANNEL_FALLBACK = "alarm_fallback"

    /** Alarms that stopped ringing but were not dismissed yet. */
    const val CHANNEL_WAITING = "alarm_waiting"

    const val ID_RINGING = 1
    const val ID_WAITING = 2
    const val ID_FALLBACK = 3

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_RINGING,
                context.getString(R.string.channel_alarms),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_alarms_desc)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_FALLBACK,
                context.getString(R.string.channel_alarms),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_alarms_desc)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
                )
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_WAITING,
                context.getString(R.string.channel_pending),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.channel_pending_desc)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        // Channels from the previous version of the app.
        manager.notificationChannels
            .filter { it.id !in setOf(CHANNEL_RINGING, CHANNEL_FALLBACK, CHANNEL_WAITING) }
            .forEach { manager.deleteNotificationChannel(it.id) }
    }

    /** @param alert false to update the notification without popping it up again. */
    fun ringing(context: Context, alarms: List<ActiveAlarm>, alert: Boolean): Notification =
        base(context, CHANNEL_RINGING, alarms)
            .setOnlyAlertOnce(!alert)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(openAlarmScreen(context), true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    /** Updates the waiting notification to match [alarms] (cancels it when there are none). */
    fun showWaiting(context: Context, alarms: List<ActiveAlarm>) {
        if (alarms.isEmpty()) {
            cancel(context, ID_WAITING)
            return
        }
        val notification = base(context, CHANNEL_WAITING, alarms)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOnlyAlertOnce(true)
            // Swiping it away dismisses the reminders, so nothing lingers invisibly.
            .setDeleteIntent(action(context, NotificationActionReceiver.ACTION_DISMISS_ALL))
            .build()
        notify(context, ID_WAITING, notification)
    }

    fun showFallback(context: Context, alarms: List<ActiveAlarm>) {
        if (alarms.isEmpty()) return
        val notification = base(context, CHANNEL_FALLBACK, alarms)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(openAlarmScreen(context), true)
            .setDeleteIntent(action(context, NotificationActionReceiver.ACTION_DISMISS_ALL))
            .build()
        notification.flags = notification.flags or Notification.FLAG_INSISTENT // Repeat the sound.
        notify(context, ID_FALLBACK, notification)
    }

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)

    private fun base(context: Context, channel: String, alarms: List<ActiveAlarm>): NotificationCompat.Builder {
        val first = alarms.firstOrNull()
        val title = when {
            alarms.size > 1 -> "${alarms.size} reminders"
            first != null -> first.title
            else -> "Reminder"
        }
        val text = if (alarms.size == 1 && first != null) {
            Format.alarmSubtitle(first, System.currentTimeMillis())
        } else {
            alarms.joinToString(" · ") { it.title }
        }
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_alarm_24)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAlarmScreen(context))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .addAction(0, "Snooze", action(context, NotificationActionReceiver.ACTION_SNOOZE_ALL))
            .addAction(
                0,
                if (alarms.size > 1) "Dismiss all" else "Dismiss",
                action(context, NotificationActionReceiver.ACTION_DISMISS_ALL),
            )
        if (first != null) builder.setColor(first.color).setColorized(false)
        if (alarms.size > 1) {
            val style = NotificationCompat.InboxStyle()
            alarms.forEach { style.addLine("${it.title} — ${Format.timeOf(it)}") }
            builder.setStyle(style)
        }
        return builder
    }

    private fun openAlarmScreen(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        action.hashCode(),
        Intent(context, NotificationActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission")
    private fun notify(context: Context, id: Int, notification: Notification) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED || android.os.Build.VERSION.SDK_INT < 33
        if (granted) NotificationManagerCompat.from(context).notify(id, notification)
    }
}

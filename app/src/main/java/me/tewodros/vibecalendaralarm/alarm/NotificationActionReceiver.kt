package me.tewodros.vibecalendaralarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import me.tewodros.vibecalendaralarm.App
import me.tewodros.vibecalendaralarm.data.Settings

/** Handles the Snooze / Dismiss buttons on the alarm notifications. */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_DISMISS_ALL -> AlarmStore.dismissAll()
            ACTION_SNOOZE_ALL -> {
                val minutes = Settings(appContext).defaultSnoozeMinutes
                AlarmStore.snoozeAll(System.currentTimeMillis() + minutes * MINUTE_MS)
            }
            else -> return
        }
        val pending = goAsync()
        App.scope.launch {
            try {
                AlarmEngine.sync(appContext, fromAlarm = false)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DISMISS_ALL = "me.tewodros.vibecalendaralarm.action.DISMISS_ALL"
        const val ACTION_SNOOZE_ALL = "me.tewodros.vibecalendaralarm.action.SNOOZE_ALL"
    }
}

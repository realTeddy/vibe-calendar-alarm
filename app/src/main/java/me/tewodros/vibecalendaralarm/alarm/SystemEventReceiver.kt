package me.tewodros.vibecalendaralarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.tewodros.vibecalendaralarm.App

/**
 * Re-arms the alarm after events that clear or invalidate it: reboot, app update, clock or time
 * zone changes, exact-alarm permission changes and calendar changes.
 */
class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // The receiver is exported for system broadcasts; ignore anything else.
        if (intent.action !in HANDLED_ACTIONS) return
        val pending = goAsync()
        val appContext = context.applicationContext
        App.scope.launch {
            try {
                withTimeoutOrNull(9_000) { AlarmEngine.sync(appContext, fromAlarm = false) }
                SyncWorker.schedule(appContext)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_PROVIDER_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}

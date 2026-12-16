package me.tewodros.vibecalendaralarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.tewodros.vibecalendaralarm.App

/** The single AlarmManager alarm went off: ring whatever is due and arm the next one. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val pending = goAsync()
        val appContext = context.applicationContext
        App.scope.launch {
            try {
                withTimeoutOrNull(9_000) { AlarmEngine.sync(appContext, fromAlarm = true) }
                    ?: Log.w("AlarmReceiver", "Sync timed out")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "me.tewodros.vibecalendaralarm.action.FIRE"
    }
}

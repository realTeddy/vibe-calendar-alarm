package me.tewodros.vibecalendaralarm

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import me.tewodros.vibecalendaralarm.alarm.AlarmEngine
import me.tewodros.vibecalendaralarm.alarm.AlarmNotifications
import me.tewodros.vibecalendaralarm.alarm.AlarmStore
import me.tewodros.vibecalendaralarm.alarm.SyncWorker

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        AlarmStore.init(this)
        AlarmNotifications.createChannels(this)
        // Leftovers from the previous version.
        listOf("scheduled_events", "onboarding_prefs").forEach { deleteSharedPreferences(it) }

        // While an alarm waits for the user but is not ringing (silenced, or the app restarted),
        // keep a notification up that leads back to it. The ringing notification belongs to the
        // service.
        scope.launch(Dispatchers.Main) {
            combine(AlarmStore.active, AlarmStore.ringing) { alarms, ringing -> alarms to ringing }
                .collect { (alarms, ringing) ->
                    if (alarms.isEmpty()) {
                        AlarmNotifications.cancel(this@App, AlarmNotifications.ID_WAITING)
                        AlarmNotifications.cancel(this@App, AlarmNotifications.ID_FALLBACK)
                    } else if (ringing) {
                        AlarmNotifications.cancel(this@App, AlarmNotifications.ID_WAITING)
                    } else {
                        AlarmNotifications.cancel(this@App, AlarmNotifications.ID_FALLBACK)
                        AlarmNotifications.showWaiting(this@App, alarms)
                    }
                }
        }

        SyncWorker.schedule(this)
        AlarmEngine.requestSync(this)
    }

    companion object {
        /** Process-wide scope for work that must outlive a screen or a broadcast. */
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

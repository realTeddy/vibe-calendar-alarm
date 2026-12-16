package me.tewodros.vibecalendaralarm.alarm

import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import me.tewodros.vibecalendaralarm.data.Settings
import me.tewodros.vibecalendaralarm.ui.AlarmActivity
import me.tewodros.vibecalendaralarm.util.Permissions

/**
 * Foreground service that owns a ringing alarm: it plays the sound, shows the full-screen
 * notification and stops by itself once every alarm is dismissed, snoozed or silenced.
 *
 * Because the ringing state lives here (and in [AlarmStore]) rather than in the activity, leaving
 * the alarm screen no longer loses the alarm: the notification always leads back to it.
 */
class AlarmService : LifecycleService() {

    private lateinit var ringer: AlarmRinger
    private val handler = Handler(Looper.getMainLooper())
    private val silenceTimeout = Runnable { AlarmStore.silence() }
    private var lastRingId = -1L
    private var alertedRingId = -1L
    private var lastStartId = 0

    override fun onCreate() {
        super.onCreate()
        ringer = AlarmRinger(this)
        // Go foreground right away: stopping before doing so crashes the app on newer Android.
        if (!goForeground(notification(AlarmStore.active.value, AlarmStore.ringId.value))) {
            stopSelf()
            return
        }
        lifecycleScope.launch {
            combine(AlarmStore.active, AlarmStore.ringing, AlarmStore.ringId) { alarms, ringing, ringId ->
                Triple(alarms, ringing, ringId)
            }.collect { (alarms, ringing, ringId) ->
                if (alarms.isEmpty() || !ringing) {
                    stop()
                    return@collect
                }
                getSystemService(NotificationManager::class.java)
                    .notify(AlarmNotifications.ID_RINGING, notification(alarms, ringId))
                if (ringId != lastRingId) {
                    lastRingId = ringId
                    ring()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        val quiet = AlarmNotifications.ringing(this, AlarmStore.active.value, alert = false)
        if (goForeground(quiet) && (AlarmStore.active.value.isEmpty() || !AlarmStore.ringing.value)) {
            // Everything was dismissed before the service got going, or the system restarted the
            // service after killing the process (the waiting notification takes over then).
            stop()
        }
        // Sticky: if the process dies while ringing, Android restarts it, which brings back the
        // "reminder waiting" notification instead of the alarm silently disappearing.
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(silenceTimeout)
        ringer.stop()
        super.onDestroy()
    }

    /** Pops up again only for a new alarm, and not while the alarm screen is already showing. */
    private fun notification(alarms: List<ActiveAlarm>, ringId: Long): android.app.Notification {
        val alert = ringId != alertedRingId && !AlarmActivity.isVisible
        alertedRingId = ringId
        return AlarmNotifications.ringing(this, alarms, alert)
    }

    private fun goForeground(notification: android.app.Notification): Boolean = try {
        val type = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            else -> 0
        }
        ServiceCompat.startForeground(
            this,
            AlarmNotifications.ID_RINGING,
            notification,
            type,
        )
        true
    } catch (e: Exception) {
        Log.e(TAG, "Cannot go foreground", e)
        if (AlarmStore.ringing.value) AlarmNotifications.showFallback(this, AlarmStore.active.value)
        false
    }

    private fun ring() {
        val settings = Settings(this)
        ringer.start(settings)
        handler.removeCallbacks(silenceTimeout)
        if (settings.silenceAfterMinutes > 0) {
            handler.postDelayed(silenceTimeout, settings.silenceAfterMinutes * MINUTE_MS)
        }
        // The full-screen intent covers a locked or sleeping phone. When the phone is in use,
        // Android shows a heads-up notification instead, unless the app may draw over other apps.
        if (Permissions.canDrawOverlays(this)) {
            try {
                startActivity(Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Log.w(TAG, "Could not open alarm screen", e)
            }
        }
    }

    private fun stop() {
        handler.removeCallbacks(silenceTimeout)
        ringer.stop()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // stopSelf(id) keeps the service alive if a newer start request arrived meanwhile.
        if (lastStartId == 0) stopSelf() else stopSelf(lastStartId)
    }

    private companion object {
        const val TAG = "AlarmService"
    }
}

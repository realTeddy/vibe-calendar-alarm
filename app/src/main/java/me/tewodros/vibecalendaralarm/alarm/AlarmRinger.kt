package me.tewodros.vibecalendaralarm.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import me.tewodros.vibecalendaralarm.data.Settings

/** Plays the alarm sound (with optional fade-in) and vibration. Main thread only. */
class AlarmRinger(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var fadeStart = 0L

    private val alarmAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val fadeStep = object : Runnable {
        override fun run() {
            val p = player ?: return
            val progress = ((System.currentTimeMillis() - fadeStart).toFloat() / Settings.FADE_IN_MS)
                .coerceIn(0f, 1f)
            // Quadratic curve: barely audible at first, full alarm-stream volume after the fade.
            val volume = MIN_VOLUME + (1f - MIN_VOLUME) * progress * progress
            try {
                p.setVolume(volume, volume)
            } catch (_: IllegalStateException) {
                return
            }
            if (progress < 1f) handler.postDelayed(this, FADE_STEP_MS)
        }
    }

    /** Starts (or restarts, from the beginning of the fade) the sound and vibration. */
    fun start(settings: Settings) {
        stop()
        acquireWakeLock()
        if (settings.vibrate) startVibration()
        startSound(settings)
    }

    fun stop() {
        handler.removeCallbacks(fadeStep)
        player?.let {
            try {
                it.stop()
            } catch (_: IllegalStateException) {
            }
            it.release()
        }
        player = null
        vibrator.cancel()
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun startSound(settings: Settings) {
        val configured = settings.alarmSound
        if (configured == "") return // User picked "Silent".
        val candidates = listOfNotNull(
            configured?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        )
        requestFocus()
        for (uri in candidates) {
            val p = MediaPlayer()
            try {
                p.setAudioAttributes(alarmAttributes)
                p.setDataSource(context, uri)
                p.isLooping = true
                val initial = if (settings.gradualVolume) MIN_VOLUME else 1f
                p.setVolume(initial, initial)
                p.prepare()
                p.start()
                player = p
                if (settings.gradualVolume) {
                    fadeStart = System.currentTimeMillis()
                    handler.postDelayed(fadeStep, FADE_STEP_MS)
                }
                return
            } catch (e: Exception) {
                Log.w(TAG, "Cannot play $uri", e)
                p.release()
            }
        }
        Log.e(TAG, "No playable alarm sound found")
    }

    private fun requestFocus() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAttributes)
            .setOnAudioFocusChangeListener { }
            .build()
        audioManager.requestAudioFocus(request)
        focusRequest = request
    }

    private fun startVibration() {
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, alarmAttributes)
        }
    }

    private fun acquireWakeLock() {
        val pm = context.getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VibeCalendarAlarm:ringing").apply {
            setReferenceCounted(false)
            acquire(MAX_WAKE_LOCK_MS)
        }
    }

    private companion object {
        const val TAG = "AlarmRinger"
        const val MIN_VOLUME = 0.03f
        const val FADE_STEP_MS = 250L
        const val MAX_WAKE_LOCK_MS = 60 * MINUTE_MS
    }
}

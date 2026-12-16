package me.tewodros.vibecalendaralarm.alarm

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.util.concurrent.TimeUnit
import me.tewodros.vibecalendaralarm.data.CalendarRepository

/**
 * Re-syncs when the calendar changes (content-URI trigger) and every 15 minutes as a safety net.
 * Replaces the old self-rescheduling one-minute worker, which kept the phone busy around the clock.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        AlarmEngine.sync(applicationContext, fromAlarm = false)
        if (tags.contains(TAG_CONTENT)) {
            // Content-URI triggers fire once; queue the next one behind this run.
            enqueueContentTrigger(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "calendar-sync-periodic"
        private const val CONTENT = "calendar-sync-on-change"
        private const val TAG_CONTENT = "content-trigger"

        fun schedule(context: Context) {
            val workManager = WorkManager.getInstance(context)
            // The previous version's every-minute worker (its class no longer exists).
            workManager.cancelUniqueWork("ReminderBackgroundWork")
            workManager.enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build(),
            )
            enqueueContentTrigger(context, ExistingWorkPolicy.KEEP)
        }

        private fun enqueueContentTrigger(context: Context, policy: ExistingWorkPolicy) {
            val constraints = Constraints.Builder()
                .addContentUriTrigger(CalendarRepository.CALENDAR_CONTENT_URI, true)
                .setTriggerContentUpdateDelay(Duration.ofSeconds(3))
                .setTriggerContentMaxDelay(Duration.ofSeconds(20))
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .addTag(TAG_CONTENT)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(CONTENT, policy, request)
        }
    }
}

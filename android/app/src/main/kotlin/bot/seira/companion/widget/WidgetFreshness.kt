package bot.seira.companion.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Redraws the widgets when their content turns 15 minutes old, so the stale label shows, and when a routine starts. */
class WidgetFreshnessWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        WidgetRegistry.updateAll(applicationContext)
        return Result.success()
    }
}

fun interface WidgetFreshnessScheduler {
    fun schedule(writtenAt: Long, now: Long)

    /** Redraws the widgets once at [at]. The default does nothing. */
    fun scheduleAt(at: Long, now: Long) {}
}

class WorkManagerFreshness(private val context: Context) : WidgetFreshnessScheduler {
    override fun schedule(writtenAt: Long, now: Long) {
        enqueue(STALE, writtenAt + WidgetSnapshot.STALE_AFTER_MS + 1_000, now)
    }

    override fun scheduleAt(at: Long, now: Long) {
        enqueue(ROUTINE, at, now)
    }

    /** Redraws the widgets once at [at], when a Sent or Could not send note runs out. */
    fun scheduleFeedback(failed: Boolean, at: Long, now: Long) {
        enqueue(if (failed) FEEDBACK_FAILED else FEEDBACK_SENT, at, now)
    }

    private fun enqueue(name: String, at: Long, now: Long) {
        val request = OneTimeWorkRequestBuilder<WidgetFreshnessWorker>()
            .setInitialDelay((at - now).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val STALE = "widget-stale"
        const val ROUTINE = "widget-routine"
        const val FEEDBACK_SENT = "widget-feedback-sent"
        const val FEEDBACK_FAILED = "widget-feedback-failed"
    }
}

package bot.seira.companion.routine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/** One inexact alarm that wakes the app shortly before the next routine. */
open class RoutineAlarms(private val context: Context) {
    open fun schedule(upcoming: RoutineCountdown.Upcoming) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        manager.setAndAllowWhileIdle(AlarmManager.RTC, upcoming.notifyAt, pending(upcoming.routineId, upcoming))
    }

    open fun cancel() {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        manager.cancel(pending("", null))
    }

    /** The upcoming routine an alarm carries, or null. */
    fun upcoming(intent: Intent): RoutineCountdown.Upcoming? {
        if (intent.action != ACTION_ALARM) return null
        return RoutineCountdown.Upcoming(
            routineId = intent.getStringExtra(EXTRA_ID)?.takeIf { it.isNotBlank() } ?: return null,
            name = intent.getStringExtra(EXTRA_NAME).orEmpty(),
            botId = intent.getStringExtra(EXTRA_BOT_ID)?.takeIf { it.isNotBlank() } ?: return null,
            botName = intent.getStringExtra(EXTRA_BOT_NAME).orEmpty(),
            threadId = intent.getStringExtra(EXTRA_THREAD_ID).orEmpty(),
            runAt = intent.getLongExtra(EXTRA_RUN_AT, 0L).takeIf { it > 0 } ?: return null,
        )
    }

    private fun pending(id: String, upcoming: RoutineCountdown.Upcoming?): PendingIntent {
        val intent = Intent(context, RoutineAlarmReceiver::class.java).apply {
            action = ACTION_ALARM
            data = Uri.parse("seira://routine/alarm")
            if (upcoming != null) {
                putExtra(EXTRA_ID, id)
                putExtra(EXTRA_NAME, upcoming.name)
                putExtra(EXTRA_BOT_ID, upcoming.botId)
                putExtra(EXTRA_BOT_NAME, upcoming.botName)
                putExtra(EXTRA_THREAD_ID, upcoming.threadId)
                putExtra(EXTRA_RUN_AT, upcoming.runAt)
            }
        }
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        const val ACTION_ALARM = "bot.seira.companion.action.ROUTINE_ALARM"
        private const val EXTRA_ID = "seira.routine.id"
        private const val EXTRA_NAME = "seira.routine.name"
        private const val EXTRA_BOT_ID = "seira.routine.botId"
        private const val EXTRA_BOT_NAME = "seira.routine.botName"
        private const val EXTRA_THREAD_ID = "seira.routine.threadId"
        private const val EXTRA_RUN_AT = "seira.routine.runAt"
    }
}

package bot.seira.companion.routine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/**
 * Debug builds only. Posts a sample routine countdown for screenshots. It reads no session and uses no network.
 * Extras: `state` (`clear` removes it), `name`, `bot`, and `minutes` (how long until the run, default 4).
 */
class RoutineDemoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = NotificationManagerCompat.from(context)
        if (intent.getStringExtra("state") == "clear") {
            manager.cancel(RoutineNotification.TAG, RoutineNotification.NOTIFICATION_ID)
            return
        }
        val now = System.currentTimeMillis()
        val minutes = intent.getStringExtra("minutes")?.toLongOrNull() ?: 4L
        val upcoming = RoutineCountdown.Upcoming(
            routineId = "demo-routine",
            name = intent.getStringExtra("name") ?: "Morning summary",
            botId = "demo-bot",
            botName = intent.getStringExtra("bot") ?: "Nara",
            threadId = "",
            runAt = now + minutes * 60_000,
        )
        try {
            manager.notify(
                RoutineNotification.TAG,
                RoutineNotification.NOTIFICATION_ID,
                RoutineNotification.build(context, upcoming, null, now),
            )
        } catch (_: SecurityException) {
        }
    }
}

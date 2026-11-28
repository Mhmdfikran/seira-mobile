package bot.seira.companion.routine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import bot.seira.companion.SeiraApp
import kotlinx.coroutines.launch

/** Posts the countdown when the alarm fires. Not exported: only this app's alarm reaches it. */
class RoutineAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? SeiraApp ?: return
        val upcoming = app.routineAlarms.upcoming(intent) ?: return
        val pending: PendingResult? = goAsync()
        app.appScope.launch {
            try {
                app.routineCountdown.post(upcoming)
            } finally {
                pending?.finish()
            }
        }
    }
}

/** Runs the Run now button. Not exported: only this app's PendingIntents reach it. */
class RoutineActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RoutineNotification.ACTION_RUN) return
        val app = context.applicationContext as? SeiraApp ?: return
        val id = intent.getStringExtra(RoutineNotification.EXTRA_ROUTINE_ID)?.takeIf { it.isNotBlank() } ?: return
        val pending: PendingResult? = goAsync()
        app.appScope.launch {
            try {
                app.routineCountdown.runNow(id)
            } finally {
                pending?.finish()
            }
        }
    }
}

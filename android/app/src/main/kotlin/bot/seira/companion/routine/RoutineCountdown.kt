package bot.seira.companion.routine

import bot.seira.companion.core.Routine
import bot.seira.companion.core.RoutineSchedule

/** The next routine that starts soon, and when to tell the person. */
object RoutineCountdown {
    const val LEAD_MS = 5 * 60_000L
    const val REFRESH_MS = 15 * 60_000L

    /** [threadId] is blank while the bot is not loaded; Open then opens the app. */
    data class Upcoming(
        val routineId: String,
        val name: String,
        val botId: String,
        val botName: String,
        val threadId: String,
        val runAt: Long,
    ) {
        val notifyAt: Long get() = runAt - LEAD_MS
    }

    /**
     * The soonest enabled daily or one-time routine that has not started. A routine that
     * runs on an interval fires too often to announce.
     */
    fun next(routines: List<Routine>, now: Long): Routine? = routines
        .filter { it.enabled && it.schedule.type in ANNOUNCED && (it.nextRunAt ?: 0.0) > now }
        .minByOrNull { it.nextRunAt ?: Double.MAX_VALUE }

    private val ANNOUNCED = setOf(RoutineSchedule.Kind.DAILY, RoutineSchedule.Kind.ONCE)
}

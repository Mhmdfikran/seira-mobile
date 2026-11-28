package bot.seira.companion.routine

import android.content.Context
import android.graphics.Bitmap
import androidx.core.app.NotificationManagerCompat
import bot.seira.companion.core.CompanionState
import bot.seira.companion.core.Routine
import bot.seira.companion.core.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Watches the session and tells the person shortly before the next routine starts. It reads the
 * routines when the phone goes live and every [RoutineCountdown.REFRESH_MS] while it is live.
 */
class RoutineCountdownObserver(
    context: Context,
    private val session: Session,
    private val alarms: RoutineAlarms,
    private val avatarFor: suspend (bot.seira.companion.core.Bot) -> Bitmap? = { null },
    private val now: () -> Long = System::currentTimeMillis,
    private val refreshMs: Long = RoutineCountdown.REFRESH_MS,
    private val readyWaitMs: Long = READY_WAIT_MS,
) {
    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)
    private val routineList = MutableStateFlow<List<Routine>>(emptyList())
    private var known: List<Routine>
        get() = routineList.value
        set(value) {
            routineList.value = value
        }
    private var posted: RoutineCountdown.Upcoming? = null
    private val postedId: String? get() = posted?.routineId

    /** The routines of the last successful read, for the widgets. */
    val routines: StateFlow<List<Routine>> = routineList.asStateFlow()

    fun start(scope: CoroutineScope) {
        scope.launch {
            session.status.collectLatest { status ->
                when (status) {
                    Session.Status.Unpaired -> {
                        known = emptyList()
                        alarms.cancel()
                        cancelNotification()
                    }
                    Session.Status.Live -> while (true) {
                        refresh()
                        delay(refreshMs)
                    }
                    else -> Unit
                }
            }
        }
    }

    /** Reads the routines again and plans the next countdown. */
    suspend fun refresh() {
        val loaded = load() ?: return
        known = loaded
        plan()
    }

    private suspend fun load(): List<Routine>? {
        val before = session.actionError
        session.actionError = null
        val response = session.loadRoutines()
        val failed = session.actionError != null
        session.actionError = before
        return if (failed) null else response.routines
    }

    private suspend fun plan() {
        val state = session.state.value
        val routine = RoutineCountdown.next(known, now())
        if (routine == null) {
            alarms.cancel()
            cancelNotification()
            return
        }
        val upcoming = upcomingOf(routine, state)
        if (postedId != null && postedId != upcoming.routineId) cancelNotification()
        if (now() >= upcoming.notifyAt) {
            alarms.cancel()
            post(upcoming)
        } else {
            alarms.schedule(upcoming)
        }
    }

    private fun upcomingOf(routine: Routine, state: CompanionState): RoutineCountdown.Upcoming {
        val bot = state.bot(routine.botId)
        return RoutineCountdown.Upcoming(
            routineId = routine.id,
            name = routine.name,
            botId = routine.botId,
            botName = bot?.name.orEmpty(),
            threadId = bot?.threadId.orEmpty(),
            runAt = (routine.nextRunAt ?: 0.0).toLong(),
        )
    }

    /** Shows the countdown, unless the run time has passed. */
    suspend fun post(upcoming: RoutineCountdown.Upcoming, couldNotStart: Boolean = false) {
        if (upcoming.runAt <= now() || !manager.areNotificationsEnabled()) return
        val bot = session.state.value.bot(upcoming.botId)
        val avatar = bot?.let { withTimeoutOrNull(AVATAR_WAIT_MS) { avatarFor(it) } }
        val notification = RoutineNotification.build(appContext, upcoming, avatar, now(), couldNotStart = couldNotStart)
        try {
            manager.notify(RoutineNotification.TAG, RoutineNotification.NOTIFICATION_ID, notification)
            posted = upcoming
        } catch (_: SecurityException) {
            posted = null
        }
    }

    /** The Run now button: starts the routine, then plans again. */
    suspend fun runNow(routineId: String): Boolean {
        if (!awaitLive()) return couldNotStart(routineId)
        val routine = (known.firstOrNull { it.id == routineId }) ?: load()?.also { known = it }?.firstOrNull { it.id == routineId }
            ?: return couldNotStart(routineId)
        session.actionError = null
        val run = session.runRoutine(routine)
        session.actionError = null
        if (run == null) return couldNotStart(routineId)
        cancelNotification()
        refresh()
        return true
    }

    /** Keeps the countdown and its Open button, and says that the run did not start. */
    private suspend fun couldNotStart(routineId: String): Boolean {
        val shown = posted
        if (shown != null && shown.routineId == routineId) post(shown, couldNotStart = true)
        return false
    }

    private suspend fun awaitLive(): Boolean {
        session.awaitRestored()
        if (session.connection.value == null) return false
        session.connect()
        return withTimeoutOrNull(readyWaitMs) {
            session.status.first { it is Session.Status.Live || it is Session.Status.Unauthorized }
        } is Session.Status.Live
    }

    private fun cancelNotification() {
        if (postedId == null) return
        manager.cancel(RoutineNotification.TAG, RoutineNotification.NOTIFICATION_ID)
        posted = null
    }

    companion object {
        const val READY_WAIT_MS = 8_000L
        private const val AVATAR_WAIT_MS = 1_500L
    }
}

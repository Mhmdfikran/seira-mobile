package bot.seira.companion.widget

import bot.seira.companion.core.ActivityDetail
import bot.seira.companion.core.Routine
import bot.seira.companion.core.RoutineSchedule
import bot.seira.companion.core.Session
import bot.seira.companion.ui.RoutineRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Keeps the widget snapshot in step with the session: it writes the updates,
 * draws the faces, asks the widget to redraw, and clears everything on unpair.
 *
 * State arrives in [windowMs] windows. A working row whose line alone changed
 * republishes at most every 30 seconds, so a streaming turn does not redraw the
 * home screen on each batch.
 */
class WidgetSync(
    private val session: Session,
    private val store: WidgetSnapshotStore,
    private val detail: StateFlow<ActivityDetail>,
    private val faces: (List<WidgetSnapshot.Row>) -> Unit,
    private val refresh: suspend () -> Unit,
    private val freshness: WidgetFreshnessScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
    private val windowMs: Long = WINDOW_MS,
    private val routines: StateFlow<List<Routine>> = MutableStateFlow(emptyList()),
    private val prompts: StateFlow<List<WidgetSnapshot.Prompt>> = MutableStateFlow(emptyList()),
    private val clearPrompts: () -> Unit = {},
    private val scheduleText: (RoutineSchedule) -> String = { RoutineRules.scheduleSummary(it) },
) {
    private var lastWritten: WidgetSnapshot? = null
    private var sinceClock = WidgetSinceClock(store.read())
    private var knownConnectionId: String? = store.read()?.connectionId

    @OptIn(FlowPreview::class)
    suspend fun run() = coroutineScope {
        launch {
            session.restoreState
                .map { it is Session.RestoreState.Unpaired }
                .distinctUntilChanged()
                .collect { unpaired -> if (unpaired) clear() }
        }
        launch {
            combine(
                session.connection.map { it?.id }.distinctUntilChanged(),
                session.state,
                detail,
                routines,
                prompts,
            ) { id, state, detail, routines, prompts -> Input(id, state, detail, routines, prompts) }
                .sample(windowMs)
                .collect { input ->
                    val id = input.connectionId ?: return@collect
                    val changed = knownConnectionId?.let { it != id } == true
                    if (changed) clearPrompts()
                    knownConnectionId = id
                    publish(
                        input.state.widgetSnapshot(
                            id, input.detail, clock(), sinceClock,
                            routines = input.routines, prompts = if (changed) emptyList() else input.prompts,
                            scheduleText = scheduleText,
                        ),
                    )
                }
        }
    }

    private data class Input(
        val connectionId: String?,
        val state: bot.seira.companion.core.CompanionState,
        val detail: ActivityDetail,
        val routines: List<Routine>,
        val prompts: List<WidgetSnapshot.Prompt>,
    )

    internal suspend fun publish(snapshot: WidgetSnapshot) {
        if (!snapshot.shouldReplace(lastWritten)) return
        try {
            faces(snapshot.rows)
            store.write(snapshot)
        } catch (_: Exception) {
            return
        }
        lastWritten = snapshot
        try {
            freshness.schedule(snapshot.writtenAt, clock())
            snapshot.routines.firstOrNull()?.let { freshness.scheduleAt(it.nextRunAt + ROUTINE_REDRAW_DELAY_MS, clock()) }
        } catch (_: Exception) {
        }
        redraw()
    }

    private suspend fun clear() {
        lastWritten = null
        knownConnectionId = null
        sinceClock = WidgetSinceClock()
        clearPrompts()
        store.remove()
        redraw()
    }

    private suspend fun redraw() {
        try {
            refresh()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
        }
    }

    companion object {
        const val WINDOW_MS = 400L
        private const val ROUTINE_REDRAW_DELAY_MS = 1_000L
    }
}

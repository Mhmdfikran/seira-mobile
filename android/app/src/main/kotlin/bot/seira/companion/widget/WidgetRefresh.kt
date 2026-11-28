package bot.seira.companion.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Glance 1.2.0 keeps a session for about 45 seconds. An `update` call during that time only
 * recomposes the running content and does not call `provideGlance` again, so every widget reloads
 * its data when this stamp in its Glance state changes.
 */
internal object WidgetRefresh {
    val STAMP = longPreferencesKey("seira.widget.refresh")

    private val last = AtomicLong()

    /** A stamp that is higher than every stamp this process made before. */
    fun nextStamp(now: Long = System.currentTimeMillis()): Long = last.updateAndGet { maxOf(it + 1, now) }

    suspend fun refresh(context: Context, widget: GlanceAppWidget) {
        val ids = GlanceAppWidgetManager(context).getGlanceIds(widget.javaClass)
        refreshIds(ids, ::nextStamp, { id, stamp -> updateAppWidgetState(context, id) { it[STAMP] = stamp } }) { id ->
            widget.update(context, id)
        }
    }

    suspend fun refresh(context: Context, widget: GlanceAppWidget, id: GlanceId) {
        updateAppWidgetState(context, id) { it[STAMP] = nextStamp() }
        widget.update(context, id)
    }

    suspend fun refreshAll(context: Context, widgets: List<GlanceAppWidget>) {
        for (widget in widgets) {
            try {
                refresh(context, widget)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
            }
        }
    }

    internal suspend fun refreshIds(
        ids: List<GlanceId>,
        stamp: () -> Long,
        write: suspend (GlanceId, Long) -> Unit,
        update: suspend (GlanceId) -> Unit,
    ) {
        for (id in ids) {
            write(id, stamp())
            update(id)
        }
    }
}

/** The widget model. It loads again each time [WidgetRefresh] changes the stamp of this widget. */
@Composable
internal fun rememberWidgetModel(context: Context, initial: WidgetModel): WidgetModel =
    rememberRefreshed(initial) { WidgetModels.load(context) }

@Composable
internal fun <T> rememberRefreshed(initial: T, load: suspend () -> T): T {
    val stamp = currentState(WidgetRefresh.STAMP)
    val value by produceState(initial, stamp) { value = withContext(Dispatchers.IO) { load() } }
    return value
}

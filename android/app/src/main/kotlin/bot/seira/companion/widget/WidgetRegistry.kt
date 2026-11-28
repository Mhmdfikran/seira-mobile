package bot.seira.companion.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.updateAll

/** Every Seira home screen widget, so one call redraws them all. */
object WidgetRegistry {
    internal fun all(): List<GlanceAppWidget> = listOf(
        UpdatesWidget(),
        NeedsYouWidget(),
        CrewWidget(),
        BotWidget(),
        TalkWidget(),
        TodayWidget(),
        QuickTaskWidget(),
        RoutinesWidget(),
    )

    suspend fun updateAll(context: Context) {
        for (widget in all()) {
            try {
                widget.updateAll(context)
            } catch (cancellation: kotlinx.coroutines.CancellationException) {
                throw cancellation
            } catch (_: Exception) {
            }
        }
    }
}

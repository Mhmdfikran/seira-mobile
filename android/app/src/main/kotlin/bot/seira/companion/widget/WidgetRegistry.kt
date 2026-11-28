package bot.seira.companion.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget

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
        WidgetRefresh.refreshAll(context, all())
    }
}

package bot.seira.companion.widget

import android.content.Context

/** Whether a Live call runs, and since when, so the Talk widget can show the call length. */
internal object TalkWidgetState {
    private const val PREFS = "widget_talk"
    private const val SINCE = "since"

    fun since(context: Context): Long? =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(SINCE, 0L).takeIf { it > 0 }

    fun set(context: Context, since: Long?) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (since == null) remove(SINCE) else putLong(SINCE, since)
        }.apply()
    }
}

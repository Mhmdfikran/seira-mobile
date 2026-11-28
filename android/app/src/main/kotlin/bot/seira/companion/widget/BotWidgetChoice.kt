package bot.seira.companion.widget

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The bot each Bot widget follows, kept per widget. */
internal class BotWidgetChoice(context: Context) {
    @Serializable
    data class Pick(
        val botId: String,
        val threadId: String,
        val name: String,
        val color: String = "",
        val lookKey: String = "",
    )

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(appWidgetId: Int, pick: Pick) {
        prefs.edit().putString(appWidgetId.toString(), json.encodeToString(Pick.serializer(), pick)).apply()
    }

    fun read(appWidgetId: Int): Pick? = try {
        prefs.getString(appWidgetId.toString(), null)?.let { json.decodeFromString(Pick.serializer(), it) }
    } catch (_: Exception) {
        null
    }

    fun forget(appWidgetIds: IntArray) {
        prefs.edit().apply { appWidgetIds.forEach { remove(it.toString()) } }.apply()
    }

    private companion object {
        const val PREFS = "widget_bot_choice"
        val json = Json { ignoreUnknownKeys = true }
    }
}

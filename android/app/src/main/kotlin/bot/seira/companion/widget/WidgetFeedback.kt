package bot.seira.companion.widget

import android.content.Context

/**
 * What a widget button said last: Sent, or Could not send. A note runs out on its own, and a redraw
 * is planned for that moment, so the widget does not keep an old note.
 */
class WidgetFeedback(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scheduler: (failed: Boolean, at: Long, now: Long) -> Unit = WorkManagerFeedbackScheduler(context)::schedule,
) {
    enum class State { SENT, FAILED }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mark(target: String, state: State) {
        val now = clock()
        val expires = now + if (state == State.SENT) SENT_MS else FAILED_MS
        prefs.edit().putString(target, "${state.name}|$expires").apply()
        try {
            scheduler(state == State.FAILED, expires + 500, now)
        } catch (_: Exception) {
        }
    }

    fun clear(target: String) {
        prefs.edit().remove(target).apply()
    }

    fun state(target: String, now: Long = clock()): State? = parse(prefs.getString(target, null), now)

    /** The newest note whose target starts with [prefix]. */
    fun latest(prefix: String, now: Long = clock()): State? = prefs.all
        .filterKeys { it.startsWith(prefix) }
        .mapNotNull { (_, value) -> (value as? String)?.let { raw -> parse(raw, now)?.let { it to expiry(raw) } } }
        .maxByOrNull { it.second }
        ?.first

    private fun parse(raw: String?, now: Long): State? {
        raw ?: return null
        if (expiry(raw) <= now) return null
        return State.entries.firstOrNull { raw.startsWith(it.name + "|") }
    }

    private fun expiry(raw: String): Long = raw.substringAfter('|', "0").toLongOrNull() ?: 0L

    companion object {
        const val PREFS = "widget_feedback"
        const val SENT_MS = 4_000L
        const val FAILED_MS = 120_000L

        fun ask(requestId: String) = "ask:$requestId"
        fun chip(botId: String, text: String) = "chip:$botId:$text"
        fun routine(id: String) = "routine:$id"
        const val CHIP_PREFIX = "chip:"
    }
}

internal class WorkManagerFeedbackScheduler(private val context: Context) {
    fun schedule(failed: Boolean, at: Long, now: Long) {
        WorkManagerFreshness(context).scheduleFeedback(failed, at, now)
    }
}

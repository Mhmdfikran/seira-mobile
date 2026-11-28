package bot.seira.companion.widget

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What the home screen widget draws: the app's updates, frozen on disk. Port
 * of `ios/Sources/CompanionCore/WidgetSnapshot.swift`.
 *
 * The widget reads this file and never the live session, so a cold process and
 * a running one show the same rows. Times are epoch milliseconds.
 */
@Serializable
data class WidgetSnapshot(
    val writtenAt: Long,
    val connectionId: String,
    /** The Activity setting the rows were folded under. */
    val detail: String? = null,
    val rows: List<Row> = emptyList(),
    /** The next enabled routines, soonest first. */
    val routines: List<RoutineRow> = emptyList(),
    /** How many enabled routines run later today, all of them, not only the [routines] kept. */
    val routinesToday: Int = 0,
    /** The main bot: the one a new task goes to. */
    val chief: Chief? = null,
    /** What the person sent from this phone last, newest first. */
    val prompts: List<Prompt> = emptyList(),
) {
    @Serializable
    enum class Kind {
        @SerialName("needsYou") NEEDS_YOU,
        @SerialName("working") WORKING,
        @SerialName("toReview") TO_REVIEW,
    }

    @Serializable
    data class Row(
        val botId: String,
        val threadId: String,
        val roomId: String? = null,
        val name: String,
        val color: String,
        /** `hair|color|accessories` of a bot's face, or `room|color` for a room. */
        val lookKey: String,
        val kind: Kind,
        val line: String,
        /** When this chat's current kind began. Null means not known. */
        val since: Long? = null,
        /** Working only: when the turn began. Falls back to [since]. */
        val startedAt: Long? = null,
        /** Working only: one word from `GlanceActivity`, lower case. Never a command or a file. */
        val activity: String? = null,
        val stepsDone: Int? = null,
        val stepsTotal: Int? = null,
        /** The id of the mascot mood that fits the state. */
        val mood: String? = null,
        /** The bot's own last words while it works, without markup. */
        val said: String? = null,
        val ask: Ask? = null,
    ) {
        internal fun matchesExceptLine(other: Row): Boolean = narrationless() == other.narrationless()

        internal fun saysTheSameAs(other: Row): Boolean = line == other.line && said == other.said && activity == other.activity

        private fun narrationless(): Row = copy(line = "", said = null, activity = null)
    }

    @Serializable
    data class Ask(
        val kind: AskKind,
        val requestId: String,
        val title: String = "",
        /** Security: the whole approval text, or empty. Never a cut text. */
        val detail: String = "",
        val options: List<String> = emptyList(),
    )

    @Serializable
    enum class AskKind {
        @SerialName("approval") APPROVAL,
        @SerialName("question") QUESTION,
        @SerialName("review") REVIEW,
    }

    @Serializable
    data class RoutineRow(
        val id: String,
        val name: String,
        val botId: String,
        val botName: String = "",
        val lookKey: String = "",
        val color: String = "",
        val nextRunAt: Long,
        val schedule: String = "",
        val threadId: String = "",
    )

    @Serializable
    data class Chief(
        val botId: String,
        val name: String,
        val color: String = "",
        val lookKey: String = "",
        val threadId: String = "",
    )

    @Serializable
    data class Prompt(val text: String, val botId: String, val botName: String = "")

    /**
     * Payload changes publish at once. A working row whose line alone moved is
     * narration and waits [workingLineIntervalMs]. An unchanged view renews once
     * a minute.
     */
    fun shouldReplace(previous: WidgetSnapshot?, workingLineIntervalMs: Long = WORKING_LINE_INTERVAL_MS): Boolean {
        if (previous == null || connectionId != previous.connectionId || rows.size != previous.rows.size) return true
        if (routines != previous.routines || routinesToday != previous.routinesToday || chief != previous.chief || prompts != previous.prompts) return true
        var narrationOnly = false
        for ((current, held) in rows.zip(previous.rows)) {
            if (!current.matchesExceptLine(held)) return true
            if (!current.saysTheSameAs(held)) {
                if (current.kind != Kind.WORKING) return true
                narrationOnly = true
            }
        }
        val elapsed = writtenAt - previous.writtenAt
        if (elapsed < 0) return true
        val interval = if (narrationOnly) minOf(workingLineIntervalMs, RENEWAL_INTERVAL_MS) else RENEWAL_INTERVAL_MS
        return elapsed >= interval
    }

    companion object {
        const val RENEWAL_INTERVAL_MS = 60_000L
        const val WORKING_LINE_INTERVAL_MS = 30_000L
        const val STALE_AFTER_MS = 900_000L
        const val MAX_LINE = 160
    }
}

/** The elapsed clock a widget keeps per chat: it starts when a chat's kind changes and runs while the kind holds. */
class WidgetSinceClock(seed: WidgetSnapshot? = null) {
    private data class Stamp(val kind: WidgetSnapshot.Kind, val at: Long)

    private val stamps = mutableMapOf<String, Stamp>()

    init {
        for (row in seed?.rows.orEmpty()) {
            val at = row.since ?: continue
            stamps[key(row.botId, row.threadId)] = Stamp(row.kind, at)
        }
    }

    fun stamp(botId: String, threadId: String, kind: WidgetSnapshot.Kind, now: Long): Long {
        val key = key(botId, threadId)
        stamps[key]?.let { if (it.kind == kind) return it.at }
        stamps[key] = Stamp(kind, now)
        return now
    }

    fun forgetAbsentFrom(live: Collection<Pair<String, String>>) {
        val keep = live.mapTo(HashSet()) { key(it.first, it.second) }
        stamps.keys.retainAll(keep)
    }

    private fun key(botId: String, threadId: String) = "$botId/$threadId"
}

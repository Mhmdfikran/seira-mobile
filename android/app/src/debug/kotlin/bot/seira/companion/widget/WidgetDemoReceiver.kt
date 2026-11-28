package bot.seira.companion.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Debug builds only. Writes a sample snapshot for the widgets, for screenshots. It reads no session
 * and uses no network. Extra `state`: `ask` (default), `question`, `quiet`, or `clear`.
 * The widgets show the sample until the next real update replaces it.
 */
class WidgetDemoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val store = WidgetSnapshotStore.forContext(app)
        val state = intent.getStringExtra("state").orEmpty()
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (state == "clear") {
                    store.remove()
                } else {
                    val snapshot = sample(state, System.currentTimeMillis())
                    WidgetFaces(app, store).ensure(snapshot.rows)
                    store.write(snapshot)
                }
                WidgetRegistry.updateAll(app)
            } finally {
                pending.finish()
            }
        }
    }

    private fun sample(state: String, now: Long): WidgetSnapshot {
        fun row(id: String, name: String, kind: WidgetSnapshot.Kind, line: String, mood: String, ask: WidgetSnapshot.Ask? = null) =
            WidgetSnapshot.Row(
                botId = id, threadId = "$id-thread", name = name, color = "blue", lookKey = "||", kind = kind, line = line,
                since = now - 95_000, startedAt = if (kind == WidgetSnapshot.Kind.WORKING) now - 95_000 else null,
                stepsDone = if (kind == WidgetSnapshot.Kind.WORKING) 2 else null,
                stepsTotal = if (kind == WidgetSnapshot.Kind.WORKING) 5 else null,
                mood = mood, ask = ask,
            )
        val needs = when (state) {
            "question" -> row(
                "nara", "Nara", WidgetSnapshot.Kind.NEEDS_YOU, "Which branch should I use?", "curious",
                WidgetSnapshot.Ask(WidgetSnapshot.AskKind.QUESTION, "demo-ask", "Which branch should I use?", "", listOf("main", "release")),
            )
            else -> row(
                "nara", "Nara", WidgetSnapshot.Kind.NEEDS_YOU, "git push origin main", "surprised",
                WidgetSnapshot.Ask(WidgetSnapshot.AskKind.APPROVAL, "demo-ask", "Run a command", "git push origin main"),
            )
        }
        val rows = if (state == "quiet") {
            emptyList()
        } else {
            listOf(
                needs,
                row("scout", "Scout", WidgetSnapshot.Kind.WORKING, "Reading the test report", "working"),
                row("mira", "Mira", WidgetSnapshot.Kind.TO_REVIEW, "Finished the summary", "happy"),
            )
        }
        val routines = listOf(
            WidgetSnapshot.RoutineRow("r1", "Morning summary", "mira", "Mira", "||", "blue", now + 12 * 60_000, "Weekdays at 09:00", "mira-thread"),
            WidgetSnapshot.RoutineRow("r2", "Inbox sweep", "scout", "Scout", "||", "blue", now + 3 * 3_600_000, "Every day at 14:00", "scout-thread"),
            WidgetSnapshot.RoutineRow("r3", "Weekly report", "mira", "Mira", "||", "blue", now + 26 * 3_600_000, "Fridays at 08:00", "mira-thread"),
        )
        return WidgetSnapshot(
            writtenAt = now,
            connectionId = "demo",
            rows = rows,
            routines = routines,
            routinesToday = 2,
            chief = WidgetSnapshot.Chief("nara", "Nara", "blue", "||", "nara-thread"),
            prompts = listOf(
                WidgetSnapshot.Prompt("Summarise my unread email", "mira", "Mira"),
                WidgetSnapshot.Prompt("Check the build status", "scout", "Scout"),
                WidgetSnapshot.Prompt("Draft the weekly note", "nara", "Nara"),
            ),
        )
    }
}

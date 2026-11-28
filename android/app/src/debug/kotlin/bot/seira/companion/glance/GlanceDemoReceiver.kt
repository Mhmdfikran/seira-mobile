package bot.seira.companion.glance

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.app.NotificationManagerCompat
import bot.seira.companion.core.Glance
import bot.seira.companion.core.GlanceActivity
import bot.seira.companion.core.GlanceAsk
import bot.seira.companion.core.GlanceAskKind
import bot.seira.companion.core.GlanceBot
import bot.seira.companion.core.GlanceEntry
import bot.seira.companion.core.GlanceFailure
import bot.seira.companion.core.GlanceState
import bot.seira.companion.core.GlanceSteps
import bot.seira.companion.core.SeiraCast
import bot.seira.companion.character.SeiraAssets
import bot.seira.companion.character.SeiraCharacterSnapshot
import bot.seira.companion.ui.CharacterMood

/**
 * Debug builds only. Posts a sample Glance notification for screenshots. It reads no session and uses no network.
 * Optional string extras: `name`, `detail`, `line`, and `avatar` (a cast member id).
 */
class GlanceDemoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = NotificationManagerCompat.from(context)
        val state = intent.getStringExtra("state").orEmpty()
        if (state == "clear") {
            manager.cancel(GlanceNotification.TAG, GlanceNotification.NOTIFICATION_ID)
            return
        }
        val name = intent.getStringExtra("name") ?: "Nara"
        val avatar = intent.getStringExtra("avatar")?.let { avatarFor(context, it) }
        val budget = GlanceNotification.budget(context.resources.configuration.fontScale)
        val now = System.currentTimeMillis()
        fun approval(detail: String) =
            GlanceAsk(GlanceAskKind.APPROVAL, "demo-request", "demo-thread", "Approval needed", detail, 1.0)
        fun bot(
            s: GlanceState,
            line: String = "",
            ask: GlanceAsk? = null,
            id: String = "demo-bot",
            who: String = name,
            activity: GlanceActivity? = null,
            steps: GlanceSteps? = null,
            failure: GlanceFailure? = null,
            canRetry: Boolean = false,
            summary: String = "",
            durationMs: Long? = null,
            filesChanged: Int? = null,
        ) = GlanceEntry(
            GlanceBot(
                id, "demo-thread", who, null, s, line, ask, activity, steps,
                if (s == GlanceState.WORKING) now - 95_000 else null,
                failure, canRetry, summary, durationMs, filesChanged,
            ),
            0L,
            until = if (s == GlanceState.DONE) now + Glance.DONE_MS else null,
        )
        fun question(vararg options: String) = bot(
            GlanceState.QUESTION,
            ask = GlanceAsk(GlanceAskKind.QUESTION, "demo-request", "demo-thread", "Which branch?", "", 1.0, options.toList()),
        )
        val entry = when (state) {
            "working" -> bot(GlanceState.WORKING, intent.getStringExtra("line") ?: "Checking the login form against the new tests")
            "working_steps" -> bot(
                GlanceState.WORKING,
                intent.getStringExtra("line") ?: "Checking the login form against the new tests",
                activity = GlanceActivity.EDIT,
                steps = GlanceSteps(2, 5),
            )
            "working_many" -> bot(GlanceState.WORKING, "Going through the open tickets", activity = GlanceActivity.SEARCH, steps = GlanceSteps(4, 12))
            "needs" -> bot(GlanceState.NEEDS, ask = approval(intent.getStringExtra("detail") ?: "npm test -- --filter login"))
            "needs_long" -> bot(GlanceState.NEEDS, ask = approval("echo " + "long command ".repeat(46)))
            "question" -> question()
            "question_options" -> question("main", "develop")
            "failed" -> bot(GlanceState.FAILED, failure = GlanceFailure.Other, canRetry = true)
            "failed_limit" -> bot(GlanceState.FAILED, failure = GlanceFailure.Limit(now + 3_600_000))
            "failed_setup" -> bot(GlanceState.FAILED, failure = GlanceFailure.Setup)
            "done" -> bot(GlanceState.DONE)
            "done_summary" -> bot(
                GlanceState.DONE,
                summary = "The login form now rejects an empty password.",
                durationMs = 252_000,
                filesChanged = 3,
            )
            "crew" -> bot(GlanceState.WORKING, "Writing the release notes", activity = GlanceActivity.WRITE, steps = GlanceSteps(1, 3))
            "could_not_send" -> bot(GlanceState.NEEDS, ask = approval("npm test -- --filter login"))
            else -> return
        }
        val others = if (state == "crew") {
            listOf(
                bot(GlanceState.WORKING, "Running the checks", activity = GlanceActivity.COMMAND, id = "demo-bot-2", who = "Ravi"),
                bot(GlanceState.DONE, id = "demo-bot-3", who = "Mika"),
            )
        } else {
            emptyList()
        }
        val notification = GlanceNotification.build(context, entry, avatar, budget, couldNotSend = state == "could_not_send", others = others, now = now)
        try {
            manager.notify(GlanceNotification.TAG, GlanceNotification.NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    /** The cast portrait of [id] on a round background in the member's colour; null for an unknown id. */
    private fun avatarFor(context: Context, id: String): Bitmap? {
        val member = SeiraCast.decode(SeiraAssets.forContext(context).castJson()).firstOrNull { it.id == id } ?: return null
        val size = 256
        val portrait = SeiraCharacterSnapshot.render(
            context, member.mascotBody, member.color, member.mascotAccessories, null, size, CharacterMood.IDLE, 0f,
        )
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0xB8, 0xE2, 0xEE) }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        canvas.drawBitmap(portrait, 0f, 0f, null)
        return out
    }
}

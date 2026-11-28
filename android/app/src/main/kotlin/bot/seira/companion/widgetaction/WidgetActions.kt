package bot.seira.companion.widgetaction

import android.content.Context
import androidx.glance.action.ActionParameters
import bot.seira.companion.core.Chat
import bot.seira.companion.core.Glance
import bot.seira.companion.core.Session
import bot.seira.companion.glance.GlanceActionHandler
import bot.seira.companion.glance.GlanceActions
import bot.seira.companion.routine.RoutineCountdownObserver
import bot.seira.companion.widget.WidgetApproval
import bot.seira.companion.widget.WidgetFeedback
import bot.seira.companion.widget.WidgetSnapshot
import kotlinx.coroutines.CancellationException

/**
 * What the widget buttons do. Each call answers whether it landed. A failure leaves a Could not
 * send note for the widget, and every call asks the widgets to redraw at the end.
 */
class WidgetActions(
    private val context: Context,
    private val handler: GlanceActionHandler,
    private val session: Session,
    private val routines: RoutineCountdownObserver,
    private val feedback: WidgetFeedback,
    private val refresh: suspend () -> Unit,
) {
    /**
     * Deny, Allow once or an option, under the notification's rules. Allow once also needs the whole
     * request text to fit the widget at ([widthDp], [heightDp]), the size the widget drew at.
     */
    suspend fun answer(request: GlanceActions.Request, widthDp: Int, heightDp: Int): Boolean {
        val landed = try {
            handler.handle(request) { ask -> WidgetApproval.canAllow(context, ask, widthDp, heightDp) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
        val target = WidgetFeedback.ask(request.requestId)
        if (landed) {
            feedback.clear(target)
        } else if (Glance.currentAsk(session.state.value, request.botId, request.requestId) != null) {
            feedback.mark(target, WidgetFeedback.State.FAILED)
        }
        refresh()
        return landed
    }

    /** Sends one of the last prompts again, to the bot it first went to. */
    suspend fun sendPrompt(prompt: WidgetSnapshot.Prompt): Boolean {
        val target = WidgetFeedback.chip(prompt.botId, prompt.text)
        val sent = try {
            send(prompt)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
        feedback.mark(target, if (sent) WidgetFeedback.State.SENT else WidgetFeedback.State.FAILED)
        refresh()
        return sent
    }

    private suspend fun send(prompt: WidgetSnapshot.Prompt): Boolean {
        if (prompt.text.isBlank() || !handler.awaitLive()) return false
        val bot = session.state.value.bot(prompt.botId) ?: return false
        session.actionError = null
        session.send(prompt.text, Chat.BotChat(bot))
        val landed = session.actionError == null && session.status.value !is Session.Status.Unauthorized
        session.actionError = null
        return landed
    }

    /** Run now. The observer starts the routine and reads the routines again. */
    suspend fun runRoutine(routineId: String): Boolean {
        val target = WidgetFeedback.routine(routineId)
        val started = try {
            routines.runNow(routineId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        }
        if (started) feedback.clear(target) else feedback.mark(target, WidgetFeedback.State.FAILED)
        refresh()
        return started
    }
}

internal object WidgetActionKeys {
    val CHOICE = ActionParameters.Key<String>("seira.widget.choice")
    val BOT_ID = ActionParameters.Key<String>("seira.widget.botId")
    val THREAD_ID = ActionParameters.Key<String>("seira.widget.threadId")
    val REQUEST_ID = ActionParameters.Key<String>("seira.widget.requestId")
    val OPTION = ActionParameters.Key<String>("seira.widget.option")
    val WIDTH = ActionParameters.Key<Int>("seira.widget.width")
    val HEIGHT = ActionParameters.Key<Int>("seira.widget.height")
    val TEXT = ActionParameters.Key<String>("seira.widget.text")
    val BOT_NAME = ActionParameters.Key<String>("seira.widget.botName")
    val ROUTINE_ID = ActionParameters.Key<String>("seira.widget.routineId")
}

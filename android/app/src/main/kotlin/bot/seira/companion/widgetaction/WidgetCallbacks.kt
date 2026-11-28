package bot.seira.companion.widgetaction

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionParametersOf
import bot.seira.companion.SeiraApp
import bot.seira.companion.glance.GlanceActions
import bot.seira.companion.widget.WidgetFeedback
import bot.seira.companion.widget.WidgetRegistry
import bot.seira.companion.widget.WidgetSnapshot

private fun Context.actions(): WidgetActions? {
    val app = applicationContext as? SeiraApp ?: return null
    return WidgetActions(
        context = applicationContext,
        handler = app.glanceActions,
        session = app.session,
        routines = app.routineCountdown,
        feedback = WidgetFeedback(applicationContext),
        refresh = { WidgetRegistry.updateAll(applicationContext) },
    )
}

/** Deny, Allow once or an option of a question, from the Needs you widget. */
class AnswerAskCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val choice = parameters[WidgetActionKeys.CHOICE]?.let { name -> GlanceActions.Choice.entries.firstOrNull { it.name == name } } ?: return
        val request = GlanceActions.Request(
            choice = choice,
            botId = parameters[WidgetActionKeys.BOT_ID] ?: return,
            threadId = parameters[WidgetActionKeys.THREAD_ID] ?: return,
            requestId = parameters[WidgetActionKeys.REQUEST_ID] ?: return,
            option = parameters[WidgetActionKeys.OPTION]?.takeIf { it.isNotEmpty() },
        )
        context.actions()?.answer(
            request,
            widthDp = parameters[WidgetActionKeys.WIDTH] ?: 0,
            heightDp = parameters[WidgetActionKeys.HEIGHT] ?: 0,
        )
    }

    companion object {
        fun action(request: GlanceActions.Request, widthDp: Int, heightDp: Int) = actionRunCallback<AnswerAskCallback>(
            actionParametersOf(
                WidgetActionKeys.CHOICE to request.choice.name,
                WidgetActionKeys.BOT_ID to request.botId,
                WidgetActionKeys.THREAD_ID to request.threadId,
                WidgetActionKeys.REQUEST_ID to request.requestId,
                WidgetActionKeys.OPTION to request.option.orEmpty(),
                WidgetActionKeys.WIDTH to widthDp,
                WidgetActionKeys.HEIGHT to heightDp,
            ),
        )
    }
}

/** A chip of the Quick task widget: sends the prompt again. */
class SendPromptCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val text = parameters[WidgetActionKeys.TEXT]?.takeIf { it.isNotBlank() } ?: return
        val botId = parameters[WidgetActionKeys.BOT_ID]?.takeIf { it.isNotBlank() } ?: return
        context.actions()?.sendPrompt(WidgetSnapshot.Prompt(text, botId, parameters[WidgetActionKeys.BOT_NAME].orEmpty()))
    }

    companion object {
        fun action(prompt: WidgetSnapshot.Prompt) = actionRunCallback<SendPromptCallback>(
            actionParametersOf(
                WidgetActionKeys.TEXT to prompt.text,
                WidgetActionKeys.BOT_ID to prompt.botId,
                WidgetActionKeys.BOT_NAME to prompt.botName,
            ),
        )
    }
}

/** The Run now button of the Routines widget. */
class RunRoutineCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[WidgetActionKeys.ROUTINE_ID]?.takeIf { it.isNotBlank() } ?: return
        context.actions()?.runRoutine(id)
    }

    companion object {
        fun action(routineId: String) = actionRunCallback<RunRoutineCallback>(
            actionParametersOf(WidgetActionKeys.ROUTINE_ID to routineId),
        )
    }
}

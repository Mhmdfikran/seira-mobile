package bot.seira.companion.glance

import bot.seira.companion.core.Chat
import bot.seira.companion.core.CompanionState
import bot.seira.companion.core.Glance
import bot.seira.companion.core.GlanceAsk
import bot.seira.companion.core.GlanceAskKind
import bot.seira.companion.core.GlanceBudget
import bot.seira.companion.core.GlanceState
import bot.seira.companion.core.Message
import bot.seira.companion.core.OptionCard
import bot.seira.companion.core.Session
import bot.seira.companion.core.TypedAnswerResult
import bot.seira.companion.notifications.NotificationApproval
import bot.seira.companion.notifications.notificationChat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs the Glance buttons: Deny, Allow once, option answers, Reply, Stop and Try again. Approvals and answers use the chat card's own path.
 *
 * Security invariant: an allow from Glance answers only the current plain permission
 * request whose whole text the notification showed. It never remembers the permission.
 */
class GlanceActionHandler(
    private val context: android.content.Context,
    private val session: Session,
    private val notifier: GlanceNotifier,
    private val budget: () -> GlanceBudget,
    private val readyWaitMs: Long = READY_WAIT_MS,
) {
    /**
     * True when the action landed. [replyText] is what the person typed into the Reply box.
     * [allowCheck] replaces the notification's whole-text check for a surface with its own layout.
     */
    suspend fun handle(
        request: GlanceActions.Request,
        replyText: String? = null,
        allowCheck: ((GlanceAsk) -> Boolean)? = null,
    ): Boolean {
        val token = tokenOf(request)
        try {
            if (!awaitLive()) {
                notifier.markFailed(token)
                return false
            }
            return when (request.choice) {
                GlanceActions.Choice.DENY, GlanceActions.Choice.ALLOW -> approve(request, token, allowCheck)
                GlanceActions.Choice.ANSWER -> answer(request, request.option, token)
                GlanceActions.Choice.REPLY -> answer(request, replyText?.trim()?.takeIf { it.isNotEmpty() }, token)
                GlanceActions.Choice.STOP -> stop(request, token)
                GlanceActions.Choice.RETRY -> retry(request, token)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            notifier.markFailed(token)
            return false
        }
    }

    private fun tokenOf(request: GlanceActions.Request): String = when (request.choice) {
        GlanceActions.Choice.STOP -> GlanceNotifier.failureToken(request.botId, request.threadId, GlanceState.WORKING)
        GlanceActions.Choice.RETRY -> GlanceNotifier.failureToken(request.botId, request.threadId, GlanceState.FAILED)
        else -> request.requestId
    }

    private suspend fun approve(request: GlanceActions.Request, token: String, allowCheck: ((GlanceAsk) -> Boolean)?): Boolean {
        val state = session.state.value
        val ask = Glance.currentAsk(state, request.botId, request.requestId) ?: return false
        if (ask.kind != GlanceAskKind.APPROVAL || ask.threadId != request.threadId) return false
        val allow = request.choice == GlanceActions.Choice.ALLOW
        if (allow && !(allowCheck?.invoke(ask) ?: GlanceNotification.canAllow(context, ask, budget()))) return false

        val pending = pendingCard(state, request) ?: return false
        if (!Glance.isPlainPermission(pending)) return false
        val chat = state.notificationChat(request.botId, request.threadId) ?: return false
        val choice = if (allow) {
            NotificationApproval.find(state, request.botId, request.threadId, request.requestId)?.choice
        } else {
            pending.options.firstOrNull { pending.responseBehavior(it) == "deny" }
        } ?: return false

        session.actionError = null
        val answered = session.answer(chat, pending, choice, rememberingPermission = false)
        val landed = session.actionError == null && session.status.value !is Session.Status.Unauthorized
        session.actionError = null
        if (!landed) {
            notifier.markFailed(token)
            return false
        }
        return answered != OUTCOME_UNAVAILABLE
    }

    /** Answers the current question in words, from an option button or the Reply box. */
    private suspend fun answer(request: GlanceActions.Request, words: String?, token: String): Boolean {
        if (words == null) return false
        val state = session.state.value
        val ask = Glance.currentAsk(state, request.botId, request.requestId) ?: return false
        if (ask.kind != GlanceAskKind.QUESTION || ask.threadId != request.threadId) return false
        if (request.choice == GlanceActions.Choice.ANSWER && words !in ask.options) return false
        val card = pendingCard(state, request) ?: return false
        val chat = state.notificationChat(request.botId, request.threadId) ?: return false
        return when (session.answerInWords(chat, card, words)) {
            TypedAnswerResult.Answered -> true
            TypedAnswerResult.Gone -> false
            is TypedAnswerResult.Failed -> {
                notifier.markFailed(token)
                false
            }
        }
    }

    private suspend fun stop(request: GlanceActions.Request, token: String): Boolean {
        val state = session.state.value
        val glance = Glance.bots(state).firstOrNull { it.botId == request.botId && it.threadId == request.threadId }
        if (glance?.state != GlanceState.WORKING) return false
        val chat = state.notificationChat(request.botId, request.threadId) ?: return false
        session.actionError = null
        session.interrupt(chat)
        return landed(token)
    }

    private suspend fun retry(request: GlanceActions.Request, token: String): Boolean {
        val state = session.state.value
        val glance = Glance.bots(state).firstOrNull { it.botId == request.botId && it.threadId == request.threadId }
        if (glance?.state != GlanceState.FAILED || !glance.canRetry) return false
        val chat = state.notificationChat(request.botId, request.threadId) as? Chat.BotChat ?: return false
        session.actionError = null
        val sent = session.retryLast(chat)
        return landed(token) && sent
    }

    private fun landed(token: String): Boolean {
        val ok = session.actionError == null && session.status.value !is Session.Status.Unauthorized
        session.actionError = null
        if (!ok) notifier.markFailed(token)
        return ok
    }

    private fun pendingCard(state: CompanionState, request: GlanceActions.Request): OptionCard? =
        state.messages[request.threadId].orEmpty()
            .filter { it.kind == Message.Kind.OPTIONS && it.card?.isPending == true && it.card?.requestId == request.requestId }
            .singleOrNull()?.card

    /** True once the stream is live; false when nothing is paired or it does not come up in time. */
    suspend fun awaitLive(): Boolean {
        session.awaitRestored()
        if (session.connection.value == null) return false
        session.connect()
        val status = withTimeoutOrNull(readyWaitMs) {
            session.status.first { it is Session.Status.Live || it is Session.Status.Unauthorized }
        }
        return status is Session.Status.Live
    }

    companion object {
        const val READY_WAIT_MS = 8_000L
        private const val OUTCOME_UNAVAILABLE = "unavailable"
    }
}

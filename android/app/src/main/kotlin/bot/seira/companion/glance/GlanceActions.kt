package bot.seira.companion.glance

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import bot.seira.companion.notifications.LocalNotificationPoster
import bot.seira.companion.notifications.NotificationActions

/** The buttons of the Glance notification that act without opening the app. */
object GlanceActions {
    enum class Choice(val action: String, val path: String, val needsAsk: Boolean) {
        DENY("bot.seira.companion.action.GLANCE_DENY", "deny", true),
        ALLOW("bot.seira.companion.action.GLANCE_ALLOW", "allow", true),
        ANSWER("bot.seira.companion.action.GLANCE_ANSWER", "answer", true),
        REPLY("bot.seira.companion.action.GLANCE_REPLY", "reply", true),
        STOP("bot.seira.companion.action.GLANCE_STOP", "stop", false),
        RETRY("bot.seira.companion.action.GLANCE_RETRY", "retry", false);

        /** Security: from the lock screen only Deny and Stop act at once. Every choice that makes a bot run or answer needs the phone unlocked. */
        val needsUnlock: Boolean get() = this != DENY && this != STOP
    }

    /** [requestId] is empty for Stop and Try again. [option] is the words of an option button. */
    data class Request(
        val choice: Choice,
        val botId: String,
        val threadId: String,
        val requestId: String = "",
        val option: String? = null,
    )

    private const val EXTRA_REQUEST_ID = "seira.glance.requestId"
    private const val EXTRA_OPTION = "seira.glance.option"

    fun intent(context: Context, request: Request): Intent =
        Intent(context, GlanceActionReceiver::class.java).apply {
            action = request.choice.action
            data = Uri.parse(
                "seira://glance/${request.choice.path}/${Uri.encode(request.botId)}/" +
                    "${Uri.encode(request.threadId)}/${Uri.encode(request.requestId)}" +
                    (request.option?.let { "?option=${Uri.encode(it)}" } ?: ""),
            )
            putExtra(LocalNotificationPoster.EXTRA_BOT_ID, request.botId)
            putExtra(LocalNotificationPoster.EXTRA_THREAD_ID, request.threadId)
            putExtra(EXTRA_REQUEST_ID, request.requestId)
            request.option?.let { putExtra(EXTRA_OPTION, it) }
        }

    fun request(intent: Intent): Request? {
        val choice = Choice.entries.firstOrNull { it.action == intent.action } ?: return null
        val botId = intent.getStringExtra(LocalNotificationPoster.EXTRA_BOT_ID)?.takeIf { it.isNotBlank() } ?: return null
        val threadId = intent.getStringExtra(LocalNotificationPoster.EXTRA_THREAD_ID)?.takeIf { it.isNotBlank() } ?: return null
        val requestId = intent.getStringExtra(EXTRA_REQUEST_ID).orEmpty()
        if (choice.needsAsk && requestId.isBlank()) return null
        val option = intent.getStringExtra(EXTRA_OPTION)
        if (choice == Choice.ANSWER && option.isNullOrBlank()) return null
        return Request(choice, botId, threadId, requestId, option)
    }

    /** What the person typed into the Reply box, or null. */
    fun replyText(intent: Intent): String? = NotificationActions.replyText(intent)

    private fun code(request: Request): Int =
        "${request.choice.path}\n${request.botId}\n${request.threadId}\n${request.requestId}\n${request.option}".hashCode()

    fun answerAction(
        context: Context,
        label: String,
        choice: Choice,
        botId: String,
        threadId: String,
        requestId: String = "",
        option: String? = null,
    ): NotificationCompat.Action {
        val request = Request(choice, botId, threadId, requestId, option)
        val pending = PendingIntent.getBroadcast(
            context,
            code(request),
            intent(context, request),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(0, label, pending)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_NONE)
            .setShowsUserInterface(false)
            .setAuthenticationRequired(choice.needsUnlock)
            .build()
    }

    /** The Reply button: the system collects the words and hands them back with the broadcast. */
    fun replyAction(
        context: Context,
        label: String,
        botId: String,
        threadId: String,
        requestId: String,
    ): NotificationCompat.Action {
        val request = Request(Choice.REPLY, botId, threadId, requestId)
        val pending = PendingIntent.getBroadcast(
            context,
            code(request),
            intent(context, request),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val input = RemoteInput.Builder(NotificationActions.KEY_REPLY).setLabel(label).build()
        return NotificationCompat.Action.Builder(0, label, pending)
            .addRemoteInput(input)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .setAllowGeneratedReplies(false)
            .setAuthenticationRequired(true)
            .build()
    }
}

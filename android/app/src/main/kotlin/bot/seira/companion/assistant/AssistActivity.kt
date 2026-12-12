package bot.seira.companion.assistant

import android.app.Activity
import android.os.Bundle
import bot.seira.companion.notifications.LocalNotificationPoster
import bot.seira.companion.tile.NewTaskIntents

/**
 * The assistant gesture of Android: opens a new message to the chief of staff and starts dictation.
 *
 * Any app can send `ACTION_ASSIST`. So this reads nothing from the intent, never sends a message and never starts a
 * call. It asks for dictation only when the person chose Seira as the assistant, and the words stay in the draft.
 */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val composer = NewTaskIntents.intent(this)
        if (DefaultAssistant.isSeira(this)) {
            composer.getStringExtra(LocalNotificationPoster.EXTRA_THREAD_ID)?.let { AssistDictation.request(it) }
        }
        startActivity(composer)
        finish()
    }
}

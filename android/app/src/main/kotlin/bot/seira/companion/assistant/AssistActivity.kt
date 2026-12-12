package bot.seira.companion.assistant

import android.app.Activity
import android.os.Bundle
import bot.seira.companion.tile.NewTaskIntents

/**
 * The assistant gesture of Android: opens a new message to the chief of staff, as the New task tile does.
 *
 * Any app can send `ACTION_ASSIST`, so this only navigates. It reads nothing from the intent, which can carry the name
 * and the content of the app below.
 */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(NewTaskIntents.intent(this))
        finish()
    }
}

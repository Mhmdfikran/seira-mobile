package bot.seira.companion.tile

import android.content.Intent
import android.service.quicksettings.Tile
import bot.seira.companion.R
import bot.seira.companion.SeiraApp
import bot.seira.companion.notifications.NotificationIntents
import bot.seira.companion.shortcuts.talkChief
import bot.seira.companion.widget.WidgetSnapshotStore
import bot.seira.companion.widget.openAppIntent

/** Quick Settings tile that opens a new message to the chief of staff, with the keyboard ready. */
open class NewTaskTileService : TalkTileService() {
    override val labelRes: Int get() = R.string.tile_new_task_label

    override fun clickIntent(): Intent = NewTaskIntents.intent(this)

    override fun stateFor(paired: Boolean): Int = Tile.STATE_INACTIVE
}

/** The request that opens the composer of the chief of staff. */
object NewTaskIntents {
    fun intent(context: android.content.Context): Intent {
        val app = context.applicationContext as? SeiraApp
        val live = app?.session?.state?.value?.talkChief()?.let { it.id to it.threadId }
        val frozen = WidgetSnapshotStore.forContext(context).read()?.chief?.let { it.botId to it.threadId }
        return intentFor(context, live, frozen)
    }

    /** The chief from the live session first, then the one frozen in the widget snapshot. */
    internal fun intentFor(context: android.content.Context, live: Pair<String, String>?, frozen: Pair<String, String>?): Intent {
        val (botId, threadId) = (live?.takeIf { it.second.isNotBlank() } ?: frozen?.takeIf { it.second.isNotBlank() })
            ?: return openAppIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return NotificationIntents.openIntent(context, botId, threadId, focusComposer = true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

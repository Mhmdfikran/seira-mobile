package bot.seira.companion.tile

import android.app.Application
import android.content.Intent
import bot.seira.companion.MainActivity
import bot.seira.companion.R
import bot.seira.companion.notifications.NotificationIntents
import bot.seira.companion.widget.WidgetSnapshot
import bot.seira.companion.widget.WidgetSnapshotStore
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NewTaskTileTest {
    private lateinit var context: Application

    @BeforeTest
    fun setUp() {
        context = RuntimeEnvironment.getApplication() as Application
        WidgetSnapshotStore.forContext(context).remove()
    }

    class RecordingTile : NewTaskTileService() {
        var started: Intent? = null

        override fun deviceLocked(): Boolean = false

        override fun startTalk(intent: Intent) {
            started = intent
        }
    }

    @Test
    fun `the tile opens the composer of the chief`() {
        WidgetSnapshotStore.forContext(context).write(
            WidgetSnapshot(1, "c", chief = WidgetSnapshot.Chief("bot-1", "Scout", "green", "k", "task-1")),
        )

        val intent = NewTaskIntents.intent(context)

        assertEquals(NotificationIntents.ACTION_OPEN, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals("bot-1", intent.getStringExtra(bot.seira.companion.notifications.LocalNotificationPoster.EXTRA_BOT_ID))
        assertEquals("task-1", intent.getStringExtra(bot.seira.companion.notifications.LocalNotificationPoster.EXTRA_THREAD_ID))
        assertTrue(intent.getBooleanExtra(NotificationIntents.EXTRA_FOCUS_COMPOSER, false))
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun `with no chief the tile opens the app`() {
        val intent = NewTaskIntents.intent(context)

        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertNull(intent.getStringExtra(bot.seira.companion.notifications.LocalNotificationPoster.EXTRA_BOT_ID))
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun `a tap on the tile starts that intent and the tile has its own label`() {
        WidgetSnapshotStore.forContext(context).write(
            WidgetSnapshot(1, "c", chief = WidgetSnapshot.Chief("bot-1", "Scout", "green", "k", "task-1")),
        )
        val tile = Robolectric.setupService(RecordingTile::class.java)

        tile.onClick()

        assertEquals("bot-1", tile.started?.getStringExtra(bot.seira.companion.notifications.LocalNotificationPoster.EXTRA_BOT_ID))
        assertEquals(R.string.tile_new_task_label, tile.labelRes)
    }
}

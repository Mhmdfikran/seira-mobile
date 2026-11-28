package bot.seira.companion.tile

import android.app.Application
import android.content.Intent
import bot.seira.companion.MainActivity
import bot.seira.companion.R
import bot.seira.companion.notifications.NotificationIntents
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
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
    }

    class RecordingTile : NewTaskTileService() {
        var started: Intent? = null

        override fun deviceLocked(): Boolean = false

        override fun startTalk(intent: Intent) {
            started = intent
        }
    }

    @Test
    fun `the tile can be tapped with or without a pairing`() {
        val tile = Robolectric.setupService(RecordingTile::class.java)

        assertEquals(android.service.quicksettings.Tile.STATE_INACTIVE, tile.stateFor(paired = true))
        assertEquals(android.service.quicksettings.Tile.STATE_INACTIVE, tile.stateFor(paired = false))
    }

    @Test
    fun `the live chief wins over the frozen one`() {
        val intent = NewTaskIntents.intentFor(context, live = "live" to "live-thread", frozen = "old" to "old-thread")

        assertEquals("live", intent.getStringExtra(bot.seira.companion.notifications.LocalNotificationPoster.EXTRA_BOT_ID))
    }

    @Test
    fun `the tile opens the composer of the chief`() {
        val intent = NewTaskIntents.intentFor(context, live = null, frozen = "bot-1" to "task-1")

        assertEquals(NotificationIntents.ACTION_OPEN, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals("bot-1", intent.getStringExtra(bot.seira.companion.notifications.LocalNotificationPoster.EXTRA_BOT_ID))
        assertEquals("task-1", intent.getStringExtra(bot.seira.companion.notifications.LocalNotificationPoster.EXTRA_THREAD_ID))
        assertTrue(intent.getBooleanExtra(NotificationIntents.EXTRA_FOCUS_COMPOSER, false))
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun `with no chief the tile opens the app`() {
        val intent = NewTaskIntents.intentFor(context, live = null, frozen = null)

        assertNotNull(intent.component)
        assertNull(intent.getStringExtra(bot.seira.companion.notifications.LocalNotificationPoster.EXTRA_BOT_ID))
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun `a tap on the tile does not start a call and the tile has its own label`() {
        val tile = Robolectric.setupService(RecordingTile::class.java)

        tile.onClick()

        assertNotNull(tile.started)
        assertNotEquals(TalkIntents.ACTION_TALK, tile.started?.action)
        assertEquals(R.string.tile_new_task_label, tile.labelRes)
    }
}

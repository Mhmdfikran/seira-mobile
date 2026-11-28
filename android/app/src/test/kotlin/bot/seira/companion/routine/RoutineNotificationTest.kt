package bot.seira.companion.routine

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import bot.seira.companion.notifications.LocalNotificationPoster
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoutineNotificationTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val upcoming = RoutineCountdown.Upcoming("routine-1", "Nightly report", "bot-1", "Scout", "thread-1", runAt = 400_000)

    private fun clean(value: CharSequence?) = value?.toString().orEmpty().replace("‎", "")

    @Test
    fun `the notification counts down to the run and goes away when the run starts`() {
        val notification = RoutineNotification.build(context, upcoming, null, now = 100_000)

        assertEquals("Nightly report starts soon", clean(notification.extras.getCharSequence(Notification.EXTRA_TITLE)))
        assertEquals("Scout", clean(notification.extras.getCharSequence(Notification.EXTRA_TEXT)))
        assertEquals(400_000L, notification.`when`)
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals(300_000L, notification.timeoutAfter)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    @Test
    fun `it is silent, on its own quiet channel, and shows the bot face`() {
        val notification = RoutineNotification.build(context, upcoming, Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), now = 0)
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(RoutineNotification.CHANNEL_ID)

        assertEquals("routine_countdown", notification.channelId)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertFalse(channel.shouldVibrate())
        assertNotNull(notification.getLargeIcon())
    }

    @Test
    fun `it offers Run now and Open, and Run now names the routine`() {
        val notification = RoutineNotification.build(context, upcoming, null, now = 0)

        assertEquals(listOf("Run now", "Open"), notification.actions.map { it.title.toString() })
        val run = shadowOf(notification.actions[0].actionIntent).savedIntent
        assertEquals(RoutineNotification.ACTION_RUN, run.action)
        assertEquals("routine-1", run.getStringExtra(RoutineNotification.EXTRA_ROUTINE_ID))
        assertTrue(notification.actions[0].isAuthenticationRequired)
        val open = shadowOf(notification.actions[1].actionIntent).savedIntent
        assertEquals("bot-1", open.getStringExtra(LocalNotificationPoster.EXTRA_BOT_ID))
        assertEquals("thread-1", open.getStringExtra(LocalNotificationPoster.EXTRA_THREAD_ID))
    }

    @Test
    fun `Open still opens the app while the bot is not loaded`() {
        val notification = RoutineNotification.build(context, upcoming.copy(threadId = ""), null, now = 0)
        val open = shadowOf(notification.actions[1].actionIntent).savedIntent

        assertEquals(android.content.Intent.ACTION_MAIN, open.action)
        assertNull(open.getStringExtra(LocalNotificationPoster.EXTRA_THREAD_ID))
    }

    @Test
    fun `the lock screen copy does not name the routine`() {
        val public = RoutineNotification.build(context, upcoming, null, now = 0).publicVersion

        assertEquals("Scout", clean(public.extras.getCharSequence(Notification.EXTRA_TITLE)))
        assertFalse(clean(public.extras.getCharSequence(Notification.EXTRA_TEXT)).contains("Nightly"))
    }

    @Test
    fun `on Android 16 it asks to be a Live Update, before that it does not`() {
        val promoted = RoutineNotification.build(context, upcoming, null, now = 0, promotionSdk = 36)
        val plain = RoutineNotification.build(context, upcoming, null, now = 0, promotionSdk = 35)

        assertTrue(promoted.extras.getBoolean("android.requestPromotedOngoing"))
        assertFalse(plain.extras.getBoolean("android.requestPromotedOngoing"))
    }
}

package bot.seira.companion.routine

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import bot.seira.companion.TestWaits
import bot.seira.companion.core.Fleet
import bot.seira.companion.notifications.NotificationFixture
import bot.seira.companion.notifications.NotificationFixture.liveSession
import bot.seira.companion.notifications.NotificationFixture.unpairedSession
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoutineCountdownObserverTest {
    private lateinit var server: MockWebServer
    private lateinit var context: Application
    private lateinit var manager: NotificationManager
    private val requests = CopyOnWriteArrayList<String>()
    private var nextRunAt: Double? = 3_600_000.0
    private var enabled = true
    private var runFails = false

    private class FakeAlarms(context: Application) : RoutineAlarms(context) {
        val scheduled = mutableListOf<RoutineCountdown.Upcoming>()
        var cancels = 0

        override fun schedule(upcoming: RoutineCountdown.Upcoming) {
            scheduled += upcoming
        }

        override fun cancel() {
            cancels++
        }
    }

    @BeforeTest
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        manager = context.getSystemService(NotificationManager::class.java)
        manager.cancelAll()
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += "${request.method} ${request.path}"
                    return when {
                        request.method == "GET" && request.path == "/api/routines" -> NotificationFixture.ok(routinesJson())
                        request.method == "POST" && request.path == "/api/routines/routine-1/run" ->
                            if (runFails) MockResponse().setResponseCode(409).setBody("{}") else NotificationFixture.ok(runJson())
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            start()
        }
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `a routine that is far away gets an alarm five minutes before its run and no notification yet`() = runTest {
        val rig = rig()
        settle { rig.alarms.scheduled.isNotEmpty() }

        assertEquals(1, rig.alarms.scheduled.size)
        val upcoming = rig.alarms.scheduled.single()
        assertEquals("routine-1", upcoming.routineId)
        assertEquals("Scout", upcoming.botName)
        assertEquals(3_600_000L - RoutineCountdown.LEAD_MS, upcoming.notifyAt)
        assertNull(posted())
    }

    @Test
    fun `inside the last five minutes the countdown shows at once`() = runTest {
        nextRunAt = 240_000.0
        rig()
        settle { posted() != null }

        val notification = assertNotNull(posted())
        assertEquals("Nightly starts soon", notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString().replace("‎", ""))
    }

    @Test
    fun `the routines are read again every fifteen minutes while the phone is live`() = runTest {
        val rig = rig()
        settle { rig.alarms.scheduled.isNotEmpty() }

        advanceTimeBy(RoutineCountdown.REFRESH_MS + 1)
        settle { requests.count { it == "GET /api/routines" } == 2 }
    }

    @Test
    fun `a routine that is switched off takes its alarm and its notification away`() = runTest {
        nextRunAt = 240_000.0
        val rig = rig()
        settle { posted() != null }

        enabled = false
        advanceTimeBy(RoutineCountdown.REFRESH_MS + 1)
        settle { posted() == null }

        assertNull(posted())
        assertTrue(rig.alarms.cancels > 0)
    }

    @Test
    fun `Run now starts the routine and reads the routines again`() = runTest {
        nextRunAt = 240_000.0
        val rig = rig()
        settle { posted() != null }
        val reads = requests.count { it == "GET /api/routines" }

        assertTrue(rig.observer.runNow("routine-1"))

        assertTrue(requests.contains("POST /api/routines/routine-1/run"))
        assertTrue(requests.count { it == "GET /api/routines" } > reads)
    }

    @Test
    fun `a Run now that fails keeps the countdown, says Could not start and keeps Open`() = runTest {
        nextRunAt = 240_000.0
        runFails = true
        val rig = rig(clock = { 0L })
        settle { posted() != null }

        assertFalse(rig.observer.runNow("routine-1"))

        val notification = assertNotNull(posted())
        val shown = notification.extras.keySet().mapNotNull { notification.extras.getCharSequence(it)?.toString() }
        assertTrue(shown.any { it.replace("\u200e", "") == "Could not start" })
        assertTrue(notification.actions.map { it.title.toString() }.contains("Open"))
    }

    @Test
    fun `Run now for a routine that is gone starts nothing`() = runTest {
        val rig = rig()
        settle { rig.alarms.scheduled.isNotEmpty() }

        assertFalse(rig.observer.runNow("other"))
        assertFalse(requests.any { it.startsWith("POST") })
    }

    @Test
    fun `nothing shows after the run time`() = runTest {
        val rig = rig()
        settle { rig.alarms.scheduled.isNotEmpty() }
        rig.observer.post(rig.alarms.scheduled.single().copy(runAt = 0))

        assertNull(posted())
    }

    @Test
    fun `when the phone is unpaired the alarm and the notification go away and nothing is read`() = runTest {
        val alarms = FakeAlarms(context)
        val session = unpairedSession()
        RoutineCountdownObserver(context, session, alarms, now = { testScheduler.currentTime }).start(backgroundScope)
        runCurrent()

        assertTrue(alarms.cancels > 0)
        assertTrue(requests.isEmpty())
    }

    private fun TestScope.settle(done: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TestWaits.ASYNC_MS)
        while (System.nanoTime() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            runCurrent()
            if (done()) return
            Thread.sleep(20)
        }
        check(done()) { "condition not met" }
    }

    private class Rig(val observer: RoutineCountdownObserver, val alarms: FakeAlarms)

    private suspend fun TestScope.rig(clock: (() -> Long)? = null): Rig {
        val session = liveSession(server, Fleet(listOf(NotificationFixture.bot()), emptyList()))
        val alarms = FakeAlarms(context)
        val observer = RoutineCountdownObserver(context, session, alarms, now = clock ?: { testScheduler.currentTime })
        observer.start(backgroundScope)
        return Rig(observer, alarms)
    }

    private fun posted() = shadowOf(manager).getNotification(RoutineNotification.TAG, RoutineNotification.NOTIFICATION_ID)

    private fun routinesJson(): String {
        val at = nextRunAt?.let { ""","nextRunAt":$it""" }.orEmpty()
        return """{"routines":[{"id":"routine-1","name":"Nightly","prompt":"Go","botId":"bot-1","runOn":"maus","enabled":$enabled,""" +
            """"schedule":{"type":"daily","time":"09:00","weekdays":[0,1,2,3,4,5,6]},"durationMinutes":30,"createdAt":0,"updatedAt":0$at}],"runs":[]}"""
    }

    private fun runJson(): String =
        """{"run":{"id":"run-1","routineId":"routine-1","routineName":"Nightly","botId":"bot-1","runOn":"maus","scheduledFor":0,"status":"running","manual":true,"createdAt":0}}"""
}

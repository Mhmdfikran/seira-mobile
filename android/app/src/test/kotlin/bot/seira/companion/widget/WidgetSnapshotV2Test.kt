package bot.seira.companion.widget

import android.app.Application
import bot.seira.companion.core.ActivityDetail
import bot.seira.companion.core.CompanionState
import bot.seira.companion.core.Routine
import bot.seira.companion.core.RoutineSchedule
import bot.seira.companion.notifications.NotificationFixture
import bot.seira.companion.widget.WidgetFixture.NOW
import bot.seira.companion.widget.WidgetFixture.snapshot
import java.io.File
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetSnapshotV2Test {
    private val json = Json { ignoreUnknownKeys = true }
    private val utc = ZoneId.of("UTC")

    @Test
    fun `a snapshot of the previous version decodes with the new fields at their defaults`() {
        val old = """{"writtenAt":1,"connectionId":"c","detail":"reduced","rows":[{"botId":"b","threadId":"t","name":"n","color":"green","lookKey":"k","kind":"needsYou","line":"l","since":5}]}"""

        val read = json.decodeFromString<WidgetSnapshot>(old)

        val row = read.rows.single()
        assertNull(row.startedAt)
        assertNull(row.activity)
        assertNull(row.stepsDone)
        assertNull(row.mood)
        assertNull(row.said)
        assertNull(row.ask)
        assertTrue(read.routines.isEmpty())
        assertEquals(0, read.routinesToday)
        assertNull(read.chief)
        assertTrue(read.prompts.isEmpty())
    }

    @Test
    fun `the new fields round trip through the store`() {
        val full = WidgetSnapshot(
            writtenAt = NOW,
            connectionId = "c",
            detail = "reduced",
            rows = listOf(
                WidgetFixture.working().copy(
                    startedAt = NOW - 60_000, activity = "editing", stepsDone = 2, stepsTotal = 5, mood = "working", said = "On it",
                ),
                WidgetFixture.row().copy(
                    ask = WidgetSnapshot.Ask(WidgetSnapshot.AskKind.APPROVAL, "request-1", "Run a command", "git push", listOf("Allow", "Deny")),
                ),
            ),
            routines = listOf(WidgetSnapshot.RoutineRow("r1", "Nightly", "b", "Scout", "k", "green", NOW + 1_000, "Every day at 09:00", "t")),
            routinesToday = 3,
            chief = WidgetSnapshot.Chief("b", "Scout", "green", "k", "t"),
            prompts = listOf(WidgetSnapshot.Prompt("Fix it", "b", "Scout")),
        )
        val dir = File.createTempFile("widget", "").apply { delete() }
        try {
            val store = WidgetSnapshotStore(dir)
            store.write(full)
            assertEquals(full, store.read())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `a change of the routines the chief or the prompts publishes at once`() {
        val held = snapshot()
        val later = { s: WidgetSnapshot -> s.copy(writtenAt = NOW + 1) }
        assertFalse(later(held).shouldReplace(held))
        assertTrue(later(held.copy(routinesToday = 1)).shouldReplace(held))
        assertTrue(later(held.copy(chief = WidgetSnapshot.Chief("b", "Scout"))).shouldReplace(held))
        assertTrue(later(held.copy(prompts = listOf(WidgetSnapshot.Prompt("Hi", "b")))).shouldReplace(held))
        assertTrue(
            later(held.copy(routines = listOf(WidgetSnapshot.RoutineRow("r", "N", "b", nextRunAt = NOW + 5)))).shouldReplace(held),
        )
    }

    @Test
    fun `the builder fills the routines the count of today and the chief`() {
        val bot = NotificationFixture.bot(chief = true)
        val state = CompanionState(bots = listOf(bot))
        val dayStart = 1_799_971_200_000L
        val now = dayStart + 10 * 3_600_000L
        val routines = listOf(
            routine("later-today", now + 3_600_000.0),
            routine("tomorrow", now + 20 * 3_600_000.0),
            routine("sooner", now + 1_800_000.0),
            routine("off", now + 60_000.0, enabled = false),
            routine("past", now - 60_000.0),
            routine("unknown", null),
        )

        val snapshot = state.widgetSnapshot("c", ActivityDetail.REDUCED, now, routines = routines, scheduleText = { "daily" }, zone = utc)

        assertEquals(listOf("sooner", "later-today", "tomorrow"), snapshot.routines.map { it.id })
        assertEquals("daily", snapshot.routines.first().schedule)
        assertEquals(2, snapshot.routinesToday)
        assertEquals(bot.id, snapshot.chief?.botId)
        assertEquals(bot.threadId, snapshot.chief?.threadId)
    }

    @Test
    fun `the Today count uses every routine, not the four that are kept`() {
        val now = 1_799_971_200_000L + 10 * 3_600_000L
        val routines = (1..6).map { routine("r$it", now + it * 60_000.0) } + routine("tomorrow", now + 20 * 3_600_000.0)

        val snapshot = CompanionState().widgetSnapshot("c", ActivityDetail.REDUCED, now, routines = routines, zone = utc)

        assertEquals(4, snapshot.routines.size)
        assertEquals(6, snapshot.routinesToday)
    }

    @Test
    fun `the builder keeps at most four routines`() {
        val now = 1_799_971_200_000L
        val routines = (1..6).map { routine("r$it", now + it * 60_000.0) }

        val snapshot = CompanionState().widgetSnapshot("c", ActivityDetail.REDUCED, now, routines = routines, zone = utc)

        assertEquals(4, snapshot.routines.size)
        assertEquals(6, snapshot.routinesToday)
    }

    @Test
    fun `the prompt history keeps three and dedupes`() {
        val history = PromptHistory(File.createTempFile("prompts", ".json").apply { delete() })

        history.record("one", "b", "Scout")
        history.record("two", "b", "Scout")
        history.record("three", "b", "Scout")
        history.record("four", "b", "Scout")
        assertEquals(listOf("four", "three", "two"), history.recent.value.map { it.text })

        history.record("two", "b", "Scout")
        assertEquals(listOf("two", "four", "three"), history.recent.value.map { it.text })

        history.record("x".repeat(200), "b", "Scout")
        assertEquals(200, history.recent.value.first().text.length)
        assertEquals(3, history.recent.value.size)
    }

    @Test
    fun `a prompt of 120 characters is kept whole and a prompt of 600 is cut to 500`() {
        val history = PromptHistory(File.createTempFile("prompts", ".json").apply { delete() })
        val long = "abcdefghij".repeat(12)

        history.record(long, "b", "Scout")
        assertEquals(long, history.recent.value.first().text)

        history.record("y".repeat(600), "b", "Scout")
        assertEquals("y".repeat(500), history.recent.value.first().text)
    }

    @Test
    fun `the chip label is the first 80 characters and an ellipsis`() {
        val long = "abcdefghij".repeat(12)

        assertEquals(long.take(80) + "…", PromptHistory.label(long))
        assertEquals("short", PromptHistory.label("short"))
        assertEquals("z".repeat(80), PromptHistory.label("z".repeat(80)))
    }

    @Test
    fun `the same long prompt is one prompt, and a prompt that differs after 80 characters is another`() {
        val history = PromptHistory(File.createTempFile("prompts", ".json").apply { delete() })
        val head = "h".repeat(100)

        history.record(head + "A", "b", "Scout")
        history.record(head + "B", "b", "Scout")
        history.record(head + "A", "b", "Scout")

        assertEquals(listOf(head + "A", head + "B"), history.recent.value.map { it.text })
    }

    @Test
    fun `a history file written by the previous build still loads`() {
        val file = File.createTempFile("prompts", ".json")
        file.writeText("""[{"text":"${"o".repeat(80)}","botId":"b","botName":"Scout"},{"text":"short","botId":"b"}]""")

        val history = PromptHistory(file)

        assertEquals(listOf("o".repeat(80), "short"), history.recent.value.map { it.text })
    }

    @Test
    fun `a snapshot written by the previous build with short prompts still decodes`() {
        val old = """{"writtenAt":1,"connectionId":"c","detail":"reduced","rows":[],"prompts":[{"text":"${"o".repeat(80)}","botId":"b","botName":"Scout"}]}"""

        val read = json.decodeFromString<WidgetSnapshot>(old)

        assertEquals("o".repeat(80), read?.prompts?.single()?.text)
    }

    @Test
    fun `the same words for another bot are another prompt, and blank or slash text is not a prompt`() {
        val history = PromptHistory(File.createTempFile("prompts", ".json").apply { delete() })

        history.record("same", "a", "A")
        history.record("same", "b", "B")
        history.record("   ", "a", "A")
        history.record("/clear", "a", "A")

        assertEquals(listOf("b", "a"), history.recent.value.map { it.botId })
    }

    @Test
    fun `the prompt history survives a restart and clear removes it`() {
        val file = File.createTempFile("prompts", ".json").apply { delete() }
        PromptHistory(file).record("keep me", "b", "Scout")

        val again = PromptHistory(file)
        assertEquals(listOf("keep me"), again.recent.value.map { it.text })

        again.clear()
        assertTrue(again.recent.value.isEmpty())
        assertFalse(file.exists())
        file.parentFile?.let { assertNotNull(it) }
    }

    @Test
    fun `a feedback note runs out and the latest one of a kind is found`() {
        val context = RuntimeEnvironment.getApplication() as Application
        var now = 1_000L
        val scheduled = mutableListOf<Boolean>()
        val feedback = WidgetFeedback(context, { now }, { failed, _, _ -> scheduled += failed })
        val target = WidgetFeedback.chip("b", "Fix it")

        feedback.mark(target, WidgetFeedback.State.SENT)
        assertEquals(WidgetFeedback.State.SENT, feedback.state(target))
        assertEquals(WidgetFeedback.State.SENT, feedback.latest(WidgetFeedback.CHIP_PREFIX))

        now += WidgetFeedback.SENT_MS + 1
        assertNull(feedback.state(target))

        feedback.mark(target, WidgetFeedback.State.FAILED)
        now += WidgetFeedback.SENT_MS + 1
        assertEquals(WidgetFeedback.State.FAILED, feedback.state(target))
        now += WidgetFeedback.FAILED_MS
        assertNull(feedback.state(target))
        assertEquals(listOf(false, true), scheduled)

        feedback.mark(target, WidgetFeedback.State.FAILED)
        feedback.clear(target)
        assertNull(feedback.state(target))
    }

    private fun routine(id: String, next: Double?, enabled: Boolean = true) = Routine(
        id = id, name = id, prompt = "Go", botId = NotificationFixture.BOT_ID, runOn = "maus", enabled = enabled,
        schedule = RoutineSchedule(RoutineSchedule.Kind.DAILY, time = "09:00", weekdays = listOf(0, 1, 2, 3, 4, 5, 6)),
        durationMinutes = 30, nextRunAt = next, createdAt = 0.0, updatedAt = 0.0,
    )
}

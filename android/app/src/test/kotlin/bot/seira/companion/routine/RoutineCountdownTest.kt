package bot.seira.companion.routine

import bot.seira.companion.core.Routine
import bot.seira.companion.core.RoutineSchedule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoutineCountdownTest {
    private fun routine(
        id: String,
        schedule: RoutineSchedule = RoutineSchedule.daily("09:00", listOf(1)),
        nextRunAt: Double? = 10_000.0,
        enabled: Boolean = true,
    ) = Routine(
        id = id, name = "Routine $id", prompt = "Go", botId = "bot-1", runOn = "maus", enabled = enabled,
        schedule = schedule, durationMinutes = 30, nextRunAt = nextRunAt, createdAt = 0.0, updatedAt = 0.0,
    )

    @Test
    fun `the soonest enabled routine that has not started is the next one`() {
        val routines = listOf(
            routine("late", nextRunAt = 30_000.0),
            routine("soon", schedule = RoutineSchedule.once(20_000.0), nextRunAt = 20_000.0),
            routine("past", nextRunAt = 500.0),
        )

        assertEquals("soon", RoutineCountdown.next(routines, now = 1_000)?.id)
    }

    @Test
    fun `a routine on an interval, a disabled one and one with no next run are skipped`() {
        val routines = listOf(
            routine("every", schedule = RoutineSchedule.interval(30, 0), nextRunAt = 2_000.0),
            routine("off", enabled = false, nextRunAt = 3_000.0),
            routine("none", nextRunAt = null),
            routine("unknown", schedule = RoutineSchedule(RoutineSchedule.Kind.UNKNOWN), nextRunAt = 4_000.0),
        )

        assertNull(RoutineCountdown.next(routines, now = 1_000))
    }

    @Test
    fun `a routine that starts right now has already started`() {
        assertNull(RoutineCountdown.next(listOf(routine("now", nextRunAt = 1_000.0)), now = 1_000))
    }

    @Test
    fun `the person is told five minutes before the run`() {
        val upcoming = RoutineCountdown.Upcoming("r", "Nightly", "b", "Scout", "t", runAt = 1_000_000)

        assertEquals(700_000, upcoming.notifyAt)
    }
}

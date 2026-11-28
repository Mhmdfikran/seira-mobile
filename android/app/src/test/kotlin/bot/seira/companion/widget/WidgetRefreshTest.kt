package bot.seira.companion.widget

import androidx.glance.GlanceId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class WidgetRefreshTest {
    private class FakeId : GlanceId

    @Test
    fun `stamps rise even in the same millisecond`() {
        val a = WidgetRefresh.nextStamp(1_000)
        val b = WidgetRefresh.nextStamp(1_000)
        val c = WidgetRefresh.nextStamp(1_000)
        assertTrue(a < b && b < c)
    }

    @Test
    fun `every id gets a new stamp and then an update`() = runBlocking {
        val ids = listOf(FakeId(), FakeId())
        val log = mutableListOf<String>()
        var n = 0L
        WidgetRefresh.refreshIds(
            ids, { ++n },
            { id, stamp -> log += "write ${ids.indexOf(id)} $stamp" },
            { id -> log += "update ${ids.indexOf(id)}" },
        )
        assertEquals(listOf("write 0 1", "update 0", "write 1 2", "update 1"), log)
    }
}

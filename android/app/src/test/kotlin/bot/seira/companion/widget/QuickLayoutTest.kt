package bot.seira.companion.widget

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuickLayoutTest {
    @Test
    fun `the default 4x1 height shows one chip`() = assertEquals(1, quickLayout(95f, false).chips)

    @Test
    fun `4x2 shows three chips`() = assertEquals(3, quickLayout(180f, false).chips)

    @Test
    fun `the feedback line takes room from the chips`() {
        val layout = quickLayout(110f, true)
        assertTrue(layout.showNote)
        assertEquals(1, layout.chips)
        assertEquals(2, quickLayout(110f, false).chips)
    }

    @Test
    fun `a very low widget shows the field only`() {
        val layout = quickLayout(40f, true)
        assertEquals(0, layout.chips)
        assertFalse(layout.showNote)
    }

    @Test
    fun `never more than three chips`() = assertEquals(3, quickLayout(600f, false).chips)
}

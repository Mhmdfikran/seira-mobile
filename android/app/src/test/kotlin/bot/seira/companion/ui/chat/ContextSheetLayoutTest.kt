package bot.seira.companion.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import bot.seira.companion.ui.CompanionTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Issue #758: the meter filled the whole sheet height and drew a vertical bar. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class ContextSheetLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(
        effectContext = object : MotionDurationScale { override val scaleFactor = 0f },
    )

    private fun show(percent: Int, darkTheme: Boolean) {
        compose.setContent {
            CompanionTheme(darkTheme = darkTheme) {
                ContextSheet(
                    meter = ContextMeter(percent, percent * 2_000L, 200_000L),
                    phase = CompactPhase.IDLE,
                    canCompact = true,
                    onCompact = {},
                    onDismiss = {},
                )
            }
        }
        compose.waitForIdle()
    }

    private fun assertThinBar() {
        val track = compose.onNodeWithTag(CONTEXT_METER_TAG, useUnmergedTree = true).getBoundsInRoot()
        val fill = compose.onNodeWithTag(CONTEXT_METER_FILL_TAG, useUnmergedTree = true).getBoundsInRoot()

        assertEquals(10f, track.height.value, 0.5f)
        assertEquals(10f, fill.height.value, 0.5f)
        assertTrue(track.width > track.height * 10, "track is ${track.width} wide")
        assertEquals(track.top.value, fill.top.value, 0.5f)
    }

    @Test
    fun `the meter is a thin horizontal bar in light mode`() {
        show(percent = 4, darkTheme = false)
        assertThinBar()
    }

    @Test
    fun `the meter is a thin horizontal bar in dark mode`() {
        show(percent = 4, darkTheme = true)
        assertThinBar()
    }

    @Test
    fun `the fill width follows the percent`() {
        show(percent = 42, darkTheme = false)
        val track = compose.onNodeWithTag(CONTEXT_METER_TAG, useUnmergedTree = true).getBoundsInRoot()
        val fill = compose.onNodeWithTag(CONTEXT_METER_FILL_TAG, useUnmergedTree = true).getBoundsInRoot()

        val share = fill.width.value / track.width.value
        assertTrue(abs(share - 0.42f) < 0.02f, "fill share is $share")
        assertEquals(10f, fill.height.value, 0.5f)
    }
}

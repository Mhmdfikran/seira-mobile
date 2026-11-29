package bot.seira.companion.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import bot.seira.companion.ui.theme.SeiraIcons
import androidx.compose.ui.graphics.Color
import bot.seira.companion.ui.chat.composer.heatAt
import bot.seira.companion.ui.theme.SeiraSwitch
import bot.seira.companion.ui.theme.SwitchGeometry
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SwitchRowTest {
    @get:Rule val compose = createComposeRule()

    private val isSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

    @Test
    fun `a row with an icon is one switch and a tap toggles it`() {
        var toggles = 0
        compose.setContent {
            var on by remember { mutableStateOf(false) }
            SwitchRow(
                title = "Needs your OK",
                subtitle = "When a bot waits",
                icon = SeiraIcons.Bell,
                checked = on,
                onToggle = {
                    toggles += 1
                    on = !on
                },
            )
        }
        compose.onNode(isSwitch).assertIsOff()
        compose.onNode(isSwitch).performClick()
        compose.waitForIdle()
        assertEquals(1, toggles)
        compose.onNode(isSwitch).assertIsOn()
    }

    @Test
    fun `a row without an icon keeps the same switch semantics`() {
        compose.setContent { SwitchRow(title = "Always on", subtitle = null, icon = null, checked = true, onToggle = {}) }
        compose.onNode(isSwitch).assertIsOn()
        compose.onNode(isSwitch).assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
    }

    @Test
    fun `a standalone switch reports the new value on a tap`() {
        val values = mutableListOf<Boolean>()
        compose.setContent {
            SeiraSwitch(checked = false, onCheckedChange = { values += it }, contentDescription = "Sound")
        }
        compose.onNode(isSwitch).performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), values)
    }

    @Test
    fun `the live icon picks its effect from the icon`() {
        assertEquals(LiveIconKind.BELL, LiveRowIconRules.kindOf(SeiraIcons.Bell))
        assertEquals(LiveIconKind.CHECK, LiveRowIconRules.kindOf(SeiraIcons.Check))
        assertEquals(LiveIconKind.WARNING, LiveRowIconRules.kindOf(SeiraIcons.Warning))
        assertEquals(LiveIconKind.OTHER, LiveRowIconRules.kindOf(SeiraIcons.Moon))
    }

    @Test
    fun `the bell swings through its keyframes and the beats return to one`() {
        assertEquals(0f, LiveRowIconRules.bellAngle(0f), 0.0001f)
        assertEquals(0f, LiveRowIconRules.bellAngle(1f), 0.0001f)
        for (step in 0..100) {
            assertTrue(abs(LiveRowIconRules.bellAngle(step / 100f)) <= LiveRowIconRules.BELL_PEAK)
        }
        assertEquals(1f, LiveRowIconRules.pulse(0f, 0.14f), 0.0001f)
        assertEquals(1f, LiveRowIconRules.pulse(1f, 0.14f), 0.0001f)
        assertTrue((0..100).maxOf { LiveRowIconRules.pulse(it / 100f, 0.14f) } > 1.13f)
    }

    @Test
    fun `the notification rows use a bell, a check mark and a warning sign`() {
        assertEquals(SeiraIcons.Bell, NotificationChannelRow.APPROVAL.icon)
        assertEquals(SeiraIcons.Check, NotificationChannelRow.DONE.icon)
        assertEquals(SeiraIcons.Warning, NotificationChannelRow.ROUTINE.icon)
    }

    @Test
    fun `the knob squashes by the overshoot and is round at rest`() {
        assertEquals(28f, SwitchGeometry.knobWidth(0f, 0f, 0f), 0.0001f)
        assertEquals(1f, SwitchGeometry.knobScaleY(0f, 0f), 0.0001f)
        assertEquals(36f, SwitchGeometry.knobWidth(1f, 0f, 0f), 0.0001f)
        assertEquals(26f, SwitchGeometry.knobWidth(0f, 0f, 0.05f), 0.0001f)
        assertEquals(1.04f, SwitchGeometry.knobScaleY(0f, 0.05f), 0.0001f)
        assertEquals(22f, SwitchGeometry.knobWidth(0f, 0f, 0.5f), 0.0001f)
        assertEquals(0.92f, SwitchGeometry.knobScaleY(8f, 0f), 0.0001f)
        assertEquals(8f, SwitchGeometry.stretchOf(100f), 0.0001f)
    }

    @Test
    fun `the check mark starts at 45 percent and is whole at 95 percent`() {
        assertEquals(0f, SwitchGeometry.checkProgress(0.45f), 0.0001f)
        assertEquals(0.5f, SwitchGeometry.checkProgress(0.7f), 0.0001f)
        assertEquals(1f, SwitchGeometry.checkProgress(0.95f), 0.0001f)
    }

    @Test
    fun `the heat of the ladder mixes linearly between steps`() {
        val steps = listOf(Color.Black, Color.White, Color.Red, Color.Blue)
        assertEquals(Color.Black, heatAt(0f, steps))
        assertEquals(Color.White, heatAt(1f, steps))
        assertEquals(Color.Blue, heatAt(3f, steps))
        val mid = heatAt(0.5f, steps)
        assertTrue(mid.red > 0.2f && mid.red < 0.8f && kotlin.math.abs(mid.red - mid.green) < 0.01f && kotlin.math.abs(mid.green - mid.blue) < 0.01f)
    }
}

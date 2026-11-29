package bot.seira.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import bot.seira.companion.core.ApprovalMode
import bot.seira.companion.ui.chat.composer.ApprovalLadder
import bot.seira.companion.ui.settings.GroupCard
import bot.seira.companion.ui.settings.GroupNote
import bot.seira.companion.ui.settings.GroupTitle
import bot.seira.companion.ui.settings.RowDivider
import bot.seira.companion.ui.theme.LocalThemeReveal
import bot.seira.companion.ui.theme.Seira
import bot.seira.companion.ui.theme.SeiraIcons
import bot.seira.companion.ui.theme.SeiraSwitch
import bot.seira.companion.ui.theme.ThemeMode
import bot.seira.companion.ui.theme.ThemeRevealState
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ControlsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun lightSettingsControlsAreWritten() {
        assertTrue(compose.captureDesign("controls-settings", ThemeMode.LIGHT) { SettingsControls(ThemeMode.LIGHT) }.length() > 0)
    }

    @Test
    fun darkSettingsControlsAreWritten() {
        assertTrue(compose.captureDesign("controls-settings", ThemeMode.DARK) { SettingsControls(ThemeMode.DARK) }.length() > 0)
    }

    @Test
    fun lightSwitchesAreWritten() {
        assertTrue(compose.captureDesign("controls-switches", ThemeMode.LIGHT) { Switches() }.length() > 0)
    }

    @Test
    fun darkSwitchesAreWritten() {
        assertTrue(compose.captureDesign("controls-switches", ThemeMode.DARK) { Switches() }.length() > 0)
    }

    @Test
    fun lightApprovalLadderIsWritten() {
        assertTrue(compose.captureDesign("controls-approval", ThemeMode.LIGHT) { Approval() }.length() > 0)
    }

    @Test
    fun darkApprovalLadderIsWritten() {
        assertTrue(compose.captureDesign("controls-approval", ThemeMode.DARK) { Approval() }.length() > 0)
    }

    @Composable
    private fun SettingsControls(mode: ThemeMode) {
        CompositionLocalProvider(LocalThemeReveal provides ThemeRevealState()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                GroupTitle("Appearance")
                GroupCard { ThemeEclipsePicker(selected = mode, onSelect = {}) }
                GroupNote("Auto follows your phone setting.")
                GroupTitle("Notifications")
                GroupCard {
                    NotificationChannelRow.entries.forEachIndexed { index, row ->
                        if (index > 0) RowDivider()
                        SwitchRow(
                            title = notificationTitle(row),
                            subtitle = notificationBody(row),
                            icon = row.icon,
                            checked = true,
                            onToggle = {},
                        )
                    }
                    RowDivider()
                    SwitchRow(title = "Keep connected", subtitle = "Stay reachable in the background", icon = null, checked = false, onToggle = {})
                }
            }
        }
    }

    @Composable
    private fun Switches() {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            GroupTitle("Everything off")
            GroupCard {
                NotificationChannelRow.entries.forEachIndexed { index, row ->
                    if (index > 0) RowDivider()
                    SwitchRow(
                        title = notificationTitle(row),
                        subtitle = notificationBody(row),
                        icon = row.icon,
                        checked = false,
                        onToggle = {},
                    )
                }
            }
            GroupTitle("Standalone")
            GroupCard {
                SwitchRow(title = "Speak replies", subtitle = "Read each answer out loud", icon = null, checked = true, onToggle = {})
                RowDivider()
                SwitchRow(title = "Read replies to typed messages", subtitle = null, icon = null, checked = false, onToggle = {})
                RowDivider()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SeiraSwitch(checked = true, onCheckedChange = {}, contentDescription = "On")
                    SeiraSwitch(checked = false, onCheckedChange = {}, contentDescription = "Off")
                    SeiraSwitch(checked = true, onCheckedChange = {}, contentDescription = "Accent on", accent = true)
                    SeiraSwitch(checked = true, onCheckedChange = null, contentDescription = "Disabled", enabled = false)
                }
            }
        }
    }

    @Composable
    private fun Approval() {
        Column(
            Modifier
                .padding(16.dp)
                .background(Seira.colors.sheet, RoundedCornerShape(28.dp))
                .padding(vertical = 18.dp),
        ) {
            ApprovalLadder(shown = ApprovalMode.AUTO, enabled = true, onRequest = {})
        }
    }

    private fun notificationTitle(row: NotificationChannelRow): String = when (row) {
        NotificationChannelRow.APPROVAL -> "Needs your OK"
        NotificationChannelRow.DONE -> "Task finished"
        NotificationChannelRow.ROUTINE -> "Routine problems"
    }

    private fun notificationBody(row: NotificationChannelRow): String = when (row) {
        NotificationChannelRow.APPROVAL -> "When a bot waits for your answer"
        NotificationChannelRow.DONE -> "When a bot is done with a job"
        NotificationChannelRow.ROUTINE -> "When a scheduled job fails"
    }
}

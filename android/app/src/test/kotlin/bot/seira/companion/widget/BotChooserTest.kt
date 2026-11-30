package bot.seira.companion.widget

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import bot.seira.companion.R
import bot.seira.companion.ui.CompanionTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BotChooserTest {
    @get:Rule
    val rule = createComposeRule()

    private fun s(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test
    fun `while it waits it shows no pair text`() {
        rule.setContent { CompanionTheme { BotChooser(true, emptyList(), {}, {}, Modifier) } }
        rule.onNodeWithText(s(R.string.widget_open_to_pair)).assertDoesNotExist()
    }

    @Test
    fun `without a paired computer it offers Open Seira`() {
        var opened = 0
        rule.setContent { CompanionTheme { BotChooser(false, emptyList(), {}, { opened++ }, Modifier) } }
        rule.onNodeWithText(s(R.string.widget_open_to_pair)).assertExists()
        rule.onNodeWithText(s(R.string.widget_bot_config_open_app)).performClick()
        assertEquals(1, opened)
    }
}

package bot.seira.companion.onboarding

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import bot.seira.companion.ui.CompanionTheme
import bot.seira.companion.ui.OnboardingCopy
import bot.seira.companion.ui.captureDesign
import bot.seira.companion.ui.onboarding.INTRO_PAGER_TAG
import bot.seira.companion.ui.onboarding.IntroScreen
import bot.seira.companion.ui.onboarding.introTitleParts
import bot.seira.companion.ui.theme.ThemeMode
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IntroScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val answers = mutableListOf<String>()

    private fun show() = compose.setContent {
        CompanionTheme(mode = ThemeMode.DARK, darkTheme = true) { Intro() }
    }

    @Composable
    private fun Intro() = IntroScreen(onConnect = { answers += "connect" }, onSkip = { answers += "skip" })

    private fun next() {
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
    }

    private fun skip() {
        compose.onNodeWithText(OnboardingCopy.WELCOME_SKIP).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `Continue walks the story and ends at the two answers`() {
        show()
        compose.onNodeWithText(OnboardingCopy.WELCOME_TITLE).assertIsDisplayed()
        next()
        compose.onNodeWithText("Bots that work on a real computer.").assertIsDisplayed()
        next()
        compose.onNodeWithText("You answer when a bot asks.").assertIsDisplayed()
        next()
        compose.onNodeWithText("Routines that run while you’re away.").assertIsDisplayed()
        next()
        compose.onNodeWithText("Meet your AI team.").assertIsDisplayed()
        compose.onNodeWithText("Continue").assertDoesNotExist()
        compose.onNodeWithText(OnboardingCopy.WELCOME_SKIP).assertDoesNotExist()
        assertEquals(emptyList(), answers)
        compose.onNodeWithText(OnboardingCopy.WELCOME_CONNECT).performClick()
        assertEquals(listOf("connect"), answers)
    }

    @Test
    fun `Skip goes to the two answers, and Not now is one of them`() {
        show()
        skip()
        assertEquals(emptyList(), answers)
        compose.onNodeWithText(OnboardingCopy.NOT_NOW).performClick()
        assertEquals(listOf("skip"), answers)
    }

    @Test
    fun `a swipe turns the page both ways`() {
        show()
        compose.onNodeWithTag(INTRO_PAGER_TAG).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithText("Bots that work on a real computer.").assertIsDisplayed()
        compose.onNodeWithTag(INTRO_PAGER_TAG).performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithText(OnboardingCopy.WELCOME_TITLE).assertIsDisplayed()
    }

    @Test
    fun `system back goes one page back`() {
        show()
        next()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText(OnboardingCopy.WELCOME_TITLE).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-xhdpi", fontScale = 1.5f)
    fun `a small screen with large text keeps the answers reachable`() {
        show()
        skip()
        compose.onNodeWithText(OnboardingCopy.WELCOME_CONNECT).assertIsDisplayed()
        compose.onNodeWithText(OnboardingCopy.NOT_NOW).assertIsDisplayed()
    }

    @Test
    fun `a title splits into a strong and a quiet part`() {
        assertEquals("Meet your" to "AI team.", introTitleParts("Meet your|AI team."))
        assertEquals("Alone" to "", introTitleParts("Alone"))
    }

    @Test
    @Config(qualifiers = "ja")
    fun `Japanese titles have no space between the parts`() {
        show()
        compose.onNodeWithText("AI チーム全員が、ひとつのチャットに。").assertIsDisplayed()
    }

    @Test fun page1() = capture("intro-1", 0)

    @Test fun page2() = capture("intro-2", 1)

    @Test fun page3() = capture("intro-3", 2)

    @Test fun page4() = capture("intro-4", 3)

    @Test fun page5() = capture("intro-5", 4)

    @Test fun page1Light() = capture("intro-1", 0, ThemeMode.LIGHT)

    @Test fun page3Light() = capture("intro-3", 2, ThemeMode.LIGHT)

    private fun capture(name: String, pages: Int, mode: ThemeMode = ThemeMode.DARK) {
        compose.captureDesign(name, mode, beforeCapture = { repeat(pages) { next() } }) { Intro() }
    }
}

package bot.seira.companion

import androidx.activity.ComponentActivity
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.test.StandardTestDispatcher

/**
 * A compose rule whose effects resume on the main thread.
 *
 * Compose UI test 1.9.4 resumes effects on an unconfined dispatcher by default.
 * An effect that awaits a network reply then resumes on the HTTP client's
 * thread, and its state writes race the main thread's reads of derived state,
 * so the screen can stay stale. A [StandardTestDispatcher] resumes effects on
 * the main thread, as the app does.
 *
 * [reducedMotion] sets the animation scale to zero, so a screen with spinners
 * or looping animations can reach idle.
 */
@OptIn(ExperimentalTestApi::class)
fun activityComposeRule(
    reducedMotion: Boolean = false,
): AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity> =
    createAndroidComposeRule<ComponentActivity>(effectContext = mainThreadEffects(reducedMotion))

/** As [activityComposeRule], for a test that does not need the activity. */
@OptIn(ExperimentalTestApi::class)
fun composeRule(reducedMotion: Boolean = false): ComposeContentTestRule =
    createComposeRule(effectContext = mainThreadEffects(reducedMotion))

private fun mainThreadEffects(reducedMotion: Boolean): CoroutineContext =
    StandardTestDispatcher() + if (reducedMotion) NoMotion else EmptyCoroutineContext

private object NoMotion : MotionDurationScale {
    override val scaleFactor = 0f
}

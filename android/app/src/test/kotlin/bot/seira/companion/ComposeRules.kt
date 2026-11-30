package bot.seira.companion

import androidx.activity.ComponentActivity
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.IdlingResource
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler

/**
 * A compose rule whose effects resume on the main thread.
 *
 * Compose UI test 1.9.4 resumes effects on an unconfined dispatcher by default.
 * An effect that awaits a network reply then resumes on the HTTP client's
 * thread, and its state writes race the main thread's reads of derived state,
 * so the screen can stay stale. A [StandardTestDispatcher] resumes effects on
 * the main thread, as the app does.
 *
 * The rule's idle check does not run work that waits on that dispatcher, so a
 * launched effect or a semantics scroll would wait forever. The rule therefore
 * runs that work each time it checks for idle.
 *
 * [reducedMotion] sets the animation scale to zero, so a screen with spinners
 * or looping animations can reach idle.
 */
@OptIn(ExperimentalTestApi::class)
fun activityComposeRule(
    reducedMotion: Boolean = false,
): AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity> {
    val scheduler = TestCoroutineScheduler()
    return createAndroidComposeRule<ComponentActivity>(effectContext = mainThreadEffects(scheduler, reducedMotion))
        .apply { registerIdlingResource(RunsQueuedEffects(scheduler)) }
}

/** As [activityComposeRule], for a test that does not need the activity. */
@OptIn(ExperimentalTestApi::class)
fun composeRule(reducedMotion: Boolean = false): ComposeContentTestRule {
    val scheduler = TestCoroutineScheduler()
    return createComposeRule(effectContext = mainThreadEffects(scheduler, reducedMotion))
        .apply { registerIdlingResource(RunsQueuedEffects(scheduler)) }
}

private fun mainThreadEffects(scheduler: TestCoroutineScheduler, reducedMotion: Boolean): CoroutineContext =
    StandardTestDispatcher(scheduler) + if (reducedMotion) NoMotion else EmptyCoroutineContext

private class RunsQueuedEffects(private val scheduler: TestCoroutineScheduler) : IdlingResource {
    override val isIdleNow: Boolean
        get() {
            scheduler.runCurrent()
            return true
        }
}

private object NoMotion : MotionDurationScale {
    override val scaleFactor = 0f
}

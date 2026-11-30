package bot.seira.companion

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.robolectric.Shadows.shadowOf

/**
 * Wall-clock limits for test waits on real threads, I/O and composition.
 *
 * A shared CI runner can stall the JVM for seconds. A wait returns as soon as
 * its condition holds, so a long limit costs a passing test nothing. It only
 * bounds how long a hung test runs.
 */
object TestWaits {
    /** Limit for a condition that must become true. */
    const val ASYNC_MS = 60_000L

    /** Window for a check that something does not happen. */
    const val QUIET_MS = 1_000L
}

/**
 * Waits until [condition] holds, for at most [timeoutMillis].
 *
 * Robolectric keeps the main looper paused. Work posted to the main thread,
 * such as a coroutine that resumes there after a network reply, runs only when
 * the looper is idled. [ComposeTestRule.waitUntil] idles it only through a node
 * read, so this wait idles it before each check.
 */
fun ComposeTestRule.waitFor(timeoutMillis: Long = TestWaits.ASYNC_MS, condition: () -> Boolean) {
    waitUntil(timeoutMillis) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }
}

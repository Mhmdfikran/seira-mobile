package bot.seira.companion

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

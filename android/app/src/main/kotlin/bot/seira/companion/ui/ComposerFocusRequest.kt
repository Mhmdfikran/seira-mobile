package bot.seira.companion.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A tap on Next task asks the open chat to put the cursor in its message field.
 * The request expires so a later chat never opens with the keyboard up.
 */
object ComposerFocusRequest {
    private const val LIFETIME_MS = 5_000L
    private val requested = MutableStateFlow(0L)

    val requests: StateFlow<Long> = requested

    fun request(now: Long = System.currentTimeMillis()) {
        requested.value = now
    }

    /** True once for a request that is still fresh. */
    fun take(request: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (request == 0L || requested.value != request) return false
        requested.value = 0L
        return now - request <= LIFETIME_MS
    }
}

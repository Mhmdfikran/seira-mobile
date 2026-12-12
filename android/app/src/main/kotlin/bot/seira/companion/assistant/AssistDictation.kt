package bot.seira.companion.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The assistant gesture asks one chat to start dictation. The request stays in the memory of this process, names its
 * chat, and expires, so no other chat and no later visit turns the microphone on.
 */
internal object AssistDictation {
    data class Request(val threadId: String, val at: Long)

    private const val LIFETIME_MS = 15_000L
    private val _requests = MutableStateFlow<Request?>(null)
    val requests: StateFlow<Request?> = _requests.asStateFlow()

    fun request(threadId: String, now: Long = System.currentTimeMillis()) {
        _requests.value = Request(threadId, now)
    }

    /** True once, for the chat that the request names, while the request is fresh. */
    fun take(threadId: String, now: Long = System.currentTimeMillis()): Boolean {
        val request = _requests.value?.takeIf { it.threadId == threadId } ?: return false
        return _requests.compareAndSet(request, null) && now - request.at <= LIFETIME_MS
    }
}

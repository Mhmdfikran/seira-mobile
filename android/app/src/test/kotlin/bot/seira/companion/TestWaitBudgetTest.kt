package bot.seira.companion

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestWaitBudgetTest {
    @Test
    fun `no test wait uses a literal time limit`() {
        val roots = listOf(File("src/test/kotlin"), File("../core/src/test/kotlin"))
        roots.forEach { assertTrue(it.isDirectory, "missing test sources: ${it.path}") }
        val offenders = roots
            .flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .filter { it.name != "TestWaitBudgetTest.kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (hasLiteralLimit(line)) "${file.path}:${index + 1}: ${line.trim()}" else null
                }
            }
        assertEquals(
            emptyList(),
            offenders,
            "Use TestWaits.ASYNC_MS, or TestWaits.QUIET_MS for a check that nothing happens, " +
                "instead of a literal wait limit.",
        )
    }

    @Test
    fun `the scan catches each literal form and passes the shared limits`() {
        listOf(
            "compose.waitUntil(5_000) { done }",
            "compose.waitUntilAtLeastOneExists(5000)",
            "assertTrue(latch.await(5, TimeUnit.SECONDS))",
            "requests.poll(5, TimeUnit.SECONDS)",
            "server.takeRequest(5, TimeUnit.SECONDS)",
            "thread.join(5_000)",
            "withTimeout(2_000) { job.join() }",
            "withTimeoutOrNull(500) { flow.first() }",
            "val deadline = System.currentTimeMillis() + 10_000",
            "val deadline = System.nanoTime() + 10_000_000_000L",
            "eventually(timeoutMillis = 2_000) { ready }",
        ).forEach { assertTrue(hasLiteralLimit(it), "scan missed: $it") }
        listOf(
            "compose.waitUntil(TestWaits.ASYNC_MS) { done }",
            "compose.waitUntil(TestWaits.QUIET_MS) { fetched }",
            "assertTrue(latch.await(TestWaits.ASYNC_MS, TimeUnit.MILLISECONDS))",
            "withTimeout(TestWaits.ASYNC_MS) { job.join() }",
            "job.join()",
            "timeoutMinutes = 45,",
        ).forEach { assertTrue(!hasLiteralLimit(it), "scan flagged: $it") }
    }

    private fun hasLiteralLimit(line: String): Boolean = LITERAL_LIMITS.any { it.containsMatchIn(line) }

    private companion object {
        val LITERAL_LIMITS = listOf(
            Regex("""waitUntil[A-Za-z]*\(\s*[0-9]"""),
            Regex("""\.(poll|await|takeRequest|join)\(\s*[0-9]"""),
            Regex("""withTimeout(OrNull)?\(\s*[0-9]"""),
            Regex("""(currentTimeMillis|nanoTime)\(\)\s*\+\s*[0-9]"""),
            Regex("""\btimeoutMillis\s*=\s*[0-9]"""),
        )
    }
}

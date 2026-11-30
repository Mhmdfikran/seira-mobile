package bot.seira.companion

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestWaitBudgetTest {
    @Test
    fun `no test wait uses a literal time limit`() {
        val offenders = testSources()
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
    fun `every compose wait runs main-thread work between checks`() {
        val offenders = testSources()
            .filter { it.name != "TestWaitBudgetTest.kt" && it.name != "TestWaits.kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (DIRECT_WAIT.containsMatchIn(line)) "${file.path}:${index + 1}: ${line.trim()}" else null
                }
            }
        assertEquals(
            emptyList(),
            offenders,
            "Use compose.waitFor, which idles the main looper before each check, instead of waitUntil.",
        )
    }

    @Test
    fun `every compose rule resumes effects on the main thread`() {
        val offenders = testSources()
            .filter { it.name != "TestWaitBudgetTest.kt" && it.name != "ComposeRules.kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    if (DIRECT_RULE.containsMatchIn(line)) "${file.path}:${index + 1}: ${line.trim()}" else null
                }
            }
        assertEquals(
            emptyList(),
            offenders,
            "Use activityComposeRule() or composeRule(), which resume effects on the main thread, " +
                "instead of a rule from the Compose test library.",
        )
    }

    @Test
    fun `the scan catches each literal form and passes the shared limits`() {
        listOf(
            "compose.waitUntil(5_000) { done }",
            "compose.waitFor(5_000) { done }",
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
            "compose.waitFor { done }",
            "compose.waitFor(TestWaits.QUIET_MS) { fetched }",
            "assertTrue(latch.await(TestWaits.ASYNC_MS, TimeUnit.MILLISECONDS))",
            "withTimeout(TestWaits.ASYNC_MS) { job.join() }",
            "job.join()",
            "timeoutMinutes = 45,",
        ).forEach { assertTrue(!hasLiteralLimit(it), "scan flagged: $it") }
    }

    @Test
    fun `the direct-wait scan flags waitUntil and passes waitFor`() {
        assertTrue(DIRECT_WAIT.containsMatchIn("compose.waitUntil(TestWaits.ASYNC_MS) { done }"))
        assertTrue(DIRECT_WAIT.containsMatchIn("waitUntil(TestWaits.ASYNC_MS) { done }"))
        assertTrue(!DIRECT_WAIT.containsMatchIn("compose.waitFor { done }"))
        assertTrue(!DIRECT_WAIT.containsMatchIn("compose.waitUntilAtLeastOneExists(matcher, TestWaits.ASYNC_MS)"))
    }

    @Test
    fun `the rule scan flags library rules and passes the shared rules`() {
        listOf(
            "val compose = createAndroidComposeRule<ComponentActivity>()",
            "@get:Rule val compose = createComposeRule()",
            "val compose = createEmptyComposeRule()",
            "fun t() = runComposeUiTest { }",
            "fun t() = runAndroidComposeUiTest<ComponentActivity> { }",
        ).forEach { assertTrue(DIRECT_RULE.containsMatchIn(it), "scan missed: $it") }
        listOf(
            "val compose = activityComposeRule()",
            "@get:Rule val compose = composeRule(reducedMotion = true)",
        ).forEach { assertTrue(!DIRECT_RULE.containsMatchIn(it), "scan flagged: $it") }
    }

    private fun testSources(): List<File> {
        val roots = listOf(File("src/test/kotlin"), File("../core/src/test/kotlin"))
        roots.forEach { assertTrue(it.isDirectory, "missing test sources: ${it.path}") }
        return roots.flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    }

    private fun hasLiteralLimit(line: String): Boolean = LITERAL_LIMITS.any { it.containsMatchIn(line) }

    private companion object {
        val DIRECT_WAIT = Regex("""\bwaitUntil\(""")
        val DIRECT_RULE = Regex("""\b(create(Android|Empty)?ComposeRule|run(Android|Empty)?ComposeUiTest)\b""")
        val LITERAL_LIMITS = listOf(
            Regex("""waitUntil[A-Za-z]*\(\s*[0-9]"""),
            Regex("""\bwaitFor\(\s*[0-9]"""),
            Regex("""\.(poll|await|takeRequest|join)\(\s*[0-9]"""),
            Regex("""withTimeout(OrNull)?\(\s*[0-9]"""),
            Regex("""(currentTimeMillis|nanoTime)\(\)\s*\+\s*[0-9]"""),
            Regex("""\btimeoutMillis\s*=\s*[0-9]"""),
        )
    }
}

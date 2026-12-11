package bot.seira.companion.core

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

class BackupModelsTest {
    private lateinit var server: MockWebServer
    private lateinit var client: CompanionClient

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = CompanionClient(requireNotNull(Connection.parse(server.url("/").toString())), "paired-token")
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
    }

    private fun bot(fallback: String = "", keepWarm: String = "") = """{"id":"b1","threadId":"t1","name":"Scout","title":"",
        "description":"","notifications":true,"color":"#000000","unread":false,"createdAt":1.0,
        "modelSelection":{"instanceId":"claude","model":"opus"}$fallback$keepWarm}"""

    private fun decodeBot(json: String) = CompanionJson.decodeFromString<Bot>(json)

    private fun instance(id: String, driver: String, default: String, options: String, authenticated: Boolean = true, access: String? = null) =
        CompanionJson.decodeFromString<Instance>(
            """{"instanceId":"$id","driverKind":"$driver","displayName":"$id","snapshot":{"state":"available","authenticated":$authenticated},
            "models":{"default":"$default","options":[$options]}${access?.let { ",\"access\":\"$it\"" } ?: ""}}""",
        )

    private val claude = instance("claude", "claudeAgent", "opus", """{"id":"opus","label":"Opus"},{"id":"sonnet","label":"Sonnet"}""")
    private val claude2 = instance("claude2", "claudeAgent", "opus", """{"id":"opus","label":"Opus"}""")
    private val codex = instance(
        "codex", "codex", "gpt",
        """{"id":"gpt","label":"GPT"},{"id":"blocked","label":"B","orgBlocked":true},{"id":"old","label":"O","needsCliUpdate":true}""",
    )
    private val signedOut = instance("grok", "grokAgent", "g", """{"id":"g","label":"G"},{"id":"mine","label":"Mine","custom":true}""", authenticated = false)

    @Test
    fun aNewBackupNeverRepeatsTheMainModelOrAnotherBackup() {
        val plain = decodeBot(bot())
        assertEquals(listOf(BackupModel("claude", "sonnet")), BackupModels.add(plain, "claude", listOf(claude, codex)))
        val full = decodeBot(bot(""","fallback":[{"instanceId":"claude","model":"sonnet"}]"""))
        assertEquals(listOf("codex"), BackupModels.available(full, listOf(claude, codex)).map { it.instanceId })
        assertNull(BackupModels.add(full, "claude", listOf(claude, codex)))
    }

    @Test
    fun onlyOfferedModelsAreChoices() {
        assertEquals(listOf("gpt"), BackupModels.offered(codex).map { it.id })
        assertEquals(listOf("mine"), BackupModels.offered(signedOut).map { it.id })
        val stale = decodeBot(bot(""","fallback":[{"instanceId":"codex","model":"gone"}]"""))
        assertEquals(listOf("gone", "gpt"), BackupModels.modelsFor(stale, 0, listOf(codex)).map { it.id })
    }

    @Test
    fun atMostFiveBackups() {
        val five = (1..5).joinToString(",") { """{"instanceId":"codex","model":"m$it"}""" }
        assertNull(BackupModels.add(decodeBot(bot(""","fallback":[$five]""")), "claude", listOf(claude, codex)))
    }

    @Test
    fun notesFollowDesktop() {
        assertEquals(BackupModels.Note.SAME_ACCOUNT, BackupModels.note(claude, claude))
        assertEquals(BackupModels.Note.OTHER_SIGN_IN, BackupModels.note(claude, claude2))
        assertNull(BackupModels.note(claude, claude2.copy(access = "api")))
        assertNull(BackupModels.note(claude, codex))
    }

    @Test
    fun savesTheChainAndTheKeepWarmChoice() = runBlocking {
        val answer = MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
            .setBody("""{"bot":${bot(""","fallback":[{"instanceId":"codex","model":"gpt"}]""", ""","cacheKeepWarm":true""")}}""")
        server.enqueue(answer)
        server.enqueue(answer)

        val saved = client.setBackupModels("b1", listOf(BackupModel("codex", "gpt")))
        client.setCacheKeepWarm("b1", null)

        val first = server.takeRequest()
        assertEquals("PATCH", first.method)
        assertEquals("/api/bots/b1", first.path)
        assertEquals("""{"fallback":[{"instanceId":"codex","model":"gpt"}]}""", first.body.readUtf8())
        assertEquals("""{"cacheKeepWarm":null}""", server.takeRequest().body.readUtf8())
        assertEquals(listOf(BackupModel("codex", "gpt")), saved.fallback)
        assertEquals(true, saved.cacheKeepWarm)
    }
}

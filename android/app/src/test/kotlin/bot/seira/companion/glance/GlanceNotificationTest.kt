package bot.seira.companion.glance

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import bot.seira.companion.core.GlanceActivity
import bot.seira.companion.core.GlanceAsk
import bot.seira.companion.core.GlanceAskKind
import bot.seira.companion.core.GlanceBot
import bot.seira.companion.core.GlanceBudget
import bot.seira.companion.core.GlanceEntry
import bot.seira.companion.core.GlanceFailure
import bot.seira.companion.core.GlanceSteps
import bot.seira.companion.core.GlanceState
import bot.seira.companion.notifications.LocalNotificationPoster
import bot.seira.companion.notifications.NotificationIntents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlanceNotificationTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val budget = GlanceBudget(lineChars = 30, lines = 6)

    @Test
    fun `a working bot shows its avatar, name and own line in the Glance channel`() {
        val avatar = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val notification = build(entry(GlanceState.WORKING, line = "Checking the login form"), avatar = avatar)

        assertEquals("Nara is working", title(notification))
        assertEquals("Checking the login form", text(notification))
        assertEquals("glance", notification.channelId)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertNotNull(notification.getLargeIcon())
        assertEquals(Notification.CATEGORY_PROGRESS, notification.category)
        assertEquals(listOf("Stop", "Open chat"), actionTitles(notification))
    }

    @Test
    fun `a working bot without a line shows the word Working`() {
        assertEquals("Working", text(build(entry(GlanceState.WORKING))))
    }

    @Test
    fun `every state has its own word`() {
        assertEquals("Needs you", text(build(entry(GlanceState.NEEDS))))
        assertEquals("Which branch?", text(build(entry(GlanceState.QUESTION, ask = ask(GlanceAskKind.QUESTION, "").copy(title = "Which branch?")))))
        assertEquals("Has a question", text(build(entry(GlanceState.QUESTION, ask = ask(GlanceAskKind.QUESTION, "").copy(title = "")))))
        assertEquals("Something went wrong. Open the chat to see what happened.", text(build(entry(GlanceState.FAILED))))
        assertEquals("Finished.", text(build(entry(GlanceState.DONE))))
        assertEquals(Notification.CATEGORY_STATUS, build(entry(GlanceState.DONE)).category)
    }

    @Test
    fun `an approval whose detail fits shows Deny, Allow once and Open chat`() {
        val notification = build(entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.APPROVAL, "npm test -- --filter login")))

        assertEquals(listOf("Deny", "Allow once", "Open chat"), actionTitles(notification))
        assertEquals("Approval needed\nnpm test -- --filter login", bigText(notification))
    }

    @Test
    fun `an approval without a detail shows Deny and Open chat`() {
        val notification = build(entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.APPROVAL, "")))

        assertEquals(listOf("Deny", "Open chat"), actionTitles(notification))
        assertEquals("Approval needed", bigText(notification))
    }

    @Test
    fun `an approval whose detail does not fit whole shows Deny and Open chat and no detail`() {
        val detail = "rm " + "x".repeat(300)
        val notification = build(entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.APPROVAL, detail)))

        assertEquals(listOf("Deny", "Open chat"), actionTitles(notification))
        assertFalse(bigText(notification).contains("xxx"))
    }

    @Test
    fun `a text that passes the char budget but lays out in more than six lines gets no Allow once`() {
        val ask = ask(GlanceAskKind.APPROVAL, (1..7).joinToString("\n") { "line$it" })
        val wide = GlanceBudget(lineChars = 1000, lines = 100)

        assertTrue(ask.canAllow(wide))
        assertFalse(GlanceNotification.canAllow(context, ask, wide, widthPx = 2000))
        assertTrue(GlanceNotification.canAllow(context, ask(GlanceAskKind.APPROVAL, "npm test"), wide, widthPx = 2000))
    }

    @Test
    fun `a question without options offers Reply and Open chat, a review card only Open chat`() {
        assertEquals(
            listOf("Reply", "Open chat"),
            actionTitles(build(entry(GlanceState.QUESTION, ask = ask(GlanceAskKind.QUESTION, "")))),
        )
        assertEquals(
            listOf("Open chat"),
            actionTitles(build(entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.REVIEW, "")))),
        )
    }

    @Test
    fun `a failed send keeps Open chat only and says so`() {
        val notification = build(
            entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.APPROVAL, "npm test")),
            couldNotSend = true,
        )

        assertEquals("Could not send. Open the chat to answer.", text(notification))
        assertEquals(listOf("Open chat"), actionTitles(notification))
        assertFalse(bigText(notification).contains("npm test"))
    }

    @Test
    fun `no state shows a number or a command outside the approval detail`() {
        val states = listOf(
            entry(GlanceState.WORKING, line = "Reading the README"),
            entry(GlanceState.QUESTION, ask = ask(GlanceAskKind.QUESTION, "")),
            entry(GlanceState.FAILED),
            entry(GlanceState.DONE),
            entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.REVIEW, "")),
        )
        for (entry in states) {
            val notification = build(entry)
            assertEquals(0, notification.number)
            val everything = listOf(title(notification), text(notification), bigText(notification)).joinToString(" ")
            assertFalse(everything.contains("Bash"), everything)
            assertFalse(everything.contains("npm"), everything)
        }
        assertEquals("Reading the README", text(build(states.first())))
    }

    @Test
    fun `Allow once needs the phone unlocked and Deny does not`() {
        val notification = build(entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.APPROVAL, "npm test")))
        val deny = notification.actions.first { it.title.toString() == "Deny" }
        val allow = notification.actions.first { it.title.toString() == "Allow once" }

        assertFalse(deny.isAuthenticationRequired)
        assertTrue(allow.isAuthenticationRequired)
        val intent = shadowOf(allow.actionIntent).savedIntent
        assertEquals(GlanceActions.Choice.ALLOW.action, intent.action)
        assertEquals(GlanceActions.Request(GlanceActions.Choice.ALLOW, "bot-1", "thread-1", "request-1"), GlanceActions.request(intent))
        assertNotEqualsData(deny, allow)
    }

    @Test
    fun `the channel is quiet and shows no badge`() {
        build(entry(GlanceState.WORKING))
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel("glance")

        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertFalse(channel.canShowBadge())
        assertFalse(channel.shouldVibrate())
    }

    @Test
    @Config(sdk = [35])
    fun `on Android 16 the notification asks to be a Live Update`() {
        val notification = GlanceNotification.build(
            context, entry(GlanceState.WORKING, line = "Reading"), null, budget, false, promotionSdk = 36,
        )

        assertTrue(notification.extras.getBoolean("android.requestPromotedOngoing"))
        assertNull(notification.extras.getCharSequence("android.shortCriticalText"))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    @Test
    @Config(sdk = [35])
    fun `the chip of each state is a word that fits`() {
        fun chip(entry: GlanceEntry) = GlanceNotification.build(context, entry, null, budget, false, promotionSdk = 36)
            .extras.getCharSequence("android.shortCriticalText")?.toString()

        assertEquals("Allow?", chip(entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.APPROVAL, "npm test"))))
        assertEquals("Needs you", chip(entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.REVIEW, ""))))
        assertEquals("Asks", chip(entry(GlanceState.QUESTION, ask = ask(GlanceAskKind.QUESTION, ""))))
        assertEquals("Failed", chip(entry(GlanceState.FAILED)))
        assertEquals("Done", chip(entry(GlanceState.DONE)))
        assertNull(chip(entry(GlanceState.WORKING)))
    }

    @Test
    @Config(sdk = [34])
    fun `before Android 16 no promotion is requested`() {
        val notification = build(entry(GlanceState.WORKING, line = "Reading"))

        assertFalse(notification.extras.getBoolean("android.requestPromotedOngoing"))
    }

    @Test
    fun `a working bot with a plan shows its words, activity and the number of the step`() {
        val notification = build(
            entry(GlanceState.WORKING, line = "Checking the login form", activity = GlanceActivity.COMMAND, steps = GlanceSteps(1, 5)),
        )

        assertEquals("Checking the login form\nRunning a command\nStep 2 of 5", bigText(notification))
        assertEquals(5, notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(1, notification.extras.getInt(Notification.EXTRA_PROGRESS))
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
    }

    @Test
    fun `the step number never passes the total`() {
        assertEquals("Step 3 of 3", bigText(build(entry(GlanceState.WORKING, steps = GlanceSteps(3, 3)))))
    }

    @Test
    fun `a working bot without a plan shows a bar that has no end`() {
        val notification = build(entry(GlanceState.WORKING, line = "Reading"))

        assertTrue(notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
    }

    @Test
    fun `every activity has its own plain words and none names a command or a file`() {
        val words = mapOf(
            GlanceActivity.WRITE to "Writing a file",
            GlanceActivity.EDIT to "Editing a file",
            GlanceActivity.COMMAND to "Running a command",
            GlanceActivity.WEB to "Searching the web",
            GlanceActivity.READ to "Reading a file",
            GlanceActivity.FETCH to "Reading a page",
            GlanceActivity.SEARCH to "Searching files",
            GlanceActivity.TOOL to "Using a tool",
        )
        for (activity in GlanceActivity.entries) {
            assertEquals(words.getValue(activity), bigText(build(entry(GlanceState.WORKING, activity = activity))))
        }
    }

    @Test
    fun `a working bot counts its time with a clock that starts when it began`() {
        val started = GlanceNotification.build(context, entry(GlanceState.WORKING, startedAt = 5_000), null, budget, false, now = 9_000)
        assertTrue(started.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals(5_000L, started.`when`)

        val future = GlanceNotification.build(context, entry(GlanceState.WORKING, startedAt = 50_000), null, budget, false, now = 9_000)
        assertEquals(9_000L, future.`when`)
    }

    @Test
    fun `a working bot offers Stop and Open chat, and Stop carries no request`() {
        val notification = build(entry(GlanceState.WORKING))
        val stop = notification.actions.first { it.title.toString() == "Stop" }

        assertEquals(
            GlanceActions.Request(GlanceActions.Choice.STOP, "bot-1", "thread-1"),
            GlanceActions.request(shadowOf(stop.actionIntent).savedIntent),
        )
        assertFalse(stop.isAuthenticationRequired)
    }

    @Test
    @Config(sdk = [35])
    fun `on Android 16 a plan of up to eight steps is a bar of segments with the bot face on it`() {
        val face = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val notification = GlanceNotification.build(
            context, entry(GlanceState.WORKING, steps = GlanceSteps(2, 4)), face, budget, false, promotionSdk = 36,
        )
        val style = NotificationCompat.Style.extractStyleFromNotification(notification) as NotificationCompat.ProgressStyle

        assertEquals(4, style.progressSegments.size)
        assertEquals(2, style.progress)
        assertFalse(style.isProgressIndeterminate)
        assertNotNull(style.progressTrackerIcon)
    }

    @Test
    @Config(sdk = [35])
    fun `on Android 16 a longer plan or no plan is a bar that has no end`() {
        for (steps in listOf(GlanceSteps(2, 9), null)) {
            val notification = GlanceNotification.build(
                context, entry(GlanceState.WORKING, steps = steps), null, budget, false, promotionSdk = 36,
            )
            val style = NotificationCompat.Style.extractStyleFromNotification(notification) as NotificationCompat.ProgressStyle

            assertTrue(style.isProgressIndeterminate)
        }
    }

    @Test
    fun `a question offers up to two options and a Reply box, and each option answers on its own`() {
        val question = ask(GlanceAskKind.QUESTION, "").copy(title = "Which branch?", options = listOf("main", "dev"))
        val notification = build(entry(GlanceState.QUESTION, ask = question))

        assertEquals(listOf("main", "dev", "Reply"), actionTitles(notification))
        assertEquals("Which branch?", text(notification))
        val dev = notification.actions.first { it.title.toString() == "dev" }
        assertEquals(
            GlanceActions.Request(GlanceActions.Choice.ANSWER, "bot-1", "thread-1", "request-1", "dev"),
            GlanceActions.request(shadowOf(dev.actionIntent).savedIntent),
        )
        val reply = notification.actions.first { it.title.toString() == "Reply" }
        assertEquals(1, reply.remoteInputs.size)
        assertNotEqualsData(notification.actions[0], notification.actions[1])
        assertTrue(notification.actions.all { it.isAuthenticationRequired }, "an answer from the lock screen needs the phone unlocked")
    }

    @Test
    fun `a finished bot says what it did, for how long and how many files, and then goes away on its own`() {
        val notification = GlanceNotification.build(
            context,
            entry(GlanceState.DONE, summary = "Fixed the login form.", durationMs = 65_000, filesChanged = 3, until = 18_000),
            null, budget, false, now = 10_000,
        )

        assertEquals("Nara finished", title(notification))
        assertEquals("Fixed the login form.", text(notification))
        assertEquals("1:05 \u00B7 3 files changed", clean(notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)))
        assertEquals(listOf("Read reply", "Next task"), actionTitles(notification))
        assertFalse(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(8_000L, notification.timeoutAfter)
    }

    @Test
    fun `a finished bot with no summary says Finished and one file reads in the singular`() {
        val notification = build(entry(GlanceState.DONE, durationMs = 9_000, filesChanged = 1))

        assertEquals("Finished.", text(notification))
        assertEquals("0:09 \u00B7 1 file changed", clean(notification.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)))
    }

    @Test
    fun `Next task opens the chat with the message field ready and Read reply does not`() {
        val notification = build(entry(GlanceState.DONE))
        val read = shadowOf(notification.actions.first { it.title.toString() == "Read reply" }.actionIntent).savedIntent
        val next = shadowOf(notification.actions.first { it.title.toString() == "Next task" }.actionIntent).savedIntent

        assertFalse(read.getBooleanExtra(NotificationIntents.EXTRA_FOCUS_COMPOSER, false))
        assertTrue(next.getBooleanExtra(NotificationIntents.EXTRA_FOCUS_COMPOSER, false))
        assertEquals("bot-1", next.getStringExtra(LocalNotificationPoster.EXTRA_BOT_ID))
        assertFalse(read.data == next.data)
    }

    @Test
    fun `a failed bot says why by its cause`() {
        assertEquals(
            "You reached your usage limit.",
            text(build(entry(GlanceState.FAILED, failure = GlanceFailure.Limit(null)))),
        )
        val resets = text(build(entry(GlanceState.FAILED, failure = GlanceFailure.Limit(1_700_000_000_000L))))
        assertTrue(resets.startsWith("You reached your usage limit. It resets at "), resets)
        assertEquals(
            "This needs setup on your computer. Open the chat to continue.",
            text(build(entry(GlanceState.FAILED, failure = GlanceFailure.Setup))),
        )
        assertEquals("Nara could not finish", title(build(entry(GlanceState.FAILED))))
    }

    @Test
    fun `Try again shows only when the last message can be sent again`() {
        assertEquals(
            listOf("Try again", "Open chat"),
            actionTitles(build(entry(GlanceState.FAILED, failure = GlanceFailure.Other, canRetry = true))),
        )
        assertEquals(
            listOf("Open chat"),
            actionTitles(build(entry(GlanceState.FAILED, failure = GlanceFailure.Limit(null), canRetry = false))),
        )
        val retry = build(entry(GlanceState.FAILED, canRetry = true)).actions.first { it.title.toString() == "Try again" }
        assertEquals(
            GlanceActions.Request(GlanceActions.Choice.RETRY, "bot-1", "thread-1"),
            GlanceActions.request(shadowOf(retry.actionIntent).savedIntent),
        )
        assertTrue(retry.isAuthenticationRequired)
    }

    @Test
    fun `the crew shows the first bot first and one line for each of up to two others, and never a count`() {
        val others = listOf(
            entry(GlanceState.WORKING, line = "Reading the README", name = "Bo", id = "b2"),
            entry(GlanceState.QUESTION, ask = ask(GlanceAskKind.QUESTION, ""), name = "Cy", id = "b3"),
            entry(GlanceState.DONE, name = "Di", id = "b4"),
        )
        val notification = GlanceNotification.build(
            context, entry(GlanceState.WORKING, line = "Checking"), null, budget, false, others = others,
        )

        assertEquals("Checking\nBo: Reading the README\nCy: Has a question", bigText(notification))
        assertFalse(bigText(notification).contains("Di"))
        assertEquals(0, notification.number)
    }

    @Test
    fun `a bot with a plan and a crew joins activity and step and shows no bar`() {
        val others = listOf(
            entry(GlanceState.WORKING, line = "Reading", name = "Bo", id = "b2"),
            entry(GlanceState.DONE, name = "Cy", id = "b3"),
        )
        val notification = GlanceNotification.build(
            context,
            entry(GlanceState.WORKING, line = "Checking", activity = GlanceActivity.COMMAND, steps = GlanceSteps(1, 5)),
            null, budget, false, others = others,
        )

        assertEquals("Checking\nRunning a command \u00B7 Step 2 of 5\nBo: Reading\nCy: Finished", bigText(notification))
        assertEquals(0, notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
    }

    @Test
    fun `an approval shows no crew so its whole text keeps the room`() {
        val notification = GlanceNotification.build(
            context, entry(GlanceState.NEEDS, ask = ask(GlanceAskKind.APPROVAL, "npm test")), null, budget, false,
            others = listOf(entry(GlanceState.WORKING, line = "Reading", name = "Bo", id = "b2")),
        )

        assertEquals("Approval needed\nnpm test", bigText(notification))
    }

    @Test
    fun `the lock screen copy has the bot name and the state word and nothing else`() {
        val ask = ask(GlanceAskKind.APPROVAL, "rm -rf build")
        for (shown in listOf(
            entry(GlanceState.WORKING, line = "Editing secrets.txt", activity = GlanceActivity.EDIT, steps = GlanceSteps(1, 3)),
            entry(GlanceState.NEEDS, ask = ask),
            entry(GlanceState.QUESTION, ask = ask(GlanceAskKind.QUESTION, "").copy(title = "Which secret?", options = listOf("a", "b"))),
            entry(GlanceState.DONE, summary = "Moved secrets.txt"),
            entry(GlanceState.FAILED, failure = GlanceFailure.Setup),
        )) {
            val public = build(shown).publicVersion
            assertNotNull(public)
            assertEquals("Nara", title(public))
            assertEquals(GlanceNotification.stateWord(context, shown.bot.state), text(public))
            assertTrue(public.actions.isNullOrEmpty())
            assertNull(public.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        }
    }

    @Test
    fun `a failed button keeps Open chat only whatever the state`() {
        for (state in listOf(GlanceState.WORKING, GlanceState.FAILED, GlanceState.QUESTION)) {
            val notification = build(entry(state, ask = ask(GlanceAskKind.QUESTION, "").takeIf { state == GlanceState.QUESTION }), couldNotSend = true)

            assertEquals(listOf("Open chat"), actionTitles(notification))
            assertEquals("Could not send. Open the chat to answer.", text(notification))
        }
    }

    private fun assertNotEqualsData(a: Notification.Action, b: Notification.Action) {
        assertFalse(shadowOf(a.actionIntent).savedIntent.data == shadowOf(b.actionIntent).savedIntent.data)
    }

    private fun build(entry: GlanceEntry, avatar: Bitmap? = null, couldNotSend: Boolean = false): Notification =
        GlanceNotification.build(context, entry, avatar, budget, couldNotSend)

    private fun entry(
        state: GlanceState,
        line: String = "",
        ask: GlanceAsk? = null,
        activity: GlanceActivity? = null,
        steps: GlanceSteps? = null,
        failure: GlanceFailure? = null,
        canRetry: Boolean = false,
        summary: String = "",
        durationMs: Long? = null,
        filesChanged: Int? = null,
        startedAt: Long = 0L,
        until: Long? = null,
        name: String = "Nara",
        id: String = "bot-1",
    ) = GlanceEntry(
        GlanceBot(
            id, "thread-1", name, null, state, line, ask,
            activity = activity, steps = steps, failure = failure, canRetry = canRetry,
            summary = summary, durationMs = durationMs, filesChanged = filesChanged,
        ),
        startedAt,
        until,
    )

    private fun ask(kind: GlanceAskKind, detail: String) =
        GlanceAsk(kind, "request-1", "thread-1", "Approval needed", detail, 1.0)

    private fun clean(value: CharSequence?): String = value?.toString().orEmpty().replace("‎", "")
    private fun title(n: Notification) = clean(n.extras.getCharSequence(Notification.EXTRA_TITLE))
    private fun text(n: Notification) = clean(n.extras.getCharSequence(Notification.EXTRA_TEXT))
    private fun bigText(n: Notification) = clean(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
    private fun actionTitles(n: Notification) = n.actions.orEmpty().map { it.title.toString() }
}

package bot.seira.companion.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GlanceTest {
    // Order and timing (AC-01, AC-02, AC-03)

    @Test
    fun needsAndQuestionsComeFirstThenFailedThenTheLongestWorkingThenFinished() {
        var memory = GlanceMemory()
        memory = Glance.step(memory, listOf(entry("w1", GlanceState.WORKING), entry("f", GlanceState.WORKING)), now = 0).first
        memory = Glance.step(
            memory,
            listOf(entry("w1", GlanceState.WORKING), entry("f", GlanceState.FAILED), entry("d", GlanceState.WORKING)),
            now = 100,
        ).first
        val (_, view) = Glance.step(
            memory,
            listOf(
                entry("w2", GlanceState.WORKING),
                entry("w1", GlanceState.WORKING),
                entry("f", GlanceState.FAILED),
                entry("q", GlanceState.QUESTION),
                entry("n", GlanceState.NEEDS),
            ),
            now = 200,
        )
        assertEquals(listOf("q", "n", "f", "w1", "w2", "d"), view.entries.map { it.bot.botId })
        assertEquals(GlanceState.DONE, view.entries.last().bot.state)
        assertEquals("q", view.focus?.bot?.botId)
    }

    @Test
    fun aBotThatStopsWorkingShowsAsFinishedForEightSecondsThenLeaves() {
        var memory = Glance.step(GlanceMemory(), listOf(entry("a", GlanceState.WORKING, line = "Reading")), now = 1_000).first
        val (afterStop, stopped) = Glance.step(memory, emptyList(), now = 10_000)
        val done = stopped.entries.single()
        assertEquals(GlanceState.DONE, done.bot.state)
        assertEquals("", done.bot.line)
        assertNull(done.bot.ask)
        assertEquals(10_000 + Glance.DONE_MS, stopped.nextAt)
        assertEquals(18_000L, stopped.nextAt)
        memory = afterStop

        val (stillDone, view) = Glance.step(memory, emptyList(), now = 17_999)
        assertEquals(listOf(GlanceState.DONE), view.entries.map { it.bot.state })
        val (_, gone) = Glance.step(stillDone, emptyList(), now = 18_000)
        assertTrue(gone.entries.isEmpty())
        assertNull(gone.nextAt)
    }

    @Test
    fun aBotThatGoesFromWorkingToAnAskIsNotFinished() {
        val memory = Glance.step(GlanceMemory(), listOf(entry("a", GlanceState.WORKING)), now = 0).first
        val (_, view) = Glance.step(memory, listOf(entry("a", GlanceState.NEEDS)), now = 10)
        assertEquals(listOf(GlanceState.NEEDS), view.entries.map { it.bot.state })
    }

    @Test
    fun aFailureSeenFirstIsHiddenAndAFailureAfterWorkIsShown() {
        val (memory, first) = Glance.step(GlanceMemory(), listOf(entry("old", GlanceState.FAILED)), now = 0)
        assertTrue(first.entries.isEmpty())
        val (_, again) = Glance.step(memory, listOf(entry("old", GlanceState.FAILED)), now = 10)
        assertTrue(again.entries.isEmpty())

        val working = Glance.step(GlanceMemory(), listOf(entry("new", GlanceState.WORKING)), now = 0).first
        val (failedMemory, failed) = Glance.step(working, listOf(entry("new", GlanceState.FAILED)), now = 10)
        assertEquals(listOf(GlanceState.FAILED), failed.entries.map { it.bot.state })
        val (_, stays) = Glance.step(failedMemory, listOf(entry("new", GlanceState.FAILED)), now = 20)
        assertEquals(listOf(GlanceState.FAILED), stays.entries.map { it.bot.state })
    }

    @Test
    fun workingRanksByTheTimeTheModelFirstSawIt() {
        val early = Glance.step(GlanceMemory(), listOf(entry("b", GlanceState.WORKING)), now = 0).first
        val (_, view) = Glance.step(early, listOf(entry("a", GlanceState.WORKING), entry("b", GlanceState.WORKING)), now = 50)
        assertEquals(listOf("b", "a"), view.entries.map { it.bot.botId })
        assertEquals(listOf(0L, 50L), view.entries.map { it.startedAt })
    }

    // What the state says (AC-04, AC-05)

    @Test
    fun aWorkingBotCarriesItsOwnLastLineAndNoToolName() {
        val bot = bot("a", busy = true)
        val state = CompanionState(
            bots = listOf(bot),
            messages = mapOf(bot.threadId to listOf(activity("t1", "Bash: rm -rf build"))),
            streaming = mapOf(bot.threadId to "I looked at the tests.\n\n**Now** I am fixing the `login` form"),
        )
        val glance = Glance.bots(state).single()
        assertEquals(GlanceState.WORKING, glance.state)
        assertEquals("Now I am fixing the login form", glance.line)
    }

    @Test
    fun aWorkingBotWithNoTextOfItsOwnHasNoLine() {
        val bot = bot("a", busy = true)
        val state = CompanionState(
            bots = listOf(bot),
            messages = mapOf(bot.threadId to listOf(activity("t1", "Bash: npm test"))),
        )
        assertEquals("", Glance.bots(state).single().line)
    }

    @Test
    fun theLineSkipsCodeAndKeepsTheTailOfALongSentence() {
        assertEquals("I will run this:", Glance.line("I will run this:\n```sh\nrm -rf /tmp/x\n```"))
        assertEquals("I will run this:", Glance.line("I will run this:\n```sh\nrm -rf /tmp/x"))
        val long = "word ".repeat(80).trim()
        val line = Glance.line(long)
        assertEquals(Glance.LINE_LIMIT, line.codePointCount(0, line.length))
        assertTrue(line.startsWith("…"))
        assertTrue(line.endsWith("word"))
        assertEquals("", Glance.line("   "))
        assertEquals("", Glance.line(null))
    }

    @Test
    fun onlyAWorkingBotHasALine() {
        val bot = bot("a", busy = true, activity = "waiting-on-you")
        val state = CompanionState(bots = listOf(bot), streaming = mapOf(bot.threadId to "Some words"))
        val glance = Glance.bots(state).single()
        assertEquals(GlanceState.NEEDS, glance.state)
        assertEquals("", glance.line)
        assertNull(glance.ask)
    }

    @Test
    fun aPlainPermissionCardCarriesItsWholeText() {
        val card = permission("r1", subtitle = "  npm test --filter login\n  ")
        assertEquals("npm test --filter login", Glance.approvalDetail(card))
        val exact = "a".repeat(Glance.DETAIL_LIMIT)
        assertEquals(exact, Glance.approvalDetail(permission("r2", subtitle = exact)))
    }

    @Test
    fun aLongEmptyOrNonPermissionCardHasNoDetail() {
        assertEquals("", Glance.approvalDetail(permission("r1", subtitle = "a".repeat(Glance.DETAIL_LIMIT + 1))))
        assertEquals("", Glance.approvalDetail(permission("r1", subtitle = "  ")))
        assertEquals("", Glance.approvalDetail(permission("r1", subtitle = "ls").copy(requestType = "question")))
        assertEquals("", Glance.approvalDetail(permission("r1", subtitle = "ls").copy(tool = null)))
        assertEquals(
            "",
            Glance.approvalDetail(
                permission("r1", subtitle = "ls").copy(outboundRequest = OutboundRequest(calls = emptyList())),
            ),
        )
    }

    @Test
    fun theDetailDropsControlCharactersButKeepsLines() {
        val card = permission("r1", subtitle = "echo a‮\r\necho b\u0007")
        assertEquals("echo a\necho b", Glance.approvalDetail(card))
    }

    @Test
    fun aPendingPermissionMakesTheBotNeedTheOldestApproval() {
        val bot = bot("a", busy = true)
        val state = CompanionState(
            bots = listOf(bot),
            messages = mapOf(
                bot.threadId to listOf(
                    options("m1", permission("old", subtitle = "git status"), at = 1.0),
                    options("m2", permission("new", subtitle = "git push"), at = 2.0),
                ),
            ),
        )
        val glance = Glance.bots(state).single()
        assertEquals(GlanceState.NEEDS, glance.state)
        assertEquals("old", glance.ask?.requestId)
        assertEquals(GlanceAskKind.APPROVAL, glance.ask?.kind)
        assertEquals("git status", glance.ask?.detail)
        assertEquals("", glance.line)
    }

    @Test
    fun anApprovalComesBeforeAQuestionAndAReviewCardOnlyOpensTheChat() {
        val bot = bot("a")
        val question = permission("q", subtitle = "Which file?").copy(tool = null, requestType = "question")
        val skill = permission("s", subtitle = "skill").copy(tool = null)
        val state = CompanionState(
            bots = listOf(bot),
            messages = mapOf(
                bot.threadId to listOf(options("m1", question, at = 1.0), options("m2", permission("p", "ls"), at = 2.0)),
            ),
        )
        assertEquals("p", Glance.bots(state).single().ask?.requestId)

        val onlyQuestion = state.copy(messages = mapOf(bot.threadId to listOf(options("m1", question, at = 1.0))))
        val asked = Glance.bots(onlyQuestion).single()
        assertEquals(GlanceState.QUESTION, asked.state)
        assertFalse(asked.ask!!.canDeny)
        assertEquals("", asked.ask!!.detail)

        val review = state.copy(messages = mapOf(bot.threadId to listOf(options("m1", skill, at = 1.0))))
        val reviewed = Glance.bots(review).single()
        assertEquals(GlanceState.NEEDS, reviewed.state)
        assertEquals(GlanceAskKind.REVIEW, reviewed.ask?.kind)
        assertFalse(reviewed.ask!!.canDeny)
        assertFalse(reviewed.ask!!.canAllow(GlanceBudget(lineChars = 40, lines = 10)))
    }

    @Test
    fun anUnreadFailedTurnIsFailedAndAReadOneIsNot() {
        val failedTurn = listOf(text("u1", Message.Role.USER, "Fix it"), activity("e1", "error: The engine stopped"))
        val unread = bot("a", unread = true)
        val failed = CompanionState(bots = listOf(unread), messages = mapOf(unread.threadId to failedTurn))
        assertEquals(GlanceState.FAILED, Glance.bots(failed).single().state)

        val read = bot("a", unread = false)
        assertTrue(Glance.bots(failed.copy(bots = listOf(read))).isEmpty())
    }

    @Test
    fun anIdleOrHiddenBotIsNotInGlance() {
        assertTrue(Glance.bots(CompanionState(bots = listOf(bot("a")))).isEmpty())
        assertTrue(Glance.bots(CompanionState(bots = listOf(bot("a", busy = true).copy(hidden = true)))).isEmpty())
        assertTrue(Glance.bots(CompanionState(bots = listOf(bot("a", busy = true).copy(waitingOnTeammate = true)))).isEmpty())
    }

    @Test
    fun aWorkingTaskThreadIsTheEntryThread() {
        val bot = bot("a").copy(
            tasks = listOf(
                BotTask(threadId = "a-thread", title = "Main", createdAt = 1.0),
                BotTask(threadId = "a-side", title = "Side", createdAt = 2.0, activity = "working"),
            ),
        )
        val glance = Glance.bots(CompanionState(bots = listOf(bot))).single()
        assertEquals("a-side", glance.threadId)
        assertEquals(GlanceState.WORKING, glance.state)
    }

    // Allow once and the surface budget (AC-05, AC-10)

    @Test
    fun allowOnceNeedsADetailThatFitsTheSurfaceWhole() {
        val budget = GlanceBudget(lineChars = 10, lines = 2)
        assertTrue(ask(detail = "npm test").canAllow(budget))
        assertTrue(ask(detail = "0123456789abcdefghij").canAllow(budget))
        assertFalse(ask(detail = "0123456789abcdefghijk").canAllow(budget))
        assertFalse(ask(detail = "a\nb\nc").canAllow(budget))
        assertFalse(ask(detail = "").canAllow(budget))
        assertTrue(ask(detail = "").canDeny)
        assertFalse(ask(detail = "ls", kind = GlanceAskKind.QUESTION).canAllow(budget))
    }

    @Test
    fun theTitleRowsCountAgainstTheBudget() {
        val budget = GlanceBudget(lineChars = 10, lines = 2)
        assertTrue(ask(detail = "ls", title = "Approval").canAllow(budget))
        assertFalse(ask(detail = "ls", title = "Approval needed").canAllow(budget))
    }

    @Test
    fun theBudgetWrapsAtSpacesAndTakesOnlyPrintableAscii() {
        val budget = GlanceBudget(lineChars = 10, lines = 2)
        assertTrue(budget.fitsWhole("aaaaaa bbbbbb ccc"))
        assertFalse(budget.fitsWhole("aaaaaaa bbbbbbb ccc"))
        assertTrue(GlanceBudget(lineChars = 10, lines = 1).fitsWhole("a\tb"))
        assertFalse(GlanceBudget(lineChars = 10, lines = 1).fitsWhole("a\tbc"))
        assertFalse(budget.fitsWhole("rm \u5220"))
        assertFalse(budget.fitsWhole("cat caf\u00e9"))
        assertFalse(budget.fitsWhole("echo \ud83d\ude00"))
        assertFalse(budget.fitsWhole("echo \ufdfd"))
    }

    @Test
    fun aLoneCarriageReturnStartsALineAndFormatCharactersGo() {
        val card = permission("r1", subtitle = "echo a\recho b\u00ad\u2066c")
        assertEquals("echo a\necho bc", Glance.approvalDetail(card))
    }

    @Test
    fun aProposalWithAToolIsNotAPlainPermission() {
        val proposal = OptionCard(
            title = "Plan ready",
            subtitle = "Ship the release",
            options = listOf("Approve plan", "Reject"),
            requestId = "p1",
            tool = "ExitPlanMode",
        )
        assertFalse(Glance.isPlainPermission(proposal))
        assertEquals("", Glance.approvalDetail(proposal))
        val bot = bot("a")
        val state = CompanionState(
            bots = listOf(bot),
            messages = mapOf(bot.threadId to listOf(options("m1", proposal, at = 1.0))),
        )
        val ask = Glance.bots(state).single().ask!!
        assertEquals(GlanceAskKind.REVIEW, ask.kind)
        assertFalse(ask.canDeny)
    }

    @Test
    fun currentAskNamesOnlyTheRequestThatStillWaits() {
        val bot = bot("a")
        val state = CompanionState(
            bots = listOf(bot),
            messages = mapOf(bot.threadId to listOf(options("m1", permission("r1", "git push"), at = 1.0))),
        )
        assertEquals("git push", Glance.currentAsk(state, "a", "r1")?.detail)
        assertNull(Glance.currentAsk(state, "a", "other"))
        assertNull(Glance.currentAsk(state, "nobody", "r1"))
        val answered = state.copy(
            messages = mapOf(bot.threadId to listOf(options("m1", permission("r1", "git push").copy(answered = "allow"), at = 1.0))),
        )
        assertNull(Glance.currentAsk(answered, "a", "r1"))
    }

    // Glance v2 (AC-01 to AC-07)

    @Test
    fun aTurnProgressGivesTheWorkingBotItsActivityUntilTheTurnEnds() {
        var state = CompanionState(bots = listOf(bot("b1", busy = true, threadId = "t1")))
        state = state.apply(runtime("turn.progress", activity = "edit"))
        assertEquals(GlanceActivity.EDIT, Glance.bots(state).single().activity)
        state = state.apply(runtime("turn.completed"))
        assertNull(state.progress["t1"])
        assertNull(Glance.bots(state).single().activity)
    }

    @Test
    fun aTurnStartedEventClearsTheProgressOfThatThread() {
        val state = planned(done = 1.0, total = 3.0).apply(runtime("turn.progress", activity = "edit"))
        val restarted = state.apply(runtime("turn.started"))
        assertNull(restarted.progress["t1"])
        assertNull(Glance.bots(restarted).single().steps)
    }

    @Test
    fun aRefreshKeepsTheProgressOfABusyThreadAndDropsItForAnIdleOne() {
        val progress = mapOf("t1" to TurnProgress(GlanceActivity.EDIT, 1, 3), "t2" to TurnProgress(GlanceActivity.READ, 0, 2))
        val state = CompanionState(progress = progress)
        val refreshed = state.hydrate(Fleet(listOf(bot("b1", busy = true, threadId = "t1"), bot("b2", busy = false, threadId = "t2")), emptyList()))
        assertEquals(setOf("t1"), refreshed.progress.keys)
        assertEquals(progress["t1"], refreshed.progress["t1"])
    }

    @Test
    fun anUnknownActivityShowsAsUsingATool() {
        val state = CompanionState(bots = listOf(bot("b1", busy = true, threadId = "t1")))
            .apply(runtime("turn.progress", activity = "browse_dom"))
        assertEquals(GlanceActivity.TOOL, Glance.bots(state).single().activity)
    }

    @Test
    fun aTurnPlanGivesTheWorkingBotItsSteps() {
        val state = planned(done = 2.0, total = 5.0)
        assertEquals(GlanceSteps(2, 5), Glance.bots(state).single().steps)
        assertEquals(3, Glance.bots(state).single().steps?.number)
        assertTrue(Glance.bots(state).single().steps!!.hasSegments)
        assertEquals(9, Glance.bots(planned(done = 9.0, total = 9.0)).single().steps?.number)
        assertFalse(Glance.bots(planned(done = 0.0, total = 9.0)).single().steps!!.hasSegments)
    }

    @Test
    fun aPlanKeepsTheActivityAndAnActivityKeepsThePlan() {
        val state = planned(done = 1.0, total = 3.0).apply(runtime("turn.progress", activity = "write"))
        val bot = Glance.bots(state).single()
        assertEquals(GlanceSteps(1, 3), bot.steps)
        assertEquals(GlanceActivity.WRITE, bot.activity)
    }

    @Test
    fun aPlanWithFewerThanTwoStepsGivesNoSteps() {
        assertNull(Glance.bots(planned(done = 0.0, total = 1.0)).single().steps)
    }

    @Test
    fun aPlanWithMoreDoneThanTotalGivesNoSteps() {
        assertNull(Glance.bots(planned(done = 4.0, total = 3.0)).single().steps)
    }

    @Test
    fun aPlanWithAMissingCountGivesNoSteps() {
        val frame = CompanionJson.decodeFromString(
            FrameSerializer,
            """{"kind":"runtime","event":{"type":"turn.plan","threadId":"t1","total":4}}""",
        )
        val state = CompanionState(bots = listOf(bot("b1", busy = true, threadId = "t1"))).apply(frame)
        assertNull(Glance.bots(state).single().steps)
    }

    @Test
    fun aQuestionGivesAtMostTwoOptions() {
        val ask = Glance.bots(asked(listOf("Yes", "No", "Later"))).single().ask!!
        assertEquals(listOf("Yes", "No"), ask.options)
    }

    @Test
    fun aQuestionWithAnOptionOverTwentyEightCharactersGivesNoOptions() {
        assertEquals(listOf("a".repeat(28)), Glance.bots(asked(listOf("a".repeat(28)))).single().ask!!.options)
        assertEquals(emptyList(), Glance.bots(asked(listOf("Yes", "a".repeat(29)))).single().ask!!.options)
    }

    @Test
    fun aFinishedBotCarriesTheSummaryDurationAndFilesOfItsDigest() {
        val memory = Glance.step(GlanceMemory(), listOf(working()), now = 1_000).first
        val digest = GlanceDigest("d1", "x".repeat(200), durationMs = 42_000, filesChanged = 3)
        val done = Glance.step(memory, emptyList(), now = 10_000, digests = mapOf("t1" to digest)).second.entries.single().bot
        assertEquals(GlanceState.DONE, done.state)
        assertEquals(160, done.summary.codePointCount(0, done.summary.length))
        assertEquals(42_000L, done.durationMs)
        assertEquals(3, done.filesChanged)
    }

    @Test
    fun aFinishedBotWithoutADigestUsesTheTimeItWorked() {
        val memory = Glance.step(GlanceMemory(), listOf(working()), now = 1_000).first
        val done = Glance.step(memory, emptyList(), now = 10_000).second.entries.single().bot
        assertEquals("", done.summary)
        assertEquals(9_000L, done.durationMs)
        assertNull(done.filesChanged)
    }

    @Test
    fun aDigestThatArrivesAfterTheBotStoppedFillsTheFinishedBot() {
        val memory = Glance.step(GlanceMemory(), listOf(working()), now = 1_000).first
        val (afterStop, _) = Glance.step(memory, emptyList(), now = 10_000)
        val digest = GlanceDigest("d1", "Fixed the form.", durationMs = 7_000, filesChanged = null)
        val done = Glance.step(afterStop, emptyList(), now = 11_000, digests = mapOf("t1" to digest)).second.entries.single().bot
        assertEquals("Fixed the form.", done.summary)
        assertEquals(7_000L, done.durationMs)
    }

    @Test
    fun aDigestOfAnEarlierTurnIsNotTheSummaryOfThisOne() {
        val earlier = GlanceDigest("d0", "Old work.", durationMs = 1_000, filesChanged = 9)
        val memory = Glance.step(GlanceMemory(), listOf(working()), now = 1_000, digests = mapOf("t1" to earlier)).first
        val done = Glance.step(memory, emptyList(), now = 10_000, digests = mapOf("t1" to earlier)).second.entries.single().bot
        assertEquals("", done.summary)
        assertEquals(9_000L, done.durationMs)
        assertNull(done.filesChanged)
    }

    @Test
    fun theDigestOfAThreadComesFromItsNewestDigestMessage() {
        val older = digestMessage("m1", reply = "First.", durationMs = 1_000.0)
        val newer = digestMessage("m2", reply = "Second.", durationMs = 2_500.0, files = WireDigestFiles(changed = listOf("a", "b"), added = listOf("c")))
        val digest = Glance.digests(CompanionState(messages = mapOf("t1" to listOf(older, newer)))).getValue("t1")
        assertEquals(GlanceDigest("m2", "Second.", 2_500, 3), digest)
        val none = Glance.digests(CompanionState(messages = mapOf("t1" to listOf(digestMessage("m3", reply = "", files = WireDigestFiles())))))
        assertNull(none.getValue("t1").filesChanged)
    }

    @Test
    fun aFailedBotCarriesItsCauseAndWhetherItCanRetry() {
        fun failure(tool: ToolActivity, withUserMessage: Boolean = true): Pair<GlanceFailure?, Boolean> {
            val bot = bot("b1", unread = true, threadId = "t1")
            val transcript = listOfNotNull(
                text("u1", Message.Role.USER, "Fix it").takeIf { withUserMessage },
                Message(id = "e1", role = Message.Role.BOT, kind = Message.Kind.ACTIVITY, at = 2.0, tool = tool),
            )
            val glance = Glance.bots(CompanionState(bots = listOf(bot), messages = mapOf("t1" to transcript))).single()
            assertEquals(GlanceState.FAILED, glance.state)
            return glance.failure to glance.canRetry
        }
        assertEquals(
            GlanceFailure.Limit(5_000L) to false,
            failure(ToolActivity(name = "error: You hit a rate limit", limitResetsAt = 5_000.0)),
        )
        assertEquals(GlanceFailure.Limit(null) to false, failure(ToolActivity(name = "error: You hit a rate limit")))
        assertEquals(GlanceFailure.Setup to false, failure(ToolActivity(name = "error: Codex isn't signed in", setup = true)))
        assertEquals(GlanceFailure.Other to true, failure(ToolActivity(name = "error: The engine stopped")))
        assertEquals(GlanceFailure.Other to false, failure(ToolActivity(name = "error: The engine stopped"), withUserMessage = false))
    }

    @Test
    fun theStartOfTheTurnFromTheComputerComesBeforeTheTimeTheModelFirstSawTheBot() {
        val task = BotTask(threadId = "t1", title = "Main", createdAt = 1.0, activity = "working", turnStartedAt = 500.0)
        val bot = bot("b1", threadId = "t1").copy(tasks = listOf(task))
        val glance = Glance.bots(CompanionState(bots = listOf(bot))).single()
        assertEquals(500L, glance.turnStartedAt)
        val view = Glance.step(GlanceMemory(), listOf(glance), now = 9_000).second
        assertEquals(500L, view.focus?.startedAt)
    }

    @Test
    fun noGlanceTextCarriesACommandOrAFileNameOutsideTheApprovalDetail() {
        val progress = CompanionJson.decodeFromString(
            FrameSerializer,
            """{"kind":"runtime","event":{"type":"turn.progress","threadId":"t1","activity":"command","tool":"Bash","file":"secret.txt","target":"secret.txt","detail":"rm -rf build"}}""",
        )
        val plan = runtime("turn.plan", done = 1.0, total = 3.0)
        val bot = bot("b1", busy = true, threadId = "t1")
        val working = Glance.bots(CompanionState(bots = listOf(bot)).apply(progress).apply(plan)).single()
        val text = listOf(working.name, working.line, working.activity.toString(), working.steps.toString())
        assertTrue(text.none { "rm -rf" in it || "secret.txt" in it })

        val approval = CompanionState(
            bots = listOf(bot),
            messages = mapOf("t1" to listOf(options("m1", permission("r1", "rm -rf build secret.txt"), at = 1.0))),
        ).apply(progress)
        val asked = Glance.bots(approval).single()
        assertEquals("rm -rf build secret.txt", asked.ask?.detail)
        assertNull(asked.activity)
        assertTrue("rm -rf" !in asked.line && "secret.txt" !in asked.line && "rm -rf" !in asked.name)
    }

    private fun working(): GlanceBot = GlanceBot("b1", "t1", "Bot b1", null, GlanceState.WORKING, "", null)

    private fun runtime(type: String, activity: String? = null, done: Double? = null, total: Double? = null): Frame =
        Frame.Runtime(RuntimeEvent(type, "t1", activity = activity, done = done, total = total))

    private fun planned(done: Double, total: Double): CompanionState =
        CompanionState(bots = listOf(bot("b1", busy = true, threadId = "t1"))).apply(runtime("turn.plan", done = done, total = total))

    private fun asked(choices: List<String>): CompanionState {
        val card = OptionCard(
            title = "Which one?",
            subtitle = "Pick",
            options = choices,
            requestId = "q1",
            requestType = "question",
        )
        return CompanionState(
            bots = listOf(bot("b1", threadId = "t1")),
            messages = mapOf("t1" to listOf(options("m1", card, at = 1.0))),
        )
    }

    private fun digestMessage(id: String, reply: String, durationMs: Double? = null, files: WireDigestFiles? = null): Message =
        Message(
            id = id, role = Message.Role.BOT, kind = Message.Kind.DIGEST, at = 3.0,
            digest = WireDigest(reply = reply, durationMs = durationMs, files = files),
        )

    // Helpers

    private fun entry(id: String, state: GlanceState, line: String = ""): GlanceBot =
        GlanceBot(id, "$id-thread", id, null, state, if (state == GlanceState.WORKING) line else "", null)

    private fun ask(detail: String, kind: GlanceAskKind = GlanceAskKind.APPROVAL, title: String = ""): GlanceAsk =
        GlanceAsk(kind, "r1", "t", title, detail, 1.0)

    private fun bot(
        id: String,
        busy: Boolean? = null,
        activity: String? = null,
        unread: Boolean = false,
        threadId: String = "$id-thread",
    ): Bot = Bot(
        id = id, threadId = threadId, name = "Bot $id", title = "Helper",
        description = "", notifications = true, color = "blue", unread = unread,
        modelSelection = ModelSelection("i", "m"), createdAt = 1.0,
        busy = busy, activity = activity,
    )

    private fun permission(requestId: String, subtitle: String): OptionCard = OptionCard(
        title = "Approval needed",
        subtitle = subtitle,
        options = listOf("Allow", "Deny"),
        requestId = requestId,
        tool = "Bash",
        requestType = "permission",
    )

    private fun options(id: String, card: OptionCard, at: Double): Message =
        Message(id = id, role = Message.Role.BOT, kind = Message.Kind.OPTIONS, at = at, card = card)

    private fun activity(id: String, name: String): Message =
        Message(id = id, role = Message.Role.BOT, kind = Message.Kind.ACTIVITY, at = 2.0, tool = ToolActivity(name = name))

    private fun text(id: String, role: Message.Role, body: String): Message =
        Message(id = id, role = role, kind = Message.Kind.TEXT, at = 1.0, text = body)
}

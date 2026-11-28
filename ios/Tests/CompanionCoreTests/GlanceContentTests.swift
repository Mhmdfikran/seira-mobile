import XCTest
@testable import CompanionCore

final class GlanceContentTests: XCTestCase {
    private func fixture(card: OptionCard) -> CompanionState {
        let bot = Bot(
            id: "a", threadId: "a-thread", name: "Bot a", title: "Helper",
            description: "", notifications: true, color: "blue", unread: false,
            modelSelection: ModelSelection(instanceId: "i", model: "m"), createdAt: 1
        )
        var message = Message(id: "m1", role: .bot, kind: .options, at: 1)
        message.card = card
        var state = CompanionState()
        state.bots = [bot]
        state.messages = ["a-thread": [message]]
        return state
    }

    private func permission(_ detail: String, requestId: String = "r1") -> OptionCard {
        OptionCard(
            title: "Approval needed", subtitle: detail, options: ["Allow", "Deny"],
            requestId: requestId, tool: "Bash", requestType: "permission"
        )
    }

    func testAnApprovalWithAShortDetailCanBeDeniedAndAllowedOnce() {
        let state = fixture(card: permission("git push"))
        XCTAssertTrue(GlanceContent.canAnswer(state: state, botId: "a", requestId: "r1", allow: true))
        XCTAssertTrue(GlanceContent.canAnswer(state: state, botId: "a", requestId: "r1", allow: false))
    }

    func testAStaleRequestCannotBeAnswered() {
        let state = fixture(card: permission("git push", requestId: "new"))
        XCTAssertFalse(GlanceContent.canAnswer(state: state, botId: "a", requestId: "old", allow: true))
        XCTAssertFalse(GlanceContent.canAnswer(state: state, botId: "a", requestId: "old", allow: false))
        XCTAssertFalse(GlanceContent.canAnswer(state: state, botId: "other", requestId: "new", allow: false))
    }

    func testAnEmptyDetailCannotBeAllowedButCanBeDenied() {
        let state = fixture(card: permission("  "))
        XCTAssertFalse(GlanceContent.canAnswer(state: state, botId: "a", requestId: "r1", allow: true))
        XCTAssertTrue(GlanceContent.canAnswer(state: state, botId: "a", requestId: "r1", allow: false))
    }

    func testADetailThatDoesNotFitTheSurfaceCannotBeAllowedButCanBeDenied() {
        let state = fixture(card: permission(String(repeating: "a", count: 28 * 3 + 1)))
        XCTAssertFalse(GlanceContent.canAnswer(state: state, botId: "a", requestId: "r1", allow: true))
        XCTAssertTrue(GlanceContent.canAnswer(state: state, botId: "a", requestId: "r1", allow: false))
        let fits = fixture(card: permission(String(repeating: "a", count: 28 * 3)))
        XCTAssertTrue(GlanceContent.canAnswer(state: fits, botId: "a", requestId: "r1", allow: true))
    }

    func testAQuestionAndAReviewCardCannotBeAnswered() {
        var question = permission("Which file?")
        question.tool = nil
        question.requestType = "question"
        var skill = permission("skill")
        skill.tool = nil
        for card in [question, skill] {
            let state = fixture(card: card)
            XCTAssertFalse(GlanceContent.canAnswer(state: state, botId: "a", requestId: "r1", allow: true))
            XCTAssertFalse(GlanceContent.canAnswer(state: state, botId: "a", requestId: "r1", allow: false))
        }
    }

    func testTheContentOffersButtonsFromTheFocusAsk() throws {
        let focus = try XCTUnwrap(Glance.step(GlanceMemory(), bots: Glance.bots(fixture(card: permission("git push"))), now: 0).1.focus)
        let content = GlanceContent(entry: focus)
        XCTAssertEqual(content.state, .needs)
        XCTAssertEqual(content.detail, "git push")
        XCTAssertTrue(content.showsDeny)
        XCTAssertTrue(content.showsAllow)

        let failed = GlanceContent(entry: focus, couldNotSend: true)
        XCTAssertFalse(failed.showsDeny)
        XCTAssertFalse(failed.showsAllow)
        XCTAssertTrue(failed.couldNotSend)

        let long = try XCTUnwrap(Glance.step(GlanceMemory(), bots: Glance.bots(fixture(card: permission(String(repeating: "a", count: 200)))), now: 0).1.focus)
        let cut = GlanceContent(entry: long)
        XCTAssertEqual(cut.detail, "")
        XCTAssertTrue(cut.showsDeny)
        XCTAssertFalse(cut.showsAllow)
    }

    func testAFullSizeContentEncodesUnderFourKilobytes() throws {
        let ask = GlanceAsk(
            kind: .approval, requestId: String(repeating: "r", count: 64), threadId: String(repeating: "t", count: 64),
            title: String(repeating: "a", count: Glance.titleLimit), detail: String(repeating: "i", count: Glance.detailLimit), at: 1
        )
        let bot = GlanceBot(
            botId: String(repeating: "b", count: 64), threadId: String(repeating: "t", count: 64),
            name: String(repeating: "😀", count: Glance.nameLimit), color: "blue", state: .needs, line: "", ask: ask,
            mascotBody: "cursor", mascotFaceColor: "white", mascotAccessories: Array(repeating: "accessory-name", count: 6)
        )
        let content = GlanceContent(entry: GlanceEntry(bot: bot, startedAt: 0), budget: GlanceBudget(lineChars: 1_000, lines: 10))
        XCTAssertEqual(content.detail.unicodeScalars.count, Glance.detailLimit)
        let size = try JSONEncoder().encode(content).count
        XCTAssertLessThan(size, 4_096)
    }

    // v2 fields (AC-02, AC-03, AC-13, AC-15, AC-17, AC-20)

    func testAWorkingContentCarriesTheClockTheActivityAndTheSteps() throws {
        let bot = GlanceBot(
            botId: "a", threadId: "t", name: "Bot a", color: "blue", state: .working, line: "Reading",
            ask: nil, activity: .command, steps: GlanceSteps(done: 2, total: 5), turnStartedAt: 7_000
        )
        let content = GlanceContent(entry: GlanceEntry(bot: bot, startedAt: 7_000))
        XCTAssertEqual(content.startedAt, 7_000)
        XCTAssertEqual(content.activity, .command)
        XCTAssertEqual(content.steps, GlanceSteps(done: 2, total: 5))
        XCTAssertEqual(content.summary, "")
        XCTAssertNil(content.failure)
    }

    func testAQuestionContentCarriesItsOptionsUnlessTheSendFailed() throws {
        let ask = GlanceAsk(
            kind: .question, requestId: "q", threadId: "t", title: "Which?", detail: "", at: 1, options: ["Yes", "No"]
        )
        let bot = GlanceBot(botId: "a", threadId: "t", name: "Bot a", color: nil, state: .question, line: "", ask: ask)
        let entry = GlanceEntry(bot: bot, startedAt: 0)
        XCTAssertEqual(GlanceContent(entry: entry).options, ["Yes", "No"])
        XCTAssertEqual(GlanceContent(entry: entry, couldNotSend: true).options, [])
        XCTAssertNil(GlanceContent(entry: entry).startedAt)
    }

    func testAFinishedContentCarriesItsDigestAndNoClock() {
        let bot = GlanceBot(
            botId: "a", threadId: "t", name: "Bot a", color: nil, state: .done, line: "", ask: nil,
            summary: "Deployed", durationMs: 42_000, filesChanged: 3
        )
        let content = GlanceContent(entry: GlanceEntry(bot: bot, startedAt: 1, until: 9))
        XCTAssertEqual(content.summary, "Deployed")
        XCTAssertEqual(content.durationMs, 42_000)
        XCTAssertEqual(content.filesChanged, 3)
        XCTAssertNil(content.startedAt)
    }

    func testAStaleFinishedContentKeepsItsSummaryAndOtherStaleContentIsOutdated() {
        let done = GlanceBot(
            botId: "a", threadId: "t", name: "Bot a", color: nil, state: .done, line: "", ask: nil, summary: "Deployed"
        )
        let finished = GlanceContent(entry: GlanceEntry(bot: done, startedAt: 1, until: 9))
        XCTAssertFalse(finished.isOutdated(stale: true))
        XCTAssertFalse(finished.isOutdated(stale: false))
        let working = GlanceBot(botId: "a", threadId: "t", name: "Bot a", color: nil, state: .working, line: "Reading", ask: nil)
        let busy = GlanceContent(entry: GlanceEntry(bot: working, startedAt: 1))
        XCTAssertTrue(busy.isOutdated(stale: true))
        XCTAssertFalse(busy.isOutdated(stale: false))
    }

    func testAFailedContentCarriesItsCauseAndHidesTryAgainAfterASendFailed() {
        let bot = GlanceBot(
            botId: "a", threadId: "t", name: "Bot a", color: nil, state: .failed, line: "", ask: nil,
            failure: .limit(resetsAt: 5_000), canRetry: false
        )
        let limit = GlanceContent(entry: GlanceEntry(bot: bot, startedAt: 1))
        XCTAssertEqual(limit.failure, .limit)
        XCTAssertEqual(limit.failureResetsAt, 5_000)
        var other = bot
        other.failure = .other
        other.canRetry = true
        XCTAssertTrue(GlanceContent(entry: GlanceEntry(bot: other, startedAt: 1)).canRetry)
        XCTAssertFalse(GlanceContent(entry: GlanceEntry(bot: other, startedAt: 1), couldNotSend: true).canRetry)
        XCTAssertNil(GlanceContent(entry: GlanceEntry(bot: other, startedAt: 1)).failureResetsAt)
    }

    func testTheCrewFormListsAtMostTwoOthersAndNeverOffersAllowOnce() throws {
        let focus = try XCTUnwrap(Glance.step(GlanceMemory(), bots: Glance.bots(fixture(card: permission("git push"))), now: 0).1.focus)
        let rows = (1...3).map {
            GlanceBot(botId: "o\($0)", threadId: "o\($0)-t", name: "Other \($0)", color: nil, state: .working, line: "Busy", ask: nil)
        }
        let crew = GlanceContent(entry: focus, others: rows)
        XCTAssertEqual(crew.others.map(\.botId), ["o1", "o2"])
        XCTAssertTrue(crew.showsDeny)
        XCTAssertFalse(crew.showsAllow)
        XCTAssertEqual(crew.detail, "")
        XCTAssertTrue(GlanceContent(entry: focus).showsAllow)
    }

    func testAStoredStateOfAnEarlierBuildStillDecodes() throws {
        let json = """
        {"botId":"a","threadId":"t","name":"Bot a","color":"blue","state":"working","line":"Reading",
         "title":"","detail":"","showsDeny":false,"showsAllow":false,"couldNotSend":false}
        """
        let content = try JSONDecoder().decode(GlanceContent.self, from: Data(json.utf8))
        XCTAssertEqual(content.state, .working)
        XCTAssertNil(content.startedAt)
        XCTAssertEqual(content.options, [])
        XCTAssertEqual(content.others, [])
        XCTAssertEqual(content.summary, "")
        XCTAssertFalse(content.canRetry)
    }

    func testAFullCrewContentEncodesUnderFourKilobytes() throws {
        let long = String(repeating: "😀", count: 400)
        let row = { (id: String) in
            GlanceBot(
                botId: String(repeating: "b", count: 64), threadId: String(repeating: "t", count: 64),
                name: long, color: "blue", state: .working, line: long, ask: nil,
                mascotBody: "cursor", mascotFaceColor: "white", mascotAccessories: Array(repeating: "accessory-name", count: 6)
            )
        }
        let bot = GlanceBot(
            botId: String(repeating: "b", count: 64), threadId: String(repeating: "t", count: 64),
            name: String(repeating: "😀", count: Glance.nameLimit), color: "blue", state: .done, line: "", ask: nil,
            mascotBody: "cursor", mascotFaceColor: "white", mascotAccessories: Array(repeating: "accessory-name", count: 6),
            failure: .limit(resetsAt: 1_764_000_000_000), summary: String(repeating: "😀", count: Glance.summaryLimit),
            durationMs: 42_000, filesChanged: 3
        )
        let content = GlanceContent(entry: GlanceEntry(bot: bot, startedAt: 0), others: [row("x"), row("y"), row("z")])
        XCTAssertEqual(content.others.count, 2)
        XCTAssertLessThanOrEqual(content.others[0].name.unicodeScalars.count, Glance.otherNameLimit)
        XCTAssertLessThanOrEqual(content.others[0].line.unicodeScalars.count, Glance.otherLineLimit)
        XCTAssertLessThan(try JSONEncoder().encode(content).count, 4_096)

        let question = GlanceAsk(
            kind: .question, requestId: String(repeating: "r", count: 64), threadId: String(repeating: "t", count: 64),
            title: String(repeating: "😀", count: Glance.titleLimit), detail: "", at: 1,
            options: [String(repeating: "😀", count: Glance.optionLimit), String(repeating: "😀", count: Glance.optionLimit)]
        )
        var asked = bot
        asked.state = .question
        asked.ask = question
        let crew = GlanceContent(entry: GlanceEntry(bot: asked, startedAt: 0), others: [row("x"), row("y")])
        XCTAssertLessThan(try JSONEncoder().encode(crew).count, 4_096)
    }

    func testNoContentTextCarriesACommandOrAFileNameOutsideTheApprovalDetail() throws {
        var state = fixture(card: permission("rm -rf build secret.txt"))
        state.apply(.runtime(RuntimeEvent(type: "turn.progress", threadId: "a-thread", activity: "command")))
        let focus = try XCTUnwrap(Glance.step(GlanceMemory(), bots: Glance.bots(state), now: 0).1.focus)
        let content = GlanceContent(entry: focus)
        XCTAssertEqual(content.detail, "rm -rf build secret.txt")
        var copy = content
        copy.detail = ""
        let encoded = String(decoding: try JSONEncoder().encode(copy), as: UTF8.self)
        XCTAssertFalse(encoded.contains("rm -rf"))
        XCTAssertFalse(encoded.contains("secret.txt"))
    }

    func testAButtonAnswersOnlyTheQuestionAndTheOptionThatGlanceShowsNow() {
        var question = permission("Which logo?")
        question.tool = nil
        question.requestType = "question"
        question.options = ["Blue", "Green"]
        let state = fixture(card: question)
        XCTAssertTrue(GlanceContent.canChoose(state: state, botId: "a", requestId: "r1", option: "Blue"))
        XCTAssertFalse(GlanceContent.canChoose(state: state, botId: "a", requestId: "r1", option: "Red"))
        XCTAssertFalse(GlanceContent.canChoose(state: state, botId: "a", requestId: "old", option: "Blue"))
        XCTAssertFalse(GlanceContent.canChoose(state: fixture(card: permission("ls")), botId: "a", requestId: "r1", option: "Allow"))
    }

    func testStopAndTryAgainAnswerOnlyABotInTheMatchingState() {
        var busy = fixture(card: permission("ls"))
        busy.messages = [:]
        busy.bots[0].busy = true
        XCTAssertTrue(GlanceContent.canStop(state: busy, botId: "a", threadId: "a-thread"))
        XCTAssertFalse(GlanceContent.canStop(state: busy, botId: "a", threadId: "other"))
        XCTAssertFalse(GlanceContent.canRetry(state: busy, botId: "a", threadId: "a-thread"))

        var failed = busy
        failed.bots[0].busy = false
        failed.bots[0].unread = true
        var user = Message(id: "u1", role: .user, kind: .text, at: 1)
        user.text = "Fix it"
        var error = Message(id: "e1", role: .bot, kind: .activity, at: 2)
        error.tool = ToolActivity(name: "error: The engine stopped")
        failed.messages = ["a-thread": [user, error]]
        XCTAssertTrue(GlanceContent.canRetry(state: failed, botId: "a", threadId: "a-thread"))
        XCTAssertFalse(GlanceContent.canStop(state: failed, botId: "a", threadId: "a-thread"))
    }
}

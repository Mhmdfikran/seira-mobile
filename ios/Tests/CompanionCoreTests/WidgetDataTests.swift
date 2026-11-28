// The widget snapshot v2: routines, chief, prompts, the working bot's progress,
// and the guarantee that a snapshot written by an older build still decodes.
import XCTest
@testable import CompanionCore

final class WidgetDataTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_700_000_000)

    private func makeBot(_ id: String, busy: Bool? = nil, chief: Bool = false) -> Bot {
        var bot = Bot(
            id: id, threadId: "\(id)-thread", name: "Bot \(id)", title: "Helper",
            description: "", notifications: true, color: "blue", unread: false,
            modelSelection: ModelSelection(instanceId: "i", model: "m"), createdAt: 1
        )
        bot.busy = busy
        if chief { bot.chiefOfStaff = true }
        return bot
    }

    private func makeRoutine(
        _ id: String, bot: String = "b1", enabled: Bool = true, next: TimeInterval? = nil,
        schedule: String = #"{"type":"daily","time":"09:00","weekdays":[1,2,3,4,5]}"#
    ) throws -> Routine {
        let nextText = next.map { "\(($0 * 1_000).rounded())" } ?? "null"
        let json = """
        {"id":"\(id)","name":"\(id) name","prompt":"p","botId":"\(bot)","runOn":"maus","enabled":\(enabled),
         "schedule":\(schedule),"durationMinutes":30,"nextRunAt":\(nextText),"createdAt":1,"updatedAt":1}
        """
        return try JSONDecoder().decode(Routine.self, from: Data(json.utf8))
    }

    private func encoded(_ snapshot: WidgetSnapshot) throws -> Data {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        return try encoder.encode(snapshot)
    }

    private func decoded(_ data: Data) throws -> WidgetSnapshot {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return try decoder.decode(WidgetSnapshot.self, from: data)
    }

    private var busyState: CompanionState {
        var state = CompanionState()
        var bot = makeBot("b1", busy: true)
        bot.threadId = "t1"
        state.bots = [bot]
        return state
    }

    // MARK: - Old snapshots

    func testASnapshotWrittenByTheOlderReaderStillDecodes() throws {
        var state = busyState
        state.apply(.runtime(RuntimeEvent(type: "turn.progress", threadId: "t1", activity: "edit")))
        let full = state.widgetSnapshot(connectionID: "c1", detail: .full, now: now) { _ in "idle" }
        let object = try XCTUnwrap(JSONSerialization.jsonObject(with: try encoded(full)) as? [String: Any])
        var old = object
        for key in ["routines", "chief", "prompts", "lastAction", "routinesLeftToday"] { old.removeValue(forKey: key) }
        old["rows"] = (object["rows"] as? [[String: Any]] ?? []).map { row in
            var copy = row
            for key in ["startedAt", "activity", "stepsDone", "stepsTotal"] { copy.removeValue(forKey: key) }
            return copy
        }
        let data = try JSONSerialization.data(withJSONObject: old)
        let snapshot = try decoded(data)
        XCTAssertEqual(snapshot.rows.count, 1)
        XCTAssertNil(snapshot.routines)
        XCTAssertNil(snapshot.chief)
        XCTAssertNil(snapshot.prompts)
        XCTAssertNil(snapshot.lastAction)
        XCTAssertNil(snapshot.routinesLeftToday)
        XCTAssertNil(snapshot.rows[0].activity)
        XCTAssertNil(snapshot.rows[0].startedAt)
        XCTAssertNil(snapshot.rows[0].steps)
    }

    func testTheNewFieldsRoundTripThroughTheStore() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = WidgetSnapshotStore(directory: directory)
        let bot = makeBot("b1", chief: true)
        let routine = try makeRoutine("r1", next: now.timeIntervalSince1970 + 600)
        var snapshot = WidgetSnapshot(
            writtenAt: now, connectionID: "c1", rows: [],
            routines: WidgetRoutine.next(from: [routine], bots: [bot], now: now),
            chief: WidgetChief(bot: bot),
            prompts: WidgetPrompt.recording("Check the build", botId: "b1", botName: "Bot b1", threadId: "b1-thread", in: [])
        )
        snapshot.lastAction = WidgetActionResult(kind: .couldNotSend, at: now, threadId: "b1-thread")
        snapshot.routinesLeftToday = 6
        try store.write(snapshot)
        XCTAssertEqual(store.read(), snapshot)
        XCTAssertEqual(store.read()?.chief?.look.look, SeiraLook(bot: bot))
    }

    // MARK: - Working rows

    func testAWorkingRowCarriesTheActivityTheStepsAndTheTurnStart() throws {
        var state = busyState
        state.apply(.runtime(RuntimeEvent(type: "turn.progress", threadId: "t1", activity: "edit")))
        state.apply(.runtime(RuntimeEvent(type: "turn.plan", threadId: "t1", done: 2, total: 5)))
        let stamp = now.addingTimeInterval(-90)
        let snapshot = state.widgetSnapshot(connectionID: "c1", detail: .full, now: now, face: { _ in "idle" }, since: { _ in stamp })
        let row = try XCTUnwrap(snapshot.rows.first)
        XCTAssertEqual(row.kind, .working)
        XCTAssertEqual(row.activity, .edit)
        XCTAssertEqual(row.steps, GlanceSteps(done: 2, total: 5))
        XCTAssertEqual(row.startedAt, stamp)
        XCTAssertEqual(snapshot.workingCount, 1)
        XCTAssertEqual(snapshot.waitingCount, 0)
    }

    func testTheActivityAndTheStepsWaitLikeTheLineButAChangeOfRoutinesDoesNot() throws {
        var state = busyState
        state.apply(.runtime(RuntimeEvent(type: "turn.progress", threadId: "t1", activity: "edit")))
        func snapshot(at offset: TimeInterval, routines: [WidgetRoutine]? = nil) -> WidgetSnapshot {
            state.widgetSnapshot(
                connectionID: "c1", detail: .full, now: now.addingTimeInterval(offset), routines: routines,
                face: { _ in "idle" }, since: { _ in self.now }
            )
        }
        let first = snapshot(at: 0)
        state.apply(.runtime(RuntimeEvent(type: "turn.progress", threadId: "t1", activity: "web")))
        XCTAssertFalse(snapshot(at: 5).shouldReplace(first))
        XCTAssertTrue(snapshot(at: WidgetSnapshot.workingLineInterval).shouldReplace(first))
        let routine = WidgetRoutine(
            id: "r1", name: "n", botId: "b1", botName: "Bot b1", threadId: "t1",
            look: WidgetLook(.seira), nextRunAt: now.addingTimeInterval(60), scheduleKind: "daily", everyMinutes: nil
        )
        XCTAssertTrue(snapshot(at: 1, routines: [routine]).shouldReplace(first))
    }

    func testTheChiefIsTheUnsectionedChiefOfStaff() {
        var state = CompanionState()
        state.bots = [makeBot("b1"), makeBot("boss", chief: true)]
        let snapshot = state.widgetSnapshot(connectionID: "c1", detail: .full, now: now) { _ in "idle" }
        XCTAssertEqual(snapshot.chief?.botId, "boss")
        XCTAssertEqual(snapshot.chief?.threadId, "boss-thread")
    }

    // MARK: - Routines

    func testRoutinesKeepTheNextFourEnabledOnesSoonestFirst() throws {
        let base = now.timeIntervalSince1970
        let routines = [
            try makeRoutine("late", next: base + 9_000),
            try makeRoutine("soon", next: base + 60),
            try makeRoutine("off", enabled: false, next: base + 30),
            try makeRoutine("none", next: nil),
            try makeRoutine("past", next: base - 60),
            try makeRoutine("c", next: base + 300),
            try makeRoutine("d", next: base + 400),
            try makeRoutine("e", next: base + 500),
            try makeRoutine("nobot", bot: "ghost", next: base + 10),
        ]
        let list = WidgetRoutine.next(from: routines, bots: [makeBot("b1")], now: now)
        XCTAssertEqual(list.map(\.id), ["soon", "c", "d", "e"])
        XCTAssertEqual(list.first?.botName, "Bot b1")
        XCTAssertEqual(list.first?.threadId, "b1-thread")
        XCTAssertEqual(list.first?.scheduleKind, "daily")
    }

    func testAnIntervalRoutineKeepsItsCadence() throws {
        let routine = try makeRoutine(
            "r", next: now.timeIntervalSince1970 + 60,
            schedule: #"{"type":"interval","everyMinutes":120,"anchorAt":1}"#
        )
        let item = try XCTUnwrap(WidgetRoutine.next(from: [routine], bots: [makeBot("b1")], now: now).first)
        XCTAssertEqual(item.scheduleKind, "interval")
        XCTAssertEqual(item.everyMinutes, 120)
    }

    func testRoutinesLeftTodayCountsOnlyTheRunsLaterToday() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC") ?? .current
        let noon = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 3, day: 4, hour: 12)))
        func routine(_ id: String, hours: Double) -> WidgetRoutine {
            WidgetRoutine(
                id: id, name: id, botId: "b1", botName: "B", threadId: "t", look: WidgetLook(.seira),
                nextRunAt: noon.addingTimeInterval(hours * 3_600), scheduleKind: "daily", everyMinutes: nil
            )
        }
        var snapshot = WidgetSnapshot.empty(connectionID: "c1", now: noon)
        snapshot.routines = [routine("a", hours: 2), routine("b", hours: 11), routine("c", hours: 13), routine("d", hours: 30)]
        XCTAssertEqual(snapshot.routinesLeft(at: noon, calendar: calendar), 2)
        snapshot.routines = nil
        XCTAssertEqual(snapshot.routinesLeft(at: noon, calendar: calendar), 0)
    }

    func testTheCountOfRoutinesLeftTodayComesFromEveryRoutine() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC") ?? .current
        let noon = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 3, day: 4, hour: 12)))
        let base = noon.timeIntervalSince1970
        var routines = try (1...6).map { try makeRoutine("r\($0)", next: base + Double($0) * 3_600) }
        routines.append(try makeRoutine("tomorrow", next: base + 20 * 3_600))
        let all = WidgetRoutine.next(from: routines, bots: [makeBot("b1")], now: noon, limit: .max)
        XCTAssertEqual(all.count, 7)
        var snapshot = WidgetSnapshot.empty(connectionID: "c1", now: noon)
        snapshot.routines = WidgetRoutine.kept(all, now: noon)
        snapshot.routinesLeftToday = WidgetRoutine.leftToday(in: all, now: noon, calendar: calendar)
        XCTAssertEqual(snapshot.routines?.count, WidgetRoutine.limit)
        XCTAssertEqual(snapshot.routinesLeftToday, 6)
        XCTAssertEqual(snapshot.routinesLeft(at: noon, calendar: calendar), 6)
        XCTAssertEqual(snapshot.routinesLeft(at: noon.addingTimeInterval(2 * 3_600 + 1), calendar: calendar), 4)
        XCTAssertEqual(snapshot.routinesLeft(at: noon.addingTimeInterval(19 * 3_600), calendar: calendar), 0)
    }

    // MARK: - Prompts

    func testPromptsKeepThreeNewestFirst() {
        var list: [WidgetPrompt] = []
        for text in ["one", "two", "three", "four"] {
            list = WidgetPrompt.recording(text, botId: "b1", botName: "B", threadId: "t", in: list)
        }
        XCTAssertEqual(list.map(\.text), ["four", "three", "two"])
    }

    func testAPromptIsTrimmedAndOneOverFiveHundredCharactersIsNotKept() {
        let kept = WidgetPrompt.recording("  Check the build \n", botId: "b1", botName: "B", threadId: "t", in: [])
        XCTAssertEqual(kept.map(\.text), ["Check the build"])
        let long = String(repeating: "a", count: 81)
        XCTAssertEqual(WidgetPrompt.recording(long, botId: "b1", botName: "B", threadId: "t", in: []).map(\.text), [long])
        let edge = String(repeating: "a", count: 500)
        XCTAssertEqual(WidgetPrompt.recording(edge, botId: "b1", botName: "B", threadId: "t", in: []).map(\.text), [edge])
        let over = String(repeating: "a", count: 501)
        XCTAssertEqual(WidgetPrompt.recording(over, botId: "b1", botName: "B", threadId: "t", in: kept), kept)
        XCTAssertEqual(WidgetPrompt.recording("   ", botId: "b1", botName: "B", threadId: "t", in: kept), kept)
    }

    func testAChipShowsEightyCharactersAndSendsTheFullText() {
        let short = WidgetPrompt(text: String(repeating: "a", count: 80), botId: "b1", botName: "B", threadId: "t")
        XCTAssertEqual(short.chipText, short.text)
        let text = String(repeating: "a", count: 79) + " " + String(repeating: "b", count: 120)
        let long = WidgetPrompt(text: text, botId: "b1", botName: "B", threadId: "t")
        XCTAssertEqual(long.chipText, String(repeating: "a", count: 79) + "\u{2026}")
        XCTAssertEqual(long.text, text)
        let words = WidgetPrompt(text: String(repeating: "c", count: 90), botId: "b1", botName: "B", threadId: "t")
        XCTAssertEqual(words.chipText, String(repeating: "c", count: 80) + "\u{2026}")
    }

    func testTheSameTextForTheSameBotMovesToTheFront() {
        var list = WidgetPrompt.recording("one", botId: "b1", botName: "B", threadId: "t", in: [])
        list = WidgetPrompt.recording("two", botId: "b1", botName: "B", threadId: "t", in: list)
        list = WidgetPrompt.recording("one", botId: "b1", botName: "B", threadId: "t", in: list)
        XCTAssertEqual(list.map(\.text), ["one", "two"])
        list = WidgetPrompt.recording("one", botId: "b2", botName: "C", threadId: "u", in: list)
        XCTAssertEqual(list.map(\.botId), ["b2", "b1", "b1"])
    }

    // MARK: - Action result

    func testAnActionResultShowsForAFewSecondsAndAFailureLonger() {
        let sent = WidgetActionResult(kind: .sent, at: now)
        XCTAssertTrue(sent.isShown(at: now.addingTimeInterval(7)))
        XCTAssertFalse(sent.isShown(at: now.addingTimeInterval(8)))
        let failed = WidgetActionResult(kind: .couldNotSend, at: now, threadId: "t")
        XCTAssertTrue(failed.isShown(at: now.addingTimeInterval(29)))
        XCTAssertFalse(failed.isShown(at: now.addingTimeInterval(30)))
        XCTAssertFalse(failed.isShown(at: now.addingTimeInterval(-1)))
    }

    func testTheAppWriteKeepsTheResultAWidgetActionWrote() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = WidgetSnapshotStore(directory: directory)
        let writer = WidgetSnapshotWriter(store: store)
        let state = busyState
        let first = state.widgetSnapshot(connectionID: "c1", detail: .full, now: now) { _ in "idle" }
        let written = expectation(description: "first write")
        writer.publish(first) { _ in written.fulfill() }
        wait(for: [written], timeout: 5)
        let failed = WidgetActionResult(kind: .couldNotSend, at: now.addingTimeInterval(1), threadId: "t1")
        var fromWidget = try XCTUnwrap(store.read())
        fromWidget.lastAction = failed
        try store.write(fromWidget)
        func snapshot(at offset: TimeInterval) -> WidgetSnapshot {
            state.widgetSnapshot(
                connectionID: "c1", detail: .full, now: now.addingTimeInterval(offset), routinesLeftToday: 1,
                face: { _ in "idle" }
            )
        }
        let second = snapshot(at: 2)
        let third = snapshot(at: 3)
        let completed = expectation(description: "the app writes after the widget")
        completed.expectedFulfillmentCount = 2
        writer.publish(second) { changed in
            XCTAssertTrue(changed)
            XCTAssertEqual(store.read()?.lastAction, failed)
            XCTAssertEqual(store.read()?.routinesLeftToday, 1)
            completed.fulfill()
        }
        writer.publish(third) { changed in
            XCTAssertFalse(changed, "the kept result is not a change")
            XCTAssertEqual(store.read()?.lastAction, failed)
            completed.fulfill()
        }
        wait(for: [completed], timeout: 5)
    }
}
